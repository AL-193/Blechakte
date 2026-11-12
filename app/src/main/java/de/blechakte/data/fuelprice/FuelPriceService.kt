package de.blechakte.data.fuelprice

import de.blechakte.domain.fuelprice.StationLookup

/** Sucht Tankstellen mit aktuellen Preisen im Umkreis. Austauschbar, damit Tests ohne Netz laufen. */
interface FuelPriceService {
    suspend fun stationsNear(latitude: Double, longitude: Double, radiusKm: Double = 1.0): StationLookup
}
