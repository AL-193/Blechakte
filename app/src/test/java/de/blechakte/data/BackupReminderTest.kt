package de.blechakte.data

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import de.blechakte.BlechakteApp
import de.blechakte.data.backup.BackupReminder
import de.blechakte.data.db.AttachmentEntity
import de.blechakte.data.db.FuelEntryEntity
import de.blechakte.data.db.VehicleEntity
import de.blechakte.domain.EnergyUnit
import de.blechakte.domain.FuelType
import de.blechakte.domain.backup.BackupReminderLogic.DAY_MS
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupReminderTest {
    private val app = ApplicationProvider.getApplicationContext<BlechakteApp>()
    private val c = app.container
    private val db = c.database
    private val start = System.currentTimeMillis()
    private var time = start
    private val reminder = BackupReminder(c.settings, db.backupState(), now = { time })

    private fun vehicle(at: Long) = VehicleEntity(nickname = "Bulli", fuelType = FuelType.DIESEL, createdAt = at, updatedAt = at)
    private fun fuel(v: VehicleEntity, at: Long) = FuelEntryEntity(
        vehicleId = v.id, date = LocalDate.of(2026, 11, 10), odometerKm = 10_000,
        unit = EnergyUnit.LITER, quantity = 40.0, unitPriceMilli = 1500, totalCents = 6000, createdAt = at, updatedAt = at,
    )
    private suspend fun oldest(since: Long) = db.backupState().oldestChangeAfter(since).first()

    @Test
    fun `leere App und nur geloeschte Fahrzeuge erinnern nicht`() = runBlocking {
        time = start + 100 * DAY_MS
        assertNull(reminder.notice.first())
        val v = vehicle(start)
        db.vehicles().upsert(v)
        assertNotNull(reminder.notice.first())
        db.vehicles().softDelete(v.id, start + DAY_MS)
        assertNull(reminder.notice.first())
    }

    @Test
    fun `nach dem Backup erst wieder bei alten neuen Eintraegen`() = runBlocking {
        val v = vehicle(start)
        db.vehicles().upsert(v)
        time = start + 10 * DAY_MS
        assertNull(reminder.notice.first()!!.lastBackupMillis)
        reminder.saved(time)
        assertNull(reminder.notice.first())
        time = start + 200 * DAY_MS
        assertNull("nichts Neues, also keine Erinnerung", reminder.notice.first())
        db.fuel().upsert(fuel(v, start + 170 * DAY_MS))
        assertEquals(30, reminder.notice.first()!!.unsavedDays)
        reminder.snooze()
        assertNull(reminder.notice.first())
        time += 7 * DAY_MS
        assertNotNull(reminder.notice.first())
        reminder.enabled = false
        assertNull(reminder.notice.first())
    }

    @Test
    fun `Bearbeiten verschiebt das Alter eines neuen Eintrags nicht, Texterkennung zaehlt nicht`() = runBlocking {
        val v = vehicle(1_000)
        db.vehicles().upsert(v)
        val f = fuel(v, 5_000)
        db.fuel().upsert(f.copy(updatedAt = 9_000))
        assertEquals(5_000L, oldest(2_000))
        // Ein schon gesicherter Eintrag zählt ab der Bearbeitung.
        assertEquals(9_000L, oldest(6_000))
        assertNull(oldest(9_000))
        val a = AttachmentEntity(ownerId = f.id, ownerType = de.blechakte.domain.OwnerType.FUEL, fileName = "a.jpg", mimeType = "image/jpeg",
            displayName = "a.jpg", sizeBytes = 1, sha256 = "x", createdAt = 6_500, updatedAt = 6_500)
        db.attachments().insert(a)
        db.attachments().setOcrText(a.id, "Text", 20_000)
        assertNull(oldest(9_000))
        assertEquals(6_500L, oldest(6_000))
    }

    @Test
    fun `Zeit in der Zukunft wird gekappt`() {
        reminder.saved(time + 500 * DAY_MS)
        assertEquals(time, c.settings.lastBackupMillis)
    }

    @Test
    fun `Backup und Wiederherstellung liefern denselben Stand`() = runBlocking {
        c.repository.saveVehicle(VehicleEntity(nickname = "Bulli", fuelType = FuelType.DIESEL))
        val before = System.currentTimeMillis()
        val file = File(app.cacheDir, "stand.zip")
        val created = c.exportService.writeBackup(Uri.fromFile(file), null)
        assertTrue(created.toEpochMilli() >= before)
        assertNull("alles steht im Backup", oldest(created.toEpochMilli()))
        assertEquals(created, c.exportService.restore(Uri.fromFile(file), null))
    }
}
