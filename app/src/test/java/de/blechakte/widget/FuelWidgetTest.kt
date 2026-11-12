package de.blechakte.widget

import android.content.Intent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import de.blechakte.BlechakteApp
import de.blechakte.MainActivity
import de.blechakte.data.db.FuelEntryEntity
import de.blechakte.data.db.VehicleEntity
import de.blechakte.domain.EnergyUnit
import de.blechakte.domain.FuelType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class FuelWidgetTest {
    @get:Rule val rule = createEmptyComposeRule()

    private fun vehicle(name: String) = VehicleEntity(nickname = name, fuelType = FuelType.DIESEL)

    private fun fuel(v: VehicleEntity, date: LocalDate, km: Int) = FuelEntryEntity(
        vehicleId = v.id, date = date, odometerKm = km, unit = EnergyUnit.LITER, quantity = 40.0, totalCents = 6_000,
    )

    @Test
    fun `ohne Fahrzeug keine Auswahl`() {
        assertNull(FuelWidget.pickVehicle(emptyList(), emptyMap()))
    }

    @Test
    fun `ohne Tankung das erste Fahrzeug`() {
        val a = vehicle("A")
        val b = vehicle("B")
        assertEquals(a, FuelWidget.pickVehicle(listOf(a, b), emptyMap()))
    }

    @Test
    fun `mit Tankungen das zuletzt getankte Fahrzeug`() {
        val a = vehicle("A")
        val b = vehicle("B")
        val c = vehicle("C")
        val latest = mapOf(
            a.id to fuel(a, LocalDate.of(2026, 5, 1), 10_000),
            b.id to fuel(b, LocalDate.of(2026, 6, 1), 20_000),
        )
        assertEquals(b, FuelWidget.pickVehicle(listOf(a, b, c), latest))
    }

    @Test
    fun `bei gleichem Datum gewinnt der hoehere km-Stand`() {
        val a = vehicle("A")
        val b = vehicle("B")
        val day = LocalDate.of(2026, 6, 1)
        val latest = mapOf(a.id to fuel(a, day, 50_000), b.id to fuel(b, day, 12_000))
        assertEquals(a, FuelWidget.pickVehicle(listOf(b, a), latest))
    }

    @Test
    fun `Widget-Extra oeffnet das Tankformular`() {
        val app = ApplicationProvider.getApplicationContext<BlechakteApp>()
        val v = vehicle("Bulli")
        runBlocking { app.container.repository.saveVehicle(v) }
        val intent = Intent(app, MainActivity::class.java).putExtra(FuelWidget.EXTRA_FUEL_VEHICLE_ID, v.id)
        ActivityScenario.launch<MainActivity>(intent).use {
            rule.waitUntil(5_000) { rule.onAllNodesWithText("Tankung erfassen").fetchSemanticsNodes().isNotEmpty() }
            assertTrue(rule.onAllNodesWithText("Tankung erfassen").fetchSemanticsNodes().isNotEmpty())
        }
    }
}
