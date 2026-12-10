package de.blechakte.ui

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import de.blechakte.BlechakteApp
import de.blechakte.MainActivity
import de.blechakte.data.db.FuelEntryEntity
import de.blechakte.data.db.VehicleEntity
import de.blechakte.data.fuelprice.FuelPriceService
import de.blechakte.data.location.LocationService
import de.blechakte.data.location.LocationService.Position
import de.blechakte.domain.EnergyUnit
import de.blechakte.domain.FuelType
import de.blechakte.domain.fuelprice.StationLookup
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.LocalDate

/**
 * Tankformular ohne und mit Tankerkönig-Schlüssel: Suchknopf nur mit Schlüssel, automatische Suche abschaltbar,
 * Namensvorschläge aus früheren Tankungen übernehmen Name und Adresse, aber nicht den Preis.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class StationFormTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = rule.activity.application as BlechakteApp

    private class CountingPrices : FuelPriceService {
        var calls = 0
        override suspend fun stationsNear(latitude: Double, longitude: Double, radiusKm: Double): StationLookup {
            calls++
            return StationLookup.Found(emptyList(), System.currentTimeMillis())
        }
    }

    private fun waitFor(text: String, substring: Boolean = false) {
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text, substring = substring, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    /**
     * Wartet auf die Abfrage. Die Bedingung fragt keine Oberfläche ab, deshalb wird die Hauptschleife hier selbst
     * abgearbeitet: Sonst bleibt die Suche liegen, wenn die Datenbank erst nach dem letzten Leerlauf antwortet.
     */
    private fun waitForCalls(prices: CountingPrices, expected: Int) {
        rule.waitUntil(15_000) {
            ShadowLooper.idleMainLooper()
            prices.calls == expected
        }
    }

    private fun shown(text: String) = rule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    /** Fahrzeug mit zwei früheren Tankungen bei „Aral“ in zwei Orten und einer bei „Shell“ anlegen, dann das Tankformular öffnen. */
    private fun openFuelForm(): CountingPrices {
        val prices = CountingPrices()
        app.container.fuelPriceService = prices
        app.container.locationService = object : LocationService(app) {
            override fun hasPermission() = true
            override suspend fun currentPosition() = Position.Found(52.52, 13.41, false)
        }
        runBlocking {
            val v = VehicleEntity(nickname = "Bulli", fuelType = FuelType.DIESEL, purchaseOdometerKm = 0)
            app.container.repository.saveVehicle(v)
            fun fuel(day: Int, km: Int, name: String, address: String) = FuelEntryEntity(
                vehicleId = v.id, date = LocalDate.of(2026, 1, day), odometerKm = km, unit = EnergyUnit.LITER,
                quantity = 40.0, unitPriceMilli = 1_700, totalCents = 6_800, stationName = name, stationAddress = address,
            )
            app.container.repository.saveFuel(fuel(1, 100, "Aral", "Hauptstr. 1, 10115 Berlin"), emptyList(), emptySet())
            app.container.repository.saveFuel(fuel(2, 200, "Aral", "Ringstr. 5, 04109 Leipzig"), emptyList(), emptySet())
            app.container.repository.saveFuel(fuel(3, 300, "Shell", "Am Markt 2, 07743 Jena"), emptyList(), emptySet())
        }
        waitFor("Bulli")
        rule.onNodeWithText("Bulli").performClick()
        waitFor("Tanken")
        rule.onNode(hasText("Tanken") and hasClickAction()).performClick()
        waitFor("km-Stand")
        rule.waitForIdle()
        return prices
    }

    @After
    fun reset() {
        app.container.settings.tankerkoenigApiKey = ""
        app.container.settings.autoStationSearch = true
    }

    @Test
    fun `ohne Schluessel kein Suchknopf und keine Abfrage`() {
        val prices = openFuelForm()
        assertTrue(!shown("Tankstelle und Preis suchen"))
        assertEquals(0, prices.calls)
    }

    @Test
    fun `mit Schluessel sucht die App beim Oeffnen, ausser der Schalter ist aus`() {
        app.container.settings.tankerkoenigApiKey = "12345678-1234-1234-1234-123456789abc"
        app.container.settings.autoStationSearch = false
        val prices = openFuelForm()
        waitFor("Tankstelle und Preis suchen")
        assertEquals(0, prices.calls)

        // Von Hand angetippt wird gesucht.
        rule.onNode(hasText("Tankstelle und Preis suchen") and hasClickAction()).performScrollTo().performClick()
        waitForCalls(prices, 1)
    }

    @Test
    fun `mit Schluessel und eingeschaltetem Schalter wird beim Oeffnen gesucht`() {
        app.container.settings.tankerkoenigApiKey = "12345678-1234-1234-1234-123456789abc"
        val prices = openFuelForm()
        waitForCalls(prices, 1)
    }

    @Test
    fun `bekannte Tankstelle uebernimmt Name und Adresse, mehrdeutige Namen mit Ort`() {
        openFuelForm()
        // Zwei „Aral“ an verschiedenen Orten werden unterscheidbar, „Shell“ bleibt kurz.
        waitFor("Aral, Leipzig")
        waitFor("Aral, Berlin")
        waitFor("Shell")
        // Über die Klickaktion der Semantik, wie TalkBack: unabhängig davon, ob der Chip gerade im sichtbaren Bereich liegt.
        rule.onNode(hasText("Aral, Leipzig") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertTrue(rule.onAllNodes(hasSetTextAction() and hasText("Aral")).fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodes(hasSetTextAction() and hasText("Ringstr. 5, 04109 Leipzig")).fetchSemanticsNodes().isNotEmpty())
        // Der Literpreis wird nicht übernommen.
        assertTrue(rule.onAllNodes(hasSetTextAction() and hasText("1,700")).fetchSemanticsNodes().isEmpty())
    }
}
