package de.blechakte.data

import androidx.test.core.app.ApplicationProvider
import de.blechakte.BlechakteApp
import de.blechakte.data.db.FuelEntryEntity
import de.blechakte.data.db.VehicleEntity
import de.blechakte.domain.EnergyUnit
import de.blechakte.domain.FuelType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ChargingPointTest {
    private val app = ApplicationProvider.getApplicationContext<BlechakteApp>()
    private val repository = app.container.repository
    private val vehicle = VehicleEntity(nickname = "Strom", fuelType = FuelType.ELECTRIC, purchaseOdometerKm = 0)

    private fun entry(date: LocalDate, km: Int, unit: EnergyUnit, name: String, address: String, price: Long) = FuelEntryEntity(
        vehicleId = vehicle.id, date = date, odometerKm = km, unit = unit, quantity = 10.0, unitPriceMilli = price,
        totalCents = price, stationName = name, stationAddress = address,
    )

    @Test
    fun `bekannte Ladepunkte mit neuestem Preis`() = runBlocking {
        repository.saveVehicle(vehicle)
        val kwh = EnergyUnit.KWH
        repository.saveFuel(entry(LocalDate.of(2026, 1, 1), 100, kwh, "Ionity", "A9, Leipzig", 790), emptyList(), emptySet())
        repository.saveFuel(entry(LocalDate.of(2026, 3, 1), 300, kwh, "Ionity", "A9, Leipzig", 690), emptyList(), emptySet())
        repository.saveFuel(entry(LocalDate.of(2026, 2, 1), 200, kwh, "Stadtwerke", "Markt 1, Jena", 490), emptyList(), emptySet())
        repository.saveFuel(entry(LocalDate.of(2026, 4, 1), 400, EnergyUnit.LITER, "Aral", "Weg 1", 1_700), emptyList(), emptySet())
        val points = repository.knownChargingPoints()
        assertEquals(2, points.size)
        assertEquals(690L, points.single { it.stationName == "Ionity" }.unitPriceMilli)
        assertEquals(490L, points.single { it.stationName == "Stadtwerke" }.unitPriceMilli)
        assertEquals("Markt 1, Jena", points.single { it.stationName == "Stadtwerke" }.stationAddress)
    }
}
