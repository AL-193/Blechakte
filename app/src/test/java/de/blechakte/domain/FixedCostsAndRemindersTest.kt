package de.blechakte.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class FixedCostsAndRemindersTest {
    private fun d(s: String) = LocalDate.parse(s)

    private fun insurance(from: String, to: String, cents: Long) = LedgerEntry(
        id = "ins$from", vehicleId = "v", kind = EntryKind.INSURANCE, date = d(from), periodEnd = d(to),
        odometerKm = null, title = "HUK", amountCents = cents,
    )

    private fun fuel(id: String, date: String, odo: Int, cents: Long) = LedgerEntry(
        id = id, vehicleId = "v", kind = EntryKind.FUEL, date = d(date), odometerKm = odo, title = "Tanke",
        amountCents = cents, quantity = 40.0, unit = EnergyUnit.LITER,
    )

    @Test
    fun `Jahresbeitrag ergibt zwoelf gleiche Monate`() {
        val parts = MonthAllocation.allocate(60_000, d("2026-01-01"), d("2026-12-31"))
        assertEquals(12, parts.size)
        assertEquals(setOf(5_000L), parts.values.toSet())
    }

    @Test
    fun `Summe bleibt exakt, angebrochene Monate anteilig`() {
        // 15.03.–14.03.: März 2026 zählt 17/31, März 2027 14/31, dazwischen elf volle Monate.
        val parts = MonthAllocation.allocate(100_000, d("2026-03-15"), d("2027-03-14"))
        assertEquals(13, parts.size)
        assertEquals(100_000L, parts.values.sum())
        val full = parts.getValue(YearMonth.of(2026, 6))
        assertEquals(full.toDouble() * 17 / 31, parts.getValue(YearMonth.of(2026, 3)).toDouble(), 1.0)
        assertEquals(full.toDouble() * 14 / 31, parts.getValue(YearMonth.of(2027, 3)).toDouble(), 1.0)
        // Betrag, der sich nicht glatt teilen lässt
        assertEquals(10_000L, MonthAllocation.allocate(10_000, d("2026-01-01"), d("2026-03-31")).values.sum())
    }

    @Test
    fun `Einschraenkung auf einen Zeitraum`() {
        val q1 = MonthAllocation.allocate(60_000, d("2026-01-01"), d("2026-12-31"), d("2026-01-01"), d("2026-03-31"))
        assertEquals(listOf(YearMonth.of(2026, 1), YearMonth.of(2026, 2), YearMonth.of(2026, 3)), q1.keys.toList())
        assertEquals(15_000L, q1.values.sum())
        // Halber April
        assertEquals(2_500L, MonthAllocation.amountWithin(60_000, d("2026-01-01"), d("2026-12-31"), d("2026-04-01"), d("2026-04-15")))
        assertEquals(0L, MonthAllocation.amountWithin(60_000, d("2026-01-01"), d("2026-12-31"), d("2027-01-01"), null))
    }

    @Test
    fun `Versicherung wird in der Statistik verteilt und nur bis heute gezaehlt`() {
        val entries = listOf(insurance("2026-01-01", "2026-12-31", 60_000))
        val r = Statistics.compute(entries, today = d("2026-06-30"))
        assertEquals(6, r.months.size)
        assertEquals(30_000L, r.totalCents)
        assertEquals(mapOf(CostGroup.FIXED to 5_000L), r.months.first().centsByGroup)

        val without = Statistics.compute(entries, StatsFilter(groups = setOf(CostGroup.FUEL)), today = d("2026-06-30"))
        assertEquals(0L, without.totalCents)
    }

    @Test
    fun `Kosten je km enthalten anteilige Fixkosten fuer die gemessene Strecke`() {
        val entries = listOf(
            insurance("2026-01-01", "2026-12-31", 60_000),
            fuel("a", "2026-03-01", 10_000, 6_000),
            fuel("b", "2026-03-31", 11_000, 7_000),
        )
        val r = Statistics.compute(entries, today = d("2026-12-31"))
        // Zweite Tankung 70 € + Versicherung für März 50 € = 120 € auf 1.000 km
        assertEquals(12.0, r.totalCostPerKmCents!!, 1e-9)
    }

    @Test
    fun `Unfallkosten und Erstattung bilden eine eigene Gruppe`() {
        val repair = LedgerEntry(
            id = "c", vehicleId = "v", kind = EntryKind.COST, date = d("2026-05-10"), odometerKm = null,
            title = "Karosserie Meier", amountCents = 250_000, category = CostCategory.REPAIR, accidentId = "acc",
        )
        val refund = LedgerEntry(
            id = "acc:erstattung", vehicleId = "v", kind = EntryKind.REIMBURSEMENT, date = d("2026-06-02"),
            odometerKm = null, title = "Allianz", amountCents = -220_000, accidentId = "acc",
        )
        assertEquals(CostGroup.ACCIDENT, repair.group)
        val r = Statistics.compute(listOf(repair, refund), today = d("2026-12-31"))
        assertEquals(30_000L, r.totalCents) // Eigenanteil
        assertEquals(YearMonth.of(2026, 5), r.mostExpensiveMonth!!.month)
        val withoutAccident = Statistics.compute(listOf(repair, refund), StatsFilter(groups = CostGroup.entries.toSet() - CostGroup.ACCIDENT))
        assertEquals(0L, withoutAccident.totalCents)
    }

    @Test
    fun `Termin-Status nach Datum und km`() {
        val today = d("2026-11-11")
        assertEquals(ReminderState.UPCOMING, ReminderLogic.state(d("2027-03-01"), null, 30, today, null))
        assertEquals(ReminderState.DUE_SOON, ReminderLogic.state(d("2026-12-01"), null, 30, today, null))
        assertEquals(ReminderState.OVERDUE, ReminderLogic.state(d("2026-11-10"), null, 30, today, null))
        assertEquals(ReminderState.DUE_SOON, ReminderLogic.state(d("2026-11-11"), null, 0, today, null))
        // km: bald fällig ab 1.000 km vorher, überfällig ab Erreichen
        assertEquals(ReminderState.UPCOMING, ReminderLogic.state(null, 120_000, 30, today, 118_000))
        assertEquals(ReminderState.DUE_SOON, ReminderLogic.state(null, 120_000, 30, today, 119_200))
        assertEquals(ReminderState.OVERDUE, ReminderLogic.state(null, 120_000, 30, today, 120_000))
        // Das dringendere Kriterium gewinnt; ohne bekannten km-Stand zählt nur das Datum
        assertEquals(ReminderState.OVERDUE, ReminderLogic.state(d("2027-06-01"), 120_000, 30, today, 121_000))
        assertEquals(ReminderState.UPCOMING, ReminderLogic.state(d("2027-06-01"), 120_000, 30, today, null))
    }

    @Test
    fun `Termin-Texte`() {
        val today = d("2026-11-11")
        assertEquals("in 12 Tagen (23.11.2026)", ReminderLogic.dueText(d("2026-11-23"), null, today, null))
        assertEquals("seit 3 Tagen überfällig (08.11.2026)", ReminderLogic.dueText(d("2026-11-08"), null, today, null))
        assertEquals("heute (11.11.2026) · in 800 km (bei 120.000 km)", ReminderLogic.dueText(today, 120_000, today, 119_200))
        assertEquals("bei 120.000 km", ReminderLogic.dueText(null, 120_000, today, null))
    }

    @Test
    fun `Wiederholung - HU ab Faelligkeit, Service ab Erledigung`() {
        val done = d("2026-11-11")
        assertEquals(
            ReminderLogic.Next(d("2028-10-31"), null),
            ReminderLogic.next(ReminderType.INSPECTION, d("2026-10-31"), null, 24, null, done, null),
        )
        assertEquals(
            ReminderLogic.Next(d("2027-11-11"), 135_500),
            ReminderLogic.next(ReminderType.SERVICE, d("2026-10-01"), 120_000, 12, 15_000, done, 120_500),
        )
        assertNull(ReminderLogic.next(ReminderType.CUSTOM, d("2026-10-01"), null, null, null, done, null))
    }
}
