package de.blechakte.domain

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.LocalDate
import java.util.zip.ZipInputStream
import kotlin.random.Random

class ExportTest {
    @get:Rule val tmp = TemporaryFolder()

    private val vehicles = mapOf("v" to CsvExport.VehicleInfo("Bulli", "B-AB 123"))

    private fun entry(id: String, date: String, title: String, cents: Long) = LedgerEntry(
        id = id, vehicleId = "v", kind = EntryKind.FUEL, date = LocalDate.parse(date), odometerKm = 1,
        title = title, amountCents = cents,
    )

    @Test
    fun `Belegpfade je Fahrzeug und Jahr, eindeutig und ohne Sonderzeichen`() {
        val e = entry("e1", "2026-11-10", "Aral: Berlin/Mitte", 6450)
        val f1 = tmp.newFile("a.jpg").apply { writeText("x") }
        val f2 = tmp.newFile("b.jpg").apply { writeText("y") }
        val f3 = tmp.newFile("c.pdf").apply { writeText("z") }
        val items = ReceiptArchive.plan(
            listOf(e),
            listOf(
                ReceiptArchive.Receipt("e1", "Foto.jpg", "image/jpeg", f1),
                ReceiptArchive.Receipt("e1", "Foto 2.JPG", "image/jpeg", f2),
                ReceiptArchive.Receipt("e1", "rechnung", "application/pdf", f3),
            ),
            vehicles,
        )
        assertEquals(
            listOf(
                "Bulli B-AB 123/2026/2026-11-10_Tankung_Aral_ Berlin_Mitte_64,50EUR.jpg",
                "Bulli B-AB 123/2026/2026-11-10_Tankung_Aral_ Berlin_Mitte_64,50EUR_2.jpg",
                "Bulli B-AB 123/2026/2026-11-10_Tankung_Aral_ Berlin_Mitte_64,50EUR.pdf",
            ),
            items.map { it.path },
        )
    }

    @Test
    fun `Tankung ohne Tankstelle wiederholt die Art nicht im Dateinamen`() {
        val e = entry("e1", "2026-11-10", "", 7424)
        val f = tmp.newFile("a.jpg").apply { writeText("x") }
        val items = ReceiptArchive.plan(listOf(e), listOf(ReceiptArchive.Receipt("e1", "Foto.jpg", "image/jpeg", f)), vehicles)
        assertEquals(listOf("Bulli B-AB 123/2026/2026-11-10_Tankung_74,24EUR.jpg"), items.map { it.path })
    }

    @Test
    fun `ZIP enthält index_csv mit Pfaden und alle Belege`() {
        val e = entry("e1", "2026-01-02", "Shell", 5000)
        val f = tmp.newFile("a.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val out = ByteArrayOutputStream()
        val count = ReceiptArchive.write(out, listOf(e), listOf(ReceiptArchive.Receipt("e1", "x.jpg", "image/jpeg", f)), vehicles)
        assertEquals(1, count)

        val names = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                names[entry.name] = zip.readBytes()
            }
        }
        val path = "Bulli B-AB 123/2026/2026-01-02_Tankung_Shell_50,00EUR.jpg"
        assertEquals(setOf("index.csv", path), names.keys)
        assertArrayEquals(byteArrayOf(1, 2, 3), names[path])
        assertTrue(String(names.getValue("index.csv"), Charsets.UTF_8).contains(path))
    }

    @Test
    fun `Verschlüsselung über mehrere Blöcke hin und zurück`() {
        val plain = Random(42).nextBytes(2_500_000) // > 2 Blöcke
        val encrypted = ByteArrayOutputStream().also { out ->
            BackupCrypto.encrypt(out, "geheim".toCharArray(), iterations = 1_000).use { it.write(plain) }
        }.toByteArray()
        assertTrue(BackupCrypto.isEncrypted(encrypted.copyOf(BackupCrypto.headerSize)))
        assertFalse(BackupCrypto.isEncrypted("PK\u0003\u0004 normales zip".toByteArray()))

        val decrypted = BackupCrypto.decrypt(ByteArrayInputStream(encrypted), "geheim".toCharArray()).readBytes()
        assertArrayEquals(plain, decrypted)
    }

    @Test
    fun `falsches Passwort und abgeschnittene Datei werden erkannt`() {
        val encrypted = ByteArrayOutputStream().also { out ->
            BackupCrypto.encrypt(out, "geheim".toCharArray(), iterations = 1_000).use { it.write(ByteArray(3_000_000) { 7 }) }
        }.toByteArray()
        try {
            BackupCrypto.decrypt(ByteArrayInputStream(encrypted), "falsch".toCharArray()).readBytes()
            fail("Falsches Passwort nicht erkannt")
        } catch (e: BackupCrypto.WrongPasswordException) {
            // erwartet
        }
        // Letzten Block abschneiden: der vorletzte Block ist nicht als „letzter“ markiert.
        val truncated = encrypted.copyOf(encrypted.size - 100)
        try {
            BackupCrypto.decrypt(ByteArrayInputStream(truncated), "geheim".toCharArray()).readBytes()
            fail("Abgeschnittene Datei nicht erkannt")
        } catch (e: IOException) {
            // erwartet
        }
    }

    @Test
    fun `leeres Backup lässt sich verschlüsseln und lesen`() {
        val encrypted = ByteArrayOutputStream().also { out ->
            BackupCrypto.encrypt(out, "x".toCharArray(), iterations = 1_000).close()
        }.toByteArray()
        assertEquals(0, BackupCrypto.decrypt(ByteArrayInputStream(encrypted), "x".toCharArray()).readBytes().size)
    }
}
