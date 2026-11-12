package de.blechakte.data

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import de.blechakte.BlechakteApp
import de.blechakte.data.db.BlechakteDatabase
import de.blechakte.data.db.FuelEntryEntity
import de.blechakte.data.db.VehicleEntity
import de.blechakte.domain.BackupCrypto
import de.blechakte.domain.EnergyUnit
import de.blechakte.domain.FuelType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/** Backup schreiben, Daten ändern, Backup zurückspielen: alles wieder da, Belege inklusive. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupRestoreTest {
    private val app = ApplicationProvider.getApplicationContext<BlechakteApp>()
    private val container = app.container
    private val repository = container.repository

    private fun seed(): Pair<VehicleEntity, File> = runBlocking {
        val vehicle = VehicleEntity(nickname = "Bulli", fuelType = FuelType.DIESEL)
        repository.saveVehicle(vehicle)
        val photo = File(app.cacheDir, "camera/foto.jpg").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(5000) { it.toByte() }) }
        val staged = container.attachmentStore.stageCameraPhoto(photo, "Beleg.jpg")
        val entry = FuelEntryEntity(
            vehicleId = vehicle.id, date = LocalDate.of(2026, 11, 10), odometerKm = 10_000,
            unit = EnergyUnit.LITER, quantity = 40.0, unitPriceMilli = 1500, totalCents = 6000,
        )
        repository.saveFuel(entry, listOf(staged), emptySet())
        val attachment = repository.attachmentsOf(entry.id).single()
        vehicle to repository.fileOf(attachment)
    }

    @Test
    fun `verschluesseltes Backup stellt Daten und Belege wieder her`() = runBlocking {
        val (vehicle, receipt) = seed()
        val backup = File(app.cacheDir, "backup.blechakte")
        container.exportService.writeBackup(Uri.fromFile(backup), "geheim".toCharArray())
        assertTrue(BackupCrypto.isEncrypted(backup.readBytes().copyOf(BackupCrypto.headerSize)))

        // Danach alles löschen …
        repository.deleteVehicle(vehicle.id)
        assertTrue(repository.vehicles().first().isEmpty())
        assertTrue(!receipt.exists())

        // … und wiederherstellen.
        container.exportService.restore(Uri.fromFile(backup), "geheim".toCharArray())
        val db = BlechakteDatabase.open(app)
        try {
            assertEquals(listOf("Bulli"), db.vehicles().observeAll().first().map { it.nickname })
            assertEquals(1, db.fuel().observeAll().first().size)
            assertEquals(1, db.attachments().all().size)
        } finally {
            db.close()
        }
        assertTrue("Belegdatei fehlt nach Wiederherstellung", receipt.exists())
        assertEquals(5000L, receipt.length())
    }

    @Test
    fun `falsches Passwort laesst die Daten unveraendert`() = runBlocking {
        seed()
        val backup = File(app.cacheDir, "backup2.blechakte")
        container.exportService.writeBackup(Uri.fromFile(backup), "geheim".toCharArray())
        repository.saveVehicle(VehicleEntity(nickname = "Zweitwagen", fuelType = FuelType.PETROL))
        try {
            container.exportService.restore(Uri.fromFile(backup), "falsch".toCharArray())
            fail("Falsches Passwort nicht erkannt")
        } catch (e: BackupCrypto.WrongPasswordException) {
            // erwartet
        }
        // Datenbank ist noch offen und enthält beide Fahrzeuge.
        assertEquals(setOf("Bulli", "Zweitwagen"), repository.vehicles().first().map { it.nickname }.toSet())
    }

    @Test
    fun `unverschluesseltes Backup ist ein normales ZIP`() = runBlocking {
        seed()
        val backup = File(app.cacheDir, "backup.zip")
        container.exportService.writeBackup(Uri.fromFile(backup), null)
        val names = java.util.zip.ZipFile(backup).use { zip -> zip.entries().toList().map { it.name } }
        assertTrue(names.contains("manifest.json"))
        assertTrue(names.contains("database/blechakte.db"))
        assertEquals(1, names.count { it.startsWith("attachments/") })

        // Das Manifest ist Teil der Schnittstelle zum Server-Import (docs/BACKUP-FORMAT.md).
        val manifest = java.util.zip.ZipFile(backup).use { zip ->
            zip.getInputStream(zip.getEntry("manifest.json")).readBytes().decodeToString()
        }
        val json = kotlinx.serialization.json.Json.parseToJsonElement(manifest) as kotlinx.serialization.json.JsonObject
        assertEquals(setOf("format", "databaseVersion", "createdAt", "appVersion"), json.keys)
        assertEquals("1", json.getValue("format").toString())
        assertEquals("3", json.getValue("databaseVersion").toString())
    }
}
