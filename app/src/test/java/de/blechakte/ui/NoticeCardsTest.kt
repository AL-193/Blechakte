package de.blechakte.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import de.blechakte.MainActivity
import de.blechakte.TestBlechakteApp
import de.blechakte.data.db.VehicleEntity
import de.blechakte.data.diagnostics.CrashReports
import de.blechakte.domain.FuelType
import de.blechakte.domain.backup.BackupReminderLogic.DAY_MS
import de.blechakte.domain.update.ReleaseInfo
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Karten auf der Startseite: Absturz vor Backup vor Update, immer nur eine. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class NoticeCardsTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<TestBlechakteApp>()

    private fun count(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().size
    private fun waitFor(text: String) = rule.waitUntil(5_000) { count(text) > 0 }

    private fun oldVehicle() = runBlocking {
        val at = System.currentTimeMillis() - 10 * DAY_MS
        app.container.database.vehicles().upsert(VehicleEntity(nickname = "Bulli", fuelType = FuelType.DIESEL, createdAt = at, updatedAt = at))
    }

    @Test
    fun `Backup-Karte vor Update-Karte, Zum Backup oeffnet die Seite`() {
        oldVehicle()
        app.fakeReleases.releases = listOf(ReleaseInfo("v99.0.0", "Version 99", "https://github.com/AL-193/Blechakte/releases/tag/v99.0.0", false))
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Zeit für ein Backup")
            waitFor("Von deinen Daten ist noch kein Backup bekannt.")
            check(count("Neue Version:") == 0)
            rule.onNodeWithText("Zum Backup").performClick()
            waitFor("Letztes Backup: keins bekannt")
            rule.onNodeWithContentDescription("Zurück").performClick()
            waitFor("Später")
            rule.onNodeWithText("Später").performClick()
            waitFor("Neue Version: Version 99")
            check(count("Zeit für ein Backup") == 0)
        }
    }

    @Test
    fun `Absturz-Karte zeigt den Bericht und kopiert ihn`() {
        oldVehicle()
        app.container.crashReports.record(IllegalStateException("geheim"))
        // Der Hinweis gilt ab dem nächsten Start; den stellt eine neue Instanz nach.
        app.container.crashReports = CrashReports(app)
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Blechakte ist abgestürzt")
            check(count("Zeit für ein Backup") == 0)
            rule.onNodeWithText("Bericht ansehen").performClick()
            waitFor("java.lang.IllegalStateException")
            rule.onNodeWithText("Kopieren").performClick()
            waitFor("Kopiert")
            val clip = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val text = clip.primaryClip!!.getItemAt(0).text.toString()
            check("java.lang.IllegalStateException" in text && "geheim" !in text) { text }
            rule.onNodeWithText("Schließen").performClick()
            // Danach ist die nächste Karte dran; der Bericht bleibt in den Einstellungen erreichbar.
            waitFor("Zeit für ein Backup")
            check(count("Blechakte ist abgestürzt") == 0)
            rule.onNodeWithContentDescription("Einstellungen").performClick()
            waitFor("Fehler melden")
            rule.onNodeWithText("Fehler melden").performScrollTo().performClick()
            waitFor("java.lang.IllegalStateException")
        }
    }

    @Test
    fun `Schalter in den Einstellungen schaltet die Erinnerung ab`() {
        oldVehicle()
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Zeit für ein Backup")
            rule.onNodeWithContentDescription("Einstellungen").performClick()
            waitFor("An Backups erinnern")
            rule.onNode(isToggleable() and hasText("An Backups erinnern", substring = true)).performScrollTo().performClick()
            rule.onNodeWithContentDescription("Zurück").performClick()
            waitFor("Bulli")
            rule.waitUntil(5_000) { count("Zeit für ein Backup") == 0 }
        }
    }
}
