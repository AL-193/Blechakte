package de.blechakte.domain.fuelprice

import de.blechakte.domain.Formats
import de.blechakte.domain.FuelType
import kotlin.math.roundToLong

/** Auswahllogik rund um Tankstellenvorschläge. */
object StationChoice {
    /** Höchstabstand (km), bis zu dem eine einzelne Tankstelle automatisch vorausgewählt wird. */
    private const val PRESELECT_KM = 0.15

    fun gradesFor(fuelType: FuelType): List<FuelGrade> = when (fuelType) {
        FuelType.DIESEL -> listOf(FuelGrade.DIESEL)
        FuelType.PETROL, FuelType.HYBRID, FuelType.PLUGIN_HYBRID -> listOf(FuelGrade.E5, FuelGrade.E10)
        FuelType.ELECTRIC -> emptyList()
    }

    fun defaultGrade(fuelType: FuelType, remembered: FuelGrade?): FuelGrade? {
        val grades = gradesFor(fuelType)
        return if (remembered != null && remembered in grades) remembered else grades.firstOrNull()
    }

    fun preselect(stations: List<Station>): Station? = stations.filter { it.distanceKm <= PRESELECT_KM }.singleOrNull()

    fun label(station: Station, grade: FuelGrade?): String {
        val price = grade?.let { station.pricesMilli[it] }?.let { "${Formats.milliPlain(it)} €/l" } ?: "kein Preis"
        val closed = if (station.isOpen) "" else " · geschlossen"
        return "${station.name} · ${distance(station.distanceKm)} · $price$closed"
    }

    private fun distance(km: Double): String {
        val meters = (km * 100).roundToLong() * 10
        return if (meters < 1000) "$meters m" else "${Formats.decimal(km, 1)} km"
    }
}
