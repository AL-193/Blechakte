package de.blechakte.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import de.blechakte.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Klickt sich durch die echte App (Robolectric, ohne Gerät): Fahrzeug anlegen, zwei Tankungen
 * (eine per Tankkarte ausgeschlossen), eine Rechnung, Statistik, Suche, Export.
 * Screenshots landen in app/build/screenshots/.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class AppFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun field(label: String): SemanticsNodeInteraction =
        rule.onNode(hasSetTextAction() and hasText(label))

    /** Scrollt nur, wenn der Knoten in einem scrollbaren Bereich liegt. */
    private fun SemanticsNodeInteraction.scrollIfNeeded() = apply { runCatching { performScrollTo() } }

    private fun type(label: String, text: String) {
        field(label).scrollIfNeeded().performTextReplacement(text)
    }

    private fun click(text: String, substring: Boolean = false) {
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText(text, substring = substring, useUnmergedTree = true).scrollIfNeeded().performClick()
    }

    private fun choose(dropdownLabel: String, option: String) {
        rule.onNode(hasText(dropdownLabel) and hasClickAction()).scrollIfNeeded().performClick()
        rule.onNodeWithText(option).performClick()
    }

    private fun waitFor(text: String, substring: Boolean = false) {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Wartet, bis die Zeitleiste des Fahrzeugs (mit den Knöpfen „Tanken“/„Kosten“) wieder sichtbar ist. */
    private fun waitForTimeline() {
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("Tanken", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty()
        }
    }

    private fun switch(label: String) {
        rule.onNode(isToggleable() and hasText(label)).scrollIfNeeded().performClick()
    }

    /** Zeichnet das Fenster in eine Bitmap (unter Robolectric zuverlässiger als captureToImage). */
    private fun screenshot(name: String) {
        rule.waitForIdle()
        val dir = File("build/screenshots").apply { mkdirs() }
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun kompletterAblauf() {
        waitFor("Noch kein Fahrzeug")
        screenshot("01_start")

        // Fahrzeug anlegen
        click("Fahrzeug")
        type("Spitzname *", "Bulli")
        choose("Antrieb *", "Diesel")
        type("Kennzeichen", "B-AB 123")
        type("Hersteller", "VW")
        type("Modell", "T6")
        screenshot("02_fahrzeug_formular")
        click("Speichern")
        waitFor("Noch keine Einträge", substring = true)

        // Erste Tankung: Gesamt wird aus Menge × Preis berechnet
        click("Tanken")
        waitFor("km-Stand")
        type("km-Stand", "10000")
        type("Menge", "40")
        type("Preis", "1,50")
        field("Gesamt").assertExists()
        rule.onNode(hasSetTextAction() and hasText("60,00")).assertExists()
        type("Name, z. B. Aral", "Aral")
        screenshot("03_tankung")
        click("Speichern")
        waitForTimeline()
        waitFor("Aral", substring = true)

        // Zweite Tankung über gefahrene km, bezahlt mit Tankkarte und aus Kosten ausgeschlossen
        click("Tanken")
        waitFor("Gefahrene km")
        rule.onNodeWithText("Gefahrene km").performClick()
        type("Gefahrene km seit letzter Tankung", "800")
        type("Menge", "48")
        type("Preis", "1,60")
        type("Name, z. B. Aral", "Shell")
        choose("Zahlart", "Tankkarte")
        choose("Karte", "UTA")
        switch("Aus Kostenrechnung ausschließen")
        screenshot("04_tankung_tankkarte")
        click("Speichern")
        waitForTimeline()
        waitFor("Shell", substring = true)

        // Rechnung mit Position
        click("Kosten")
        waitFor("Kategorie")
        type("Anbieter / Werkstatt / Shop", "ATU")
        type("Gesamt (brutto)", "200")
        click("Position hinzufügen", substring = true)
        type("Artikel / Leistung", "Ölwechsel")
        type("Summe", "200")
        screenshot("05_kosten")
        click("Speichern")
        waitForTimeline()
        waitFor("ATU", substring = true)
        screenshot("06_zeitleiste")

        // Nächste Tankung: Zahlart, zuletzt genutzte Karte und Ausschluss sind vorbelegt.
        click("Tanken")
        waitFor("Karte")
        rule.onNode(hasText("Zahlart") and hasText("Tankkarte")).assertExists()
        rule.onNode(hasText("Karte") and hasText("UTA")).assertExists()
        rule.onNode(isToggleable() and hasText("Aus Kostenrechnung ausschließen")).scrollIfNeeded().assertIsOn()
        rule.onNode(hasText("Karte") and hasClickAction()).scrollIfNeeded()
        screenshot("06b_tankkarte_vorbelegt")
        rule.onNodeWithContentDescription("Zurück").performClick()
        waitForTimeline()

        // Verbrauch: 48 l auf 800 km = 6,0 l/100 km
        rule.onNodeWithText("6,0 l/100 km", substring = true).assertExists()

        rule.onNodeWithText("Statistik").performClick()
        waitFor("Verbrauch")
        rule.onAllNodesWithText("6,0 l/100 km").fetchSemanticsNodes().isNotEmpty().let { check(it) { "Verbrauch fehlt" } }
        screenshot("07_statistik")

        // Suche
        rule.onNodeWithContentDescription("In diesem Fahrzeug suchen").performClick()
        waitFor("Treffer", substring = true)
        rule.onNode(hasSetTextAction()).performTextInput("öl")
        waitFor("1 Treffer", substring = true)
        screenshot("08_suche")
        rule.onNodeWithContentDescription("Zurück").performClick()
        rule.onNodeWithContentDescription("Zurück").performClick()

        waitFor("Bulli")
        screenshot("09_fahrzeugliste")
        rule.onNodeWithContentDescription("Export und Backup").performClick()
        waitFor("Backup erstellen")
        screenshot("10_export")
    }
}
