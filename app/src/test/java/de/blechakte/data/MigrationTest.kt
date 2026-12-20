package de.blechakte.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import de.blechakte.BlechakteApp
import de.blechakte.data.db.BlechakteDatabase
import de.blechakte.domain.TrailerUse
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Daten aus Version 0.1 (Datenbankversion 1) müssen ein Update und eine Wiederherstellung überstehen.
 * Die Version-1-Datenbank wird aus dem exportierten Schema (app/schemas/…/1.json) aufgebaut; beim
 * Öffnen prüft Room nach der Migration, ob das Ergebnis exakt dem aktuellen Schema entspricht.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MigrationTest {
    private val app = ApplicationProvider.getApplicationContext<BlechakteApp>()

    private fun createV1Database(file: File) = createDatabase(file, version = 1)

    /** Baut eine leere Datenbank im Schema der Version [version] und füllt sie mit Beispieldaten aus Version 0.1. */
    private fun createDatabase(file: File, version: Int, extra: (SQLiteDatabase) -> Unit = {}) {
        val schema = Json.parseToJsonElement(
            File("schemas/de.blechakte.data.db.BlechakteDatabase/$version.json").readText(),
        ).jsonObject.getValue("database").jsonObject
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            schema.getValue("entities").jsonArray.forEach { entity ->
                val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                db.execSQL(entity.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                entity.jsonObject["indices"]?.jsonArray?.forEach { index ->
                    db.execSQL(index.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                }
            }
            schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.version = version

            db.insert("vehicle", null, ContentValues().apply {
                put("id", "v1"); put("nickname", "Bulli"); put("licensePlate", "B-AB 123"); put("vin", "")
                put("make", "VW"); put("model", "T6"); put("fuelType", "DIESEL")
                put("createdAt", 1L); put("updatedAt", 1L)
            })
            db.insert("fuel_entry", null, ContentValues().apply {
                put("id", "f1"); put("vehicleId", "v1"); put("date", 20_767L); put("odometerKm", 10_000)
                put("unit", "LITER"); put("quantity", 40.0); put("unitPriceMilli", 1500L); put("totalCents", 6000L)
                put("fullTank", 1); put("missedPrevious", 0); put("stationName", "Aral"); put("stationAddress", "")
                put("paymentMethod", "FUEL_CARD"); put("fuelCard", "UTA"); put("excludeFromCosts", 1); put("note", "")
                put("createdAt", 1L); put("updatedAt", 1L)
            })
            db.insert("cost_entry", null, ContentValues().apply {
                put("id", "c1"); put("vehicleId", "v1"); put("date", 20_768L); put("category", "SERVICE")
                put("provider", "ATU"); put("execution", "WORKSHOP"); put("totalCents", 20_000L); put("note", "")
                put("createdAt", 1L); put("updatedAt", 1L)
            })
            db.insert("cost_line_item", null, ContentValues().apply {
                put("id", "l1"); put("costEntryId", "c1"); put("position", 0); put("description", "Ölwechsel")
                put("partNumber", ""); put("quantity", 1.0); put("totalCents", 20_000L)
            })
            db.insert("attachment", null, ContentValues().apply {
                put("id", "a1"); put("ownerType", "COST"); put("ownerId", "c1"); put("fileName", "a1.jpg")
                put("displayName", "Rechnung.jpg"); put("mimeType", "image/jpeg"); put("sizeBytes", 3L); put("sha256", "x")
                put("createdAt", 1L); put("updatedAt", 1L)
            })
            extra(db)
        }
    }

    private suspend fun assertV1DataPresent(db: BlechakteDatabase) {
        assertEquals(4, db.openHelper.readableDatabase.version)
        assertEquals(listOf("Bulli"), db.vehicles().observeAll().first().map { it.nickname })
        val fuel = db.fuel().observeAll().first().single()
        assertEquals("UTA", fuel.fuelCard)
        assertTrue(fuel.excludeFromCosts)
        // Seit Datenbankversion 4: ältere Tankungen gelten als „ohne Anhänger“.
        assertEquals(TrailerUse.NONE, fuel.trailer)
        assertFalse(db.vehicles().observeAll().first().single().towsTrailer)
        val cost = db.costs().observeAll().first().single()
        assertEquals(20_000L, cost.totalCents)
        assertNull(cost.accidentId)
        assertEquals("Ölwechsel", db.costs().lineItems("c1").single().description)
        assertEquals("Rechnung.jpg", db.attachments().all().single().displayName)
        // Die neuen Tabellen sind da und leer.
        assertTrue(db.insurance().observeAll().first().isEmpty())
        assertTrue(db.taxes().observeAll().first().isEmpty())
        assertTrue(db.accidents().observeAll().first().isEmpty())
        assertTrue(db.reminders().allOpen().isEmpty())
    }

    @Test
    fun `Update von Datenbankversion 1 behaelt alle Daten`() = runBlocking {
        createV1Database(app.getDatabasePath(BlechakteDatabase.FILE_NAME))
        // Die App öffnet die Datenbank erst beim ersten Zugriff und migriert dabei.
        assertV1DataPresent(app.container.database)
        val ledger = app.container.repository.ledger.first()
        assertEquals(setOf("f1", "c1"), ledger.map { it.id }.toSet())
    }

    @Test
    fun `Update von Datenbankversion 2 behaelt Belegtexte und zaehlt Fehlversuche ab null`() = runBlocking {
        createDatabase(app.getDatabasePath(BlechakteDatabase.FILE_NAME), version = 2) { db ->
            db.insert("attachment", null, ContentValues().apply {
                put("id", "a2"); put("ownerType", "FUEL"); put("ownerId", "f1"); put("fileName", "a2.jpg")
                put("displayName", "Tankbeleg.jpg"); put("mimeType", "image/jpeg"); put("sizeBytes", 3L); put("sha256", "y")
                put("ocrText", "Aral Diesel 60,00 EUR"); put("createdAt", 2L); put("updatedAt", 2L)
            })
        }
        val db = app.container.database
        assertEquals(4, db.openHelper.readableDatabase.version)
        val byId = db.attachments().all().associateBy { it.id }
        assertEquals("Aral Diesel 60,00 EUR", byId.getValue("a2").ocrText)
        assertEquals(0, byId.getValue("a2").ocrAttempts)
        // Der Beleg ohne Text bekommt nach dem Update seine normalen Leseversuche, ohne Hinweis.
        assertNull(byId.getValue("a1").ocrText)
        assertEquals(0, byId.getValue("a1").ocrAttempts)
        assertTrue(app.container.repository.attachmentsWithoutOcrText().any { it.id == "a1" })
        assertTrue(app.container.repository.ledger.first().none { it.ocrFailed })
    }

    @Test
    fun `Update von Datenbankversion 3 setzt Anhaenger auf ohne`() = runBlocking {
        createDatabase(app.getDatabasePath(BlechakteDatabase.FILE_NAME), version = 3)
        val db = app.container.database
        assertEquals(4, db.openHelper.readableDatabase.version)
        assertEquals(TrailerUse.NONE, db.fuel().observeAll().first().single().trailer)
        assertFalse(db.vehicles().observeAll().first().single().towsTrailer)
        // Eine neue Stufe wird gespeichert und kommt in der Zeitleiste an.
        val fuel = db.fuel().observeAll().first().single()
        app.container.repository.saveFuel(fuel.copy(trailer = TrailerUse.MOSTLY), emptyList(), emptySet())
        assertEquals(TrailerUse.MOSTLY, app.container.repository.ledger.first().single { it.id == "f1" }.trailer)
    }

    @Test
    fun `Backup aus Version 0_1 laesst sich wiederherstellen`() = runBlocking {
        val v1 = File(app.cacheDir, "v1/blechakte.db")
        createV1Database(v1)
        val backup = File(app.cacheDir, "alt.zip")
        ZipOutputStream(backup.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write("""{"format":1,"databaseVersion":1,"createdAt":"2026-11-10T20:00:00Z","appVersion":"0.1.0"}""".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("database/blechakte.db"))
            zip.write(v1.readBytes())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("attachments/a1.jpg"))
            zip.write(byteArrayOf(1, 2, 3))
            zip.closeEntry()
        }

        app.container.exportService.restore(Uri.fromFile(backup), null)

        val db = BlechakteDatabase.open(app)
        try {
            assertV1DataPresent(db)
        } finally {
            db.close()
        }
        assertEquals(3L, app.container.attachmentStore.file("a1.jpg").length())
    }
}
