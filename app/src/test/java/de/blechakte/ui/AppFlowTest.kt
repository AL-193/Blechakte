package de.blechakte.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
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
import de.blechakte.BlechakteApp
import de.blechakte.MainActivity
import de.blechakte.data.fuelprice.FuelPriceService
import de.blechakte.data.location.LocationService
import de.blechakte.data.location.LocationService.Position
import de.blechakte.data.ocr.TextRecognizer
import de.blechakte.domain.fuelprice.FuelGrade
import de.blechakte.domain.fuelprice.Station
import de.blechakte.domain.fuelprice.StationLookup
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Klickt sich durch die echte App (Robolectric, ohne Gerät): Fahrzeug anlegen, zwei Tankungen
 * (eine aus einem Beleg vorgeschlagen, eine per Tankkarte ausgeschlossen), eine Rechnung, Statistik, Suche, Export.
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

    /** Öffnet in der Zeitleiste das Menü „Weitere Einträge“ und wählt einen Punkt. */
    private fun more(item: String) {
        rule.onNodeWithContentDescription("Weitere Einträge").performClick()
        rule.onNode(hasText(item) and hasClickAction()).performClick()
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
        // Ab Android 13 nötig, damit der Termine-Tab ohne Hinweis „Benachrichtigungen sind aus“ erscheint.
        shadowOf(rule.activity.application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        waitFor("Noch kein Fahrzeug")
        screenshot("01_start")

        // Fahrzeug anlegen
        click("Fahrzeug")
        type("Spitzname *", "Bulli")
        choose("Antrieb *", "Diesel")
        type("Kennzeichen", "B-AB 123")
        type("Hersteller", "VW")
        type("Modell", "T6")
        switch("Fährt mit Anhänger")
        screenshot("02_fahrzeug_formular")
        click("Speichern")
        waitFor("Noch keine Einträge", substring = true)

        // Erste Tankung aus einem Beleg: Texterkennung (hier eine Attrappe) schlägt die Werte vor.
        val app = rule.activity.application as BlechakteApp
        app.container.textRecognizer = object : TextRecognizer {
            override suspend fun recognize(file: File, mimeType: String) = listOf(
                "Aral Tankstelle", "Hauptstr. 12", "30159 Hannover", "Super Diesel 40,00 l", "1,500 EUR/l", "Gesamtbetrag 60,00 EUR", "girocard",
            )
        }
        click("Tanken")
        waitFor("km-Stand")
        val receipt = Uri.parse("content://belege/tankbeleg.jpg")
        shadowOf(app.contentResolver).registerInputStream(receipt, ByteArrayInputStream(byteArrayOf(1, 2, 3)))
        click("Bild oder PDF", substring = true)
        val request = shadowOf(rule.activity).nextStartedActivityForResult
        rule.runOnUiThread {
            shadowOf(rule.activity).receiveResult(
                request.intent, Activity.RESULT_OK,
                Intent().apply { clipData = ClipData.newRawUri("Beleg", receipt) },
            )
        }
        waitFor("Aus dem Beleg gelesen")
        screenshot("03a_beleg_gelesen")
        // Einzelne Werte lassen sich abhaken; übernommen wird nur, was angehakt ist.
        click("Sorte")
        waitFor("6 von 7 übernehmen")
        screenshot("03b_beleg_abgehakt")
        click("6 von 7 übernehmen")
        waitFor("Werte aus dem Beleg übernommen")
        rule.onNode(hasSetTextAction() and hasText("Menge") and hasText("40,00")).assertExists()
        rule.onNode(hasSetTextAction() and hasText("Preis") and hasText("1,500")).assertExists()
        rule.onNode(hasSetTextAction() and hasText("60,00")).assertExists()
        rule.onNode(hasSetTextAction() and hasText("Hauptstr. 12, 30159 Hannover")).assertExists()
        // Die abgehakte Sorte landet nicht in der Notiz.
        rule.onNode(hasSetTextAction() and hasText("Notiz") and hasText("Diesel", substring = true)).assertDoesNotExist()
        rule.onNode(hasSetTextAction() and hasText("Name, z. B. Aral") and hasText("Aral")).assertExists()
        type("km-Stand", "10000")
        screenshot("03_tankung")
        click("Speichern")
        waitForTimeline()
        waitFor("Aral", substring = true)

        // Tankstellensuche: Schlüssel, Standortfreigabe und eine Station mit Dieselpreis (Attrappen).
        app.container.settings.tankerkoenigApiKey = "12345678-1234-1234-1234-123456789abc"
        app.container.locationService = object : LocationService(app) {
            override fun hasPermission() = true
            override suspend fun currentPosition() = Position.Found(52.52, 13.41, false)
        }
        app.container.fuelPriceService = object : FuelPriceService {
            override suspend fun stationsNear(latitude: Double, longitude: Double, radiusKm: Double) = StationLookup.Found(
                listOf(Station("1", "Shell", "Hauptstr. 1, 10115 Berlin", 0.08, true, mapOf(FuelGrade.DIESEL to 1_600L))),
                System.currentTimeMillis(),
            )
        }

        // Zweite Tankung über gefahrene km, bezahlt mit Tankkarte und aus Kosten ausgeschlossen
        click("Tanken")
        waitFor("Gefahrene km")
        rule.waitUntil(5_000) { rule.onAllNodes(hasSetTextAction() and hasText("Preis") and hasText("1,600")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasSetTextAction() and hasText("Name, z. B. Aral") and hasText("Shell")).assertExists()
        screenshot("04a_tankstelle_preis")
        rule.onNodeWithText("Gefahrene km").performClick()
        type("Gefahrene km seit letzter Tankung", "800")
        type("Menge", "48")
        // Diese Strecke wurde überwiegend mit Anhänger gefahren (das Fahrzeug hat „Fährt mit Anhänger“).
        click("überwiegend")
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
        screenshot("06a_zeitleiste_m1")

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

        // Verbrauch: 48 l auf 800 km = 6,0 l/100 km; die Strecke seit der vorigen Tankung steht vorn.
        rule.onNodeWithText("6,0 l/100 km", substring = true).assertExists()
        rule.onNodeWithText("800 km gefahren · überwiegend mit Anhänger", substring = true).assertExists()

        // --- Meilenstein 2 ---

        // Versicherung (Zeitraum ist mit dem laufenden Jahr vorbelegt)
        more("Versicherung")
        waitFor("Versicherer")
        type("Versicherer", "HUK")
        choose("Deckung", "Vollkasko")
        type("SF Haftpflicht", "SF 12")
        type("Beitrag für den Zeitraum", "600")
        screenshot("11_versicherung")
        click("Speichern")
        waitForTimeline()
        waitFor("HUK")

        // Kfz-Steuer
        more("Kfz-Steuer")
        waitFor("Kassenzeichen")
        type("Betrag für den Zeitraum", "284")
        click("Speichern")
        waitForTimeline()
        waitFor("284,00 €")

        // Unfall mit Erstattung, danach eine Rechnung aus dem Unfall heraus zuordnen
        more("Unfall")
        waitFor("Unfallort")
        type("Unfallort", "A2 bei Lehrte")
        type("Erstattet", "2200")
        click("Speichern")
        waitForTimeline()
        click("A2 bei Lehrte")
        click("Rechnung hinzufügen", substring = true)
        waitFor("Gehört zu Unfall")
        rule.onNode(hasText("Gehört zu Unfall") and hasText("A2 bei Lehrte", substring = true)).assertExists()
        type("Anbieter / Werkstatt / Shop", "Karosserie Meier")
        type("Gesamt (brutto)", "2500")
        click("Speichern")
        waitFor("Eigenanteil")
        // 2.500 € Rechnung − 2.200 € Erstattung
        waitFor("300,00 €")
        rule.onNodeWithText("Eigenanteil").scrollIfNeeded()
        screenshot("12_unfall")
        rule.onNodeWithContentDescription("Zurück").performClick()
        waitForTimeline()
        waitFor("Karosserie Meier")
        waitFor("-2.200,00 €")
        screenshot("06_zeitleiste")

        // Termine: die Versicherung hat den Termin zur Kündigungsfrist angelegt
        click("Termine")
        waitFor("Kündigungsfrist Versicherung HUK")
        click("Termin")
        waitFor("Fällig bei km-Stand")
        rule.onNode(hasSetTextAction() and hasText("Titel") and hasText("HU/AU")).assertExists()
        type("Fällig bei km-Stand", "12000")
        click("Speichern")
        // Letzter km-Stand 10.800 → noch 1.200 km
        waitFor("in 1.200 km (bei 12.000 km)", substring = true)
        screenshot("13_termine")
        // Abhaken: die HU wiederholt sich alle 24 Monate, also entsteht ein Folgetermin
        rule.onNodeWithContentDescription("Erledigt: HU/AU").performClick()
        waitFor("Erledigt")
        rule.onNodeWithContentDescription("Wieder öffnen: HU/AU").assertExists()
        rule.onNodeWithContentDescription("Erledigt: HU/AU").assertExists()

        rule.onNodeWithText("Statistik").performClick()
        waitFor("Verbrauch")
        rule.onAllNodesWithText("6,0 l/100 km").fetchSemanticsNodes().isNotEmpty().let { check(it) { "Verbrauch fehlt" } }
        check(rule.onAllNodesWithText("Versicherung & Steuer").fetchSemanticsNodes().isNotEmpty()) { "Gruppe Fixkosten fehlt" }
        check(rule.onAllNodesWithText("Mit Anhänger").fetchSemanticsNodes().isNotEmpty()) { "Verbrauch mit Anhänger fehlt" }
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
        // Ø Strecke je Tankfüllung neben dem km-Stand
        waitFor("Ø 800 km je Füllung", substring = true)
        screenshot("09_fahrzeugliste")
        rule.onNodeWithContentDescription("Export und Backup").performClick()
        waitFor("Backup erstellen")
        screenshot("10_export")
        app.container.settings.tankerkoenigApiKey = ""
    }
}
