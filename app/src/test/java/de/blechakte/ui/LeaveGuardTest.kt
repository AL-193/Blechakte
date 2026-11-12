package de.blechakte.ui

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import de.blechakte.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Zurück (Taste, Geste oder Pfeil oben links) darf ausgefüllte Formulare nicht stillschweigend verwerfen.
 * Auf dem Gerät gingen so Eingaben und schon gelesene Belege verloren.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class LeaveGuardTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String, substring: Boolean = false) {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun shown(text: String, substring: Boolean = false) =
        rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()

    private fun click(text: String) {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(text, useUnmergedTree = true).performClick()
    }

    private fun type(label: String, text: String) {
        rule.onNode(hasSetTextAction() and hasText(label)).apply { runCatching { performScrollTo() } }.performTextReplacement(text)
        rule.waitForIdle()
    }

    private fun systemBack() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test
    fun `unveraendertes Formular schliesst sofort, geaendertes fragt nach`() {
        waitFor("Noch kein Fahrzeug")

        // Nichts eingegeben: Zurück schließt ohne Rückfrage.
        click("Fahrzeug")
        waitFor("Spitzname *")
        systemBack()
        waitFor("Noch kein Fahrzeug")
        assertTrue(!shown("Änderungen verwerfen?"))

        // Eingabe, dann Zurück-Taste: Rückfrage; „Abbrechen“ lässt die Eingabe stehen.
        click("Fahrzeug")
        type("Spitzname *", "Bulli")
        rule.waitForIdle()
        systemBack()
        waitFor("Änderungen verwerfen?")
        rule.onNodeWithText("Abbrechen").performClick()
        rule.waitForIdle()
        assertTrue(shown("Bulli"))
        assertTrue(shown("Spitzname *"))

        // Pfeil oben links fragt ebenso; „Verwerfen“ verlässt das Formular ohne zu speichern.
        rule.onNodeWithContentDescription("Zurück").performClick()
        waitFor("Änderungen verwerfen?")
        rule.onNode(hasText("Verwerfen") and hasClickAction()).performClick()
        waitFor("Noch kein Fahrzeug")

        // Gespeichert wird ohne Rückfrage.
        click("Fahrzeug")
        type("Spitzname *", "Bulli")
        rule.onNode(hasText("Antrieb *") and hasClickAction()).performClick()
        rule.onNodeWithText("Diesel").performClick()
        click("Speichern")
        waitFor("Noch keine Einträge", substring = true)
        assertTrue(!shown("Änderungen verwerfen?"))

        // Tankformular: leer zurück ohne Rückfrage, mit km-Stand mit Rückfrage.
        click("Tanken")
        waitFor("km-Stand")
        systemBack()
        waitFor("Noch keine Einträge", substring = true)
        click("Tanken")
        waitFor("km-Stand")
        type("km-Stand", "12000")
        systemBack()
        waitFor("Änderungen verwerfen?")
        rule.onNode(hasText("Verwerfen") and hasClickAction()).performClick()
        waitFor("Noch keine Einträge", substring = true)
    }
}
