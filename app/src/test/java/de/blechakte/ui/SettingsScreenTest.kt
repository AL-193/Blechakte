package de.blechakte.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import de.blechakte.BlechakteApp
import de.blechakte.MainActivity
import de.blechakte.data.fuelprice.FuelPriceService
import de.blechakte.domain.fuelprice.Station
import de.blechakte.domain.fuelprice.StationLookup
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class SettingsScreenTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val app get() = rule.activity.application as BlechakteApp

    private fun station(id: String) = Station(id, "Aral", "Hauptstrasse 5, 10115 Berlin", 0.4, true, emptyMap())

    private fun fake(result: StationLookup) {
        app.container.fuelPriceService = object : FuelPriceService {
            override suspend fun stationsNear(latitude: Double, longitude: Double, radiusKm: Double) = result
        }
    }

    private fun openSettings() {
        rule.onNodeWithContentDescription("Einstellungen").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("API-Schlüssel").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun typeKey(key: String) {
        rule.onNode(hasSetTextAction() and hasText("API-Schlüssel")).performTextReplacement(key)
    }

    @After fun cleanUp() {
        app.container.settings.tankerkoenigApiKey = ""
    }

    @Test fun `ungueltige Eingabe zeigt Fehler und sperrt den Knopf`() {
        fake(StationLookup.Found(emptyList(), 0L))
        openSettings()
        typeKey("abc")
        rule.onNodeWithText("Der Schlüssel hat die Form", substring = true).assertExists()
        rule.onNodeWithText("Speichern und prüfen").assertIsNotEnabled()
    }

    @Test fun `gueltiger Schluessel wird gespeichert und geprueft`() {
        fake(StationLookup.Found(listOf(station("a"), station("b")), 0L))
        openSettings()
        typeKey("00000000-0000-0000-0000-000000000002")
        rule.onNodeWithText("Speichern und prüfen").assertIsEnabled().performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Schlüssel funktioniert", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Schlüssel funktioniert (2 Tankstellen im Testgebiet gefunden)").assertExists()
        check(app.container.settings.tankerkoenigApiKey == "00000000-0000-0000-0000-000000000002")
    }

    @Test fun `abgelehnter Schluessel zeigt Meldung mit Detail`() {
        fake(StationLookup.Failed(StationLookup.Reason.REJECTED, "apikey falsch"))
        openSettings()
        typeKey("00000000-0000-0000-0000-000000000002")
        rule.onNodeWithText("Speichern und prüfen").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("(apikey falsch)", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Tankerkönig hat die Anfrage abgelehnt (apikey falsch)").assertExists()
    }
}
