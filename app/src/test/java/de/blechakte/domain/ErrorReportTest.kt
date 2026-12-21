package de.blechakte.domain

import de.blechakte.domain.diagnostics.DeviceInfo
import de.blechakte.domain.diagnostics.ErrorReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorReportTest {
    @Test
    fun `Fehlermeldungen mit Eingaben bleiben draussen`() {
        val error = IllegalStateException("Kennzeichen B-AB 123", IllegalArgumentException("https://example.org?apikey=geheim"))
        val text = ErrorReport.crash(error, "22.12.2026 10:00")
        assertTrue(text, text.startsWith("Absturz: 22.12.2026 10:00\njava.lang.IllegalStateException\n  at de.blechakte.domain.ErrorReportTest"))
        assertTrue(text, text.contains("Caused by: java.lang.IllegalArgumentException"))
        listOf("B-AB", "geheim", "example").forEach { assertFalse("$it im Bericht", text.contains(it)) }
    }

    @Test
    fun `endlose Ursachen und tiefe Stapel werden gekuerzt`() {
        val a = RuntimeException()
        val b = RuntimeException(a)
        a.initCause(b)
        a.stackTrace = Array(500) { StackTraceElement("de.blechakte.A", "f", "A.kt", it) }
        val text = ErrorReport.crash(a, "jetzt")
        assertEquals(1, Regex("Caused by: ").findAll(text).count())
        assertTrue(text.contains("... 460 more"))
    }

    @Test
    fun `Kennung der Zuordnungsdatei wird gekuerzt`() {
        val error = RuntimeException().apply { stackTrace = arrayOf(StackTraceElement("de.blechakte.A", "f", "r8-map-id-a8ab89cb7c", 93)) }
        assertTrue(ErrorReport.crash(error, "jetzt").endsWith("\n  at de.blechakte.A.f(SourceFile:93)"))
    }

    @Test
    fun `ohne Absturz nur Angaben zu App und Geraet`() {
        val text = ErrorReport.full(DeviceInfo("0.9.0-beta", true, "10", 29, "samsung SM-G960F"), null)
        assertEquals("Blechakte 0.9.0-beta (Testversion)\nAndroid 10 (API 29)\nGerät: samsung SM-G960F\n\nKein Absturz aufgezeichnet.", text)
    }
}
