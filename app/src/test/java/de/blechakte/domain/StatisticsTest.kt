package de.blechakte.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class StatisticsTest {

    private fun fuel(
        id: String,
        date: String,
        odo: Int,
        liters: Double,
        cents: Long,
        full: Boolean = true,
        missed: Boolean = false,
        excluded: Boolean = false,
        unit: EnergyUnit = EnergyUnit.LITER,
        trailer: TrailerUse = TrailerUse.NONE,
    ) = LedgerEntry(
        id = id, vehicleId = "v", kind = EntryKind.FUEL, date = LocalDate.parse(date), odometerKm = odo,
        title = "Tanke", amountCents = cents, quantity = liters, unit = unit, fullTank = full,
        missedPrevious = missed, excludeFromCosts = excluded, trailer = trailer,
    )

    @Test
    fun `Verbrauch mit Anhaenger und Mehrverbrauch`() {
        val entries = listOf(
            fuel("a", "2026-01-01", 10_000, 40.0, 6_000),
            fuel("b", "2026-01-15", 11_000, 70.0, 10_000),
            fuel("c", "2026-02-01", 11_500, 50.0, 7_000, trailer = TrailerUse.MOSTLY),
            fuel("d", "2026-02-10", 12_000, 40.0, 6_000, trailer = TrailerUse.PARTLY),
        )
        val r = Statistics.compute(entries, today = LocalDate.parse("2026-03-01"))
        val t = r.trailerConsumption.getValue(EnergyUnit.LITER)
        // Mit Anhänger: (50 + 40) l auf 1.000 km; ohne: 70 l auf 1.000 km.
        assertEquals(9.0, t.withPer100Km, 1e-9)
        assertEquals(1_000, t.withKm)
        assertEquals(7.0, t.withoutPer100Km!!, 1e-9)
        assertEquals(2.0, t.extraPer100Km!!, 1e-9)
        // Der Gesamtverbrauch bleibt über alle Strecken.
        assertEquals(8.0, r.consumptionPer100Km.getValue(EnergyUnit.LITER), 1e-9)
    }

    @Test
    fun `Teiltankung mit Anhaenger zaehlt fuer die ganze Strecke bis zur Volltankung`() {
        val entries = listOf(
            fuel("a", "2026-01-01", 10_000, 40.0, 6_000),
            fuel("b", "2026-01-05", 10_300, 20.0, 3_000, full = false, trailer = TrailerUse.PARTLY),
            fuel("c", "2026-01-10", 10_700, 22.0, 3_300),
        )
        val t = Statistics.trailerConsumption(entries)!!
        assertEquals(700, t.withKm)
        assertNull(t.withoutPer100Km)
        assertNull(t.extraPer100Km)
    }

    @Test
    fun `ohne Anhaenger-Fahrten gibt es keine Anhaenger-Auswertung`() {
        val entries = listOf(
            fuel("a", "2026-01-01", 10_000, 40.0, 6_000, trailer = TrailerUse.MOSTLY),
            fuel("b", "2026-01-15", 10_800, 48.0, 7_200),
        )
        // Die Stufe der ersten Tankung gilt für die Strecke davor, die nicht gemessen ist.
        assertNull(Statistics.trailerConsumption(entries))
        assertEquals(emptyMap<EnergyUnit, TrailerConsumption>(), Statistics.compute(entries).trailerConsumption)
    }

    @Test
    fun `gefahrene km seit der vorigen Tankung je Eintrag`() {
        val entries = listOf(
            fuel("a", "2026-01-01", 10_000, 40.0, 6_000),
            fuel("b", "2026-01-05", 10_300, 20.0, 3_000, full = false),
            fuel("c", "2026-01-10", 10_900, 30.0, 4_500, missed = true),
            fuel("d", "2026-01-20", 11_512, 45.0, 7_000),
            cost("k", "2026-01-12", 10_000, CostCategory.SERVICE, odo = 11_000),
        )
        assertEquals(mapOf("b" to 300, "d" to 612), Statistics.distanceByEntry(entries))
    }

    @Test
    fun `Durchschnitt der letzten fuenf Tankfuellungen`() {
        val distances = listOf(400, 500, 600, 600, 640, 660, 700)
        var odo = 10_000
        val entries = mutableListOf(fuel("s", "2026-01-01", odo, 40.0, 6_000))
        distances.forEachIndexed { i, d ->
            odo += d
            entries += fuel("f$i", "2026-02-${(i + 1).toString().padStart(2, '0')}", odo, 40.0, 6_000)
        }
        // Teiltankungen zählen zur Strecke bis zur nächsten Volltankung.
        assertEquals(640, Statistics.averageFillDistance(entries))
        assertNull(Statistics.averageFillDistance(entries.take(1)))
        val withPartial = listOf(
            fuel("a", "2026-01-01", 10_000, 40.0, 6_000),
            fuel("b", "2026-01-05", 10_300, 20.0, 3_000, full = false),
            fuel("c", "2026-01-10", 10_900, 30.0, 4_500),
        )
        assertEquals(900, Statistics.averageFillDistance(withPartial))
    }

    private fun cost(id: String, date: String, cents: Long, category: CostCategory, odo: Int? = null) = LedgerEntry(
        id = id, vehicleId = "v", kind = EntryKind.COST, date = LocalDate.parse(date), odometerKm = odo,
        title = "Werkstatt", amountCents = cents, category = category,
    )

    @Test
    fun `Verbrauch zwischen zwei Volltankungen`() {
        val entries = listOf(
            fuel("a", "2026-01-01", 10_000, 40.0, 6_000),
            fuel("b", "2026-01-15", 10_800, 48.0, 7_200),
        )
        val r = Statistics.compute(entries)
        assertEquals(6.0, r.consumptionPer100Km.getValue(EnergyUnit.LITER), 1e-9)
        assertEquals(800, r.distanceKm)
        // Nur die zweite Tankung zählt für die Strecke: 72,00 € / 800 km × 100 = 9,00 €/100 km
        assertEquals(900.0, r.energyCostPer100KmCents!!, 1e-9)
    }

    @Test
    fun `Teiltankungen werden bis zur nächsten Volltankung summiert`() {
        val entries = listOf(
            fuel("a", "2026-01-01", 10_000, 40.0, 6_000),
            fuel("b", "2026-01-05", 10_300, 20.0, 3_000, full = false),
            fuel("c", "2026-01-10", 10_700, 22.0, 3_300),
        )
        assertEquals(6.0, Statistics.averageConsumption(entries)!!, 1e-9)
        val perEntry = Statistics.consumptionByEntry(entries)
        assertEquals(setOf("c"), perEntry.keys)
        assertEquals(6.0, perEntry.getValue("c"), 1e-9)
    }

    @Test
    fun `fehlende vorherige Tankung verwirft das Intervall`() {
        val entries = listOf(
            fuel("a", "2026-01-01", 10_000, 40.0, 6_000),
            fuel("b", "2026-02-01", 12_000, 50.0, 7_500, missed = true),
            fuel("c", "2026-02-10", 12_500, 30.0, 4_500),
        )
        // Nur b→c ist gültig: 30 l auf 500 km
        assertEquals(6.0, Statistics.averageConsumption(entries)!!, 1e-9)
    }

    @Test
    fun `ohne zwei Volltankungen kein Verbrauch`() {
        assertNull(Statistics.averageConsumption(listOf(fuel("a", "2026-01-01", 10_000, 40.0, 6_000))))
    }

    @Test
    fun `Strom und Benzin beim Plug-in getrennt`() {
        val entries = listOf(
            fuel("a", "2026-01-01", 1_000, 30.0, 5_000),
            fuel("b", "2026-01-02", 1_050, 10.0, 400, unit = EnergyUnit.KWH),
            fuel("c", "2026-01-03", 1_100, 8.0, 320, unit = EnergyUnit.KWH),
            fuel("d", "2026-01-20", 1_600, 30.0, 5_000),
        )
        val r = Statistics.compute(entries)
        assertEquals(5.0, r.consumptionPer100Km.getValue(EnergyUnit.LITER), 1e-9)
        assertEquals(16.0, r.consumptionPer100Km.getValue(EnergyUnit.KWH), 1e-9)
    }

    @Test
    fun `ausgeschlossene Tankkarten-Tankung zählt für Verbrauch, nicht für Kosten`() {
        val entries = listOf(
            fuel("a", "2026-01-01", 10_000, 40.0, 6_000),
            fuel("b", "2026-01-15", 10_800, 48.0, 7_200, excluded = true),
            cost("s", "2026-01-20", 20_000, CostCategory.SERVICE),
        )
        val r = Statistics.compute(entries)
        assertEquals(6.0, r.consumptionPer100Km.getValue(EnergyUnit.LITER), 1e-9)
        assertEquals(0.0, r.energyCostPer100KmCents!!, 1e-9)
        // Monatssumme: erste Tankung 60 € + Service 200 €, ausgeschlossene Tankung fehlt
        assertEquals(26_000, r.totalCents)

        val all = Statistics.compute(entries, StatsFilter(includeExcluded = true))
        assertEquals(900.0, all.energyCostPer100KmCents!!, 1e-9)
        assertEquals(33_200, all.totalCents)
    }

    @Test
    fun `Filter nur Kraftstoff und Monate mit Lücken`() {
        val entries = listOf(
            fuel("a", "2026-01-10", 10_000, 40.0, 6_000),
            cost("s", "2026-03-05", 50_000, CostCategory.REPAIR),
            fuel("b", "2026-03-20", 10_800, 48.0, 7_200),
        )
        val onlyFuel = Statistics.compute(entries, StatsFilter(groups = setOf(CostGroup.FUEL)))
        assertEquals(listOf(YearMonth.of(2026, 1), YearMonth.of(2026, 2), YearMonth.of(2026, 3)), onlyFuel.months.map { it.month })
        assertEquals(0L, onlyFuel.months[1].totalCents)
        assertEquals(13_200, onlyFuel.totalCents)
        assertEquals(YearMonth.of(2026, 3), onlyFuel.mostExpensiveMonth!!.month)

        val withMaintenance = Statistics.compute(entries)
        assertEquals(63_200, withMaintenance.totalCents)
        // (72 € Tankung nach der ersten + 500 € Reparatur) / 800 km = 71,5 ct/km
        assertEquals(71.5, withMaintenance.totalCostPerKmCents!!, 1e-9)
    }

    @Test
    fun `Zeitraumfilter`() {
        val entries = listOf(
            fuel("a", "2025-12-10", 9_000, 40.0, 6_000),
            fuel("b", "2026-01-10", 10_000, 40.0, 6_000),
            fuel("c", "2026-02-10", 11_000, 40.0, 6_000),
        )
        val r = Statistics.compute(entries, StatsFilter(from = LocalDate.parse("2026-01-01")))
        assertEquals(1_000, r.distanceKm)
        assertEquals(4.0, r.consumptionPer100Km.getValue(EnergyUnit.LITER), 1e-9)
    }
}
