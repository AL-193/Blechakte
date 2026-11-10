package de.blechakte.domain

import java.time.LocalDate
import java.time.YearMonth

data class StatsFilter(
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val groups: Set<CostGroup> = CostGroup.entries.toSet(),
    /** Tankkarten-Tankungen mit „Aus Kostenrechnung ausschließen“ trotzdem mitrechnen. */
    val includeExcluded: Boolean = false,
) {
    fun contains(date: LocalDate): Boolean =
        (from == null || !date.isBefore(from)) && (to == null || !date.isAfter(to))
}

data class MonthBucket(val month: YearMonth, val centsByGroup: Map<CostGroup, Long>) {
    val totalCents: Long get() = centsByGroup.values.sum()
}

data class StatsResult(
    /** Gefahrene Strecke im Zeitraum laut km-Ständen, null bei weniger als zwei Ständen. */
    val distanceKm: Int?,
    /** Durchschnittsverbrauch je Einheit (l/100 km, kWh/100 km) nach der Volltank-Methode. */
    val consumptionPer100Km: Map<EnergyUnit, Double>,
    /** Kraftstoff-/Stromkosten je 100 km. */
    val energyCostPer100KmCents: Double?,
    /** Alle Kosten der gewählten Gruppen je km. */
    val totalCostPerKmCents: Double?,
    /** Summe aller Kosten der gewählten Gruppen im Zeitraum. */
    val totalCents: Long,
    val months: List<MonthBucket>,
    val mostExpensiveMonth: MonthBucket?,
)

object Statistics {

    fun compute(entries: List<LedgerEntry>, filter: StatsFilter = StatsFilter()): StatsResult {
        val inRange = entries.filter { filter.contains(it.date) }
        val fuel = inRange.filter { it.kind == EntryKind.FUEL }.sortedWith(odometerOrder)

        val odometers = inRange.mapNotNull { it.odometerKm }
        val distance = if (odometers.size >= 2) (odometers.max() - odometers.min()).takeIf { it > 0 } else null

        val consumption = EnergyUnit.entries.mapNotNull { unit ->
            averageConsumption(fuel.filter { it.unit == unit })?.let { unit to it }
        }.toMap()

        // Die erste Tankung im Zeitraum „öffnet“ die Strecke: ihr Kraftstoff wurde vorher verfahren.
        // Deshalb zählen für €/km nur die Tankungen danach, bezogen auf die Strecke der Tankungen.
        val fuelDistance = fuel.mapNotNull { it.odometerKm }.let { o ->
            if (o.size >= 2) (o.max() - o.min()).takeIf { it > 0 } else null
        }
        val fuelCostAfterFirst = fuel.drop(1)
            .filter { it.countsAsCost(filter.includeExcluded) }
            .sumOf { it.amountCents }
        val energyCostPer100 = if (CostGroup.FUEL in filter.groups && fuelDistance != null) {
            fuelCostAfterFirst * 100.0 / fuelDistance
        } else {
            null
        }

        val otherCosts = inRange
            .filter { it.kind == EntryKind.COST && it.group in filter.groups }
            .sumOf { it.amountCents }
        val perKmFuelPart = if (CostGroup.FUEL in filter.groups) fuelCostAfterFirst else 0L
        val totalPerKm = distance?.let { (perKmFuelPart + otherCosts).toDouble() / it }

        val months = monthlyBuckets(inRange, filter)
        return StatsResult(
            distanceKm = distance,
            consumptionPer100Km = consumption,
            energyCostPer100KmCents = energyCostPer100,
            totalCostPerKmCents = totalPerKm,
            totalCents = months.sumOf { it.totalCents },
            months = months,
            mostExpensiveMonth = months.filter { it.totalCents > 0 }.maxByOrNull { it.totalCents },
        )
    }

    /**
     * Durchschnittsverbrauch über alle vollständigen Intervalle zwischen zwei Volltankungen.
     * Teiltankungen werden bis zur nächsten Volltankung aufsummiert. „Vorherige Tankung fehlt“
     * verwirft das laufende Intervall, weil Menge oder Strecke dann nicht stimmen.
     */
    fun averageConsumption(entriesOfOneUnit: List<LedgerEntry>): Double? {
        var quantity = 0.0
        var distance = 0
        intervals(entriesOfOneUnit).forEach { (q, d) -> quantity += q; distance += d }
        return if (distance > 0) quantity * 100.0 / distance else null
    }

    /** Verbrauch je Volltankung (Eintrags-ID → l bzw. kWh je 100 km), für die Zeitleiste. */
    fun consumptionByEntry(entries: List<LedgerEntry>): Map<String, Double> {
        val result = mutableMapOf<String, Double>()
        EnergyUnit.entries.forEach { unit ->
            walk(entries.filter { it.kind == EntryKind.FUEL && it.unit == unit }) { entry, q, d ->
                result[entry.id] = q * 100.0 / d
            }
        }
        return result
    }

    private fun intervals(entries: List<LedgerEntry>): List<Pair<Double, Int>> {
        val list = mutableListOf<Pair<Double, Int>>()
        walk(entries) { _, q, d -> list += q to d }
        return list
    }

    private inline fun walk(entries: List<LedgerEntry>, onInterval: (LedgerEntry, Double, Int) -> Unit) {
        var anchor: Int? = null
        var accumulated = 0.0
        for (e in entries.filter { it.odometerKm != null && it.quantity != null }.sortedWith(odometerOrder)) {
            val odo = e.odometerKm!!
            if (e.missedPrevious) {
                anchor = null
                accumulated = 0.0
            }
            if (anchor == null) {
                if (e.fullTank) anchor = odo
                continue
            }
            accumulated += e.quantity!!
            if (e.fullTank) {
                val d = odo - anchor
                if (d > 0) onInterval(e, accumulated, d)
                anchor = odo
                accumulated = 0.0
            }
        }
    }

    private fun monthlyBuckets(entries: List<LedgerEntry>, filter: StatsFilter): List<MonthBucket> {
        val counted = entries.filter { it.group in filter.groups && it.countsAsCost(filter.includeExcluded) }
        if (counted.isEmpty()) return emptyList()
        val sums = counted.groupBy { YearMonth.from(it.date) }
            .mapValues { (_, list) -> list.groupBy { it.group }.mapValues { (_, l) -> l.sumOf { it.amountCents } } }
        val first = sums.keys.min()
        val last = sums.keys.max()
        return generateSequence(first) { it.plusMonths(1) }
            .takeWhile { !it.isAfter(last) }
            .map { MonthBucket(it, sums[it].orEmpty()) }
            .toList()
    }

    private val odometerOrder = compareBy<LedgerEntry>({ it.odometerKm ?: Int.MAX_VALUE }, { it.date })
}
