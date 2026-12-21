package de.blechakte.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.blechakte.data.diagnostics.CrashReports
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CrashReportsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val original = Thread.getDefaultUncaughtExceptionHandler()

    @After fun restore() = Thread.setDefaultUncaughtExceptionHandler(original)

    @Test
    fun `Absturz wird festgehalten und an Android weitergereicht, auch bei doppelter Einrichtung`() {
        var passedOn = 0
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> passedOn++ }
        assertFalse(CrashReports(context).pending.value)
        CrashReports(context).install()
        CrashReports(context).install()
        Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), IllegalStateException("Kennzeichen B-AB 123"))
        assertEquals(1, passedOn)

        // Wie nach dem nächsten Start der App.
        val next = CrashReports(context)
        assertTrue(next.pending.value)
        assertTrue(next.text(), next.text().contains("java.lang.IllegalStateException"))
        assertFalse(next.text().contains("B-AB"))
        next.markSeen()
        assertFalse(CrashReports(context).pending.value)
        // Über „Fehler melden“ bleibt der Bericht erreichbar.
        assertTrue(CrashReports(context).text().contains("Absturz: "))
    }
}
