package de.blechakte.domain

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Verteilt einen Betrag (Versicherung, Kfz-Steuer) über seinen Zeitraum auf Kalendermonate.
 *
 * Gewicht eines Monats = abgedeckte Tage ÷ Tage des Monats. Ein Jahresbeitrag vom 01.01. bis 31.12.
 * ergibt so zwölf gleiche Teile; angebrochene Monate zählen anteilig. Die Summe der Teile ist
 * immer exakt der Betrag (Restcents gehen an die Monate mit dem größten Rundungsrest).
 */
object MonthAllocation {

    /**
     * @param from/to optionale Einschränkung (z. B. Filterzeitraum): Monate außerhalb entfallen,
     * angeschnittene Monate zählen nach Tagen.
     */
    fun allocate(
        amountCents: Long,
        start: LocalDate,
        end: LocalDate,
        from: LocalDate? = null,
        to: LocalDate? = null,
    ): Map<YearMonth, Long> {
        val last = if (end.isBefore(start)) start else end
        val months = generateSequence(YearMonth.from(start)) { it.plusMonths(1) }
            .takeWhile { !it.isAfter(YearMonth.from(last)) }
            .toList()
        val covered = months.associateWith { days(it, start, last) }
        val weights = months.map { covered.getValue(it).toDouble() / it.lengthOfMonth() }
        val totalWeight = weights.sum()

        // Exakte Verteilung des vollen Betrags (größter Rest zuerst).
        val sign = if (amountCents < 0) -1 else 1
        val amount = abs(amountCents)
        val raw = weights.map { amount * it / totalWeight }
        val base = raw.map { it.toLong() }.toMutableList()
        var rest = amount - base.sum()
        raw.indices.sortedByDescending { raw[it] - base[it] }.forEach { i ->
            if (rest > 0) {
                base[i] += 1
                rest--
            }
        }

        val lower = if (from != null && from.isAfter(start)) from else start
        val upper = if (to != null && to.isBefore(last)) to else last
        val result = LinkedHashMap<YearMonth, Long>()
        months.forEachIndexed { i, month ->
            val inRange = if (upper.isBefore(lower)) 0 else days(month, lower, upper)
            val full = covered.getValue(month)
            val part = when (inRange) {
                0 -> return@forEachIndexed
                full -> base[i]
                else -> (base[i].toDouble() * inRange / full).roundToLong()
            }
            result[month] = sign * part
        }
        return result
    }

    /** Anteil des Betrags, der in [from, to] fällt. */
    fun amountWithin(amountCents: Long, start: LocalDate, end: LocalDate, from: LocalDate?, to: LocalDate?): Long =
        allocate(amountCents, start, end, from, to).values.sum()

    /** Tage von [month], die in [start, end] liegen. */
    private fun days(month: YearMonth, start: LocalDate, end: LocalDate): Int {
        val a = maxOf(month.atDay(1), start)
        val b = minOf(month.atEndOfMonth(), end)
        return if (b.isBefore(a)) 0 else ChronoUnit.DAYS.between(a, b).toInt() + 1
    }
}
