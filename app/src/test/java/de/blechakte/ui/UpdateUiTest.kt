package de.blechakte.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.blechakte.MainActivity
import de.blechakte.TestBlechakteApp
import de.blechakte.domain.update.ReleaseInfo
import de.blechakte.ui.update.DEBUG_UPDATE_HINT
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import android.graphics.Bitmap
import android.graphics.Canvas
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class UpdateUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val app get() = rule.activity.application as TestBlechakteApp

    private val newer = ReleaseInfo("v99.0.0-alpha", "Alpha 99", "https://github.com/AL-193/Blechakte/releases/tag/v99.0.0-alpha", true)

    private fun waitFor(text: String, substring: Boolean = false) {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun waitForGone(text: String) {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }
    }

    /** Wie im AppFlowTest: Fenster in eine Bitmap unter app/build/screenshots/. */
    private fun screenshot(name: String) {
        rule.waitForIdle()
        val dir = File("build/screenshots").apply { mkdirs() }
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun openSettings() {
        rule.onNodeWithContentDescription("Einstellungen").performClick()
        waitFor("Jetzt nach Updates suchen")
    }

    @Test
    fun `Start fragt ueber die Attrappe, nicht im Netz`() {
        waitFor("Noch kein Fahrzeug")
        rule.waitForIdle()
        check(app.fakeReleases.calls == 1) { "Abfragen beim Start: ${app.fakeReleases.calls}" }
    }

    @Test
    fun `Karte auf der Startseite und Ausblenden`() {
        waitFor("Noch kein Fahrzeug")
        app.fakeReleases.releases = listOf(newer)
        runBlocking { app.container.updateChecker.checkNow() }
        waitFor("Neue Version: Alpha 99")
        rule.onNodeWithText("Zur Release-Seite").assertExists()
        // Die Tests laufen mit der Testversion: Sie zeigt den Hinweis zum Signaturschlüssel.
        rule.onNodeWithText(DEBUG_UPDATE_HINT).assertExists()
        screenshot("30_update_karte")
        rule.onNodeWithText("Ausblenden").performClick()
        waitForGone("Neue Version: Alpha 99")
        check(app.container.settings.dismissedUpdateTag == "v99.0.0-alpha")
    }

    @Test
    fun `Einstellungen pruefen auf Knopfdruck`() {
        openSettings()
        rule.onNodeWithText("Jetzt nach Updates suchen").performScrollTo().performClick()
        waitFor("Du hast die neueste Version.")

        app.fakeReleases.releases = listOf(newer)
        rule.onNodeWithText("Jetzt nach Updates suchen").performScrollTo().performClick()
        waitFor("Alpha 99 ist verfügbar.")
        screenshot("31_update_einstellungen")

        app.fakeReleases.error = IOException("GitHub antwortet mit HTTP 403")
        rule.onNodeWithText("Jetzt nach Updates suchen").performScrollTo().performClick()
        waitFor("Prüfung nicht möglich: GitHub antwortet mit HTTP 403")
    }

    /** Auf dem Galaxy S9 lag das Ergebnis unter dem Bildschirmrand (Version 0.7). */
    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun `Ergebnis ist auf kleinem Bildschirm ohne Scrollen sichtbar`() {
        openSettings()
        rule.onNodeWithText("Jetzt nach Updates suchen").performScrollTo().performClick()
        waitFor("Du hast die neueste Version.")
        rule.waitForIdle()
        rule.onNodeWithText("Du hast die neueste Version.").assertIsDisplayed()

        app.fakeReleases.releases = listOf(newer)
        rule.onNodeWithText("Jetzt nach Updates suchen").performClick()
        waitFor("Alpha 99 ist verfügbar.")
        rule.waitForIdle()
        rule.onNodeWithText("Zur Release-Seite").assertIsDisplayed()
    }

    @Test
    fun `Schalter ist an und laesst sich abschalten`() {
        openSettings()
        val switch = rule.onNode(isToggleable() and hasText("Auf neue Versionen hinweisen", substring = true))
        switch.performScrollTo().assertIsOn().performClick()
        switch.assertIsOff()
        check(!app.container.settings.updateCheckEnabled)
    }
}
