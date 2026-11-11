package de.blechakte.domain

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Deutsche Zahlen- und Datumsformate, unabhängig von der Gerätesprache.
 *
 * Geldbeträge werden überall als Cent (Long) geführt, Literpreise als Tausendstel Euro (Long),
 * damit keine Rundungsfehler aus Double-Rechnungen in Summen landen.
 */
object Formats {
    private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.GERMANY)
    private val monthFormat = DateTimeFormatter.ofPattern("MMM yyyy", Locale.GERMANY)

    fun date(date: LocalDate): String = date.format(dateFormat)

    fun month(month: YearMonth): String = month.format(monthFormat)

    /** „01.01.2026 – 31.12.2026“ */
    fun period(start: LocalDate, end: LocalDate): String = "${date(start)} – ${date(end)}"

    /** 6450 → "64,50" (ohne Tausenderpunkte, für CSV). */
    fun centsPlain(cents: Long): String {
        val sign = if (cents < 0) "-" else ""
        val a = abs(cents)
        return "$sign${a / 100},${(a % 100).toString().padStart(2, '0')}"
    }

    /** 123456 → "1.234,56 €". */
    fun euro(cents: Long): String {
        val sign = if (cents < 0) "-" else ""
        val a = abs(cents)
        return "$sign${groupThousands(a / 100)},${(a % 100).toString().padStart(2, '0')} €"
    }

    /** 1789 → "1,789" (Literpreis in Tausendstel Euro). */
    fun milliPlain(milli: Long): String {
        val sign = if (milli < 0) "-" else ""
        val a = abs(milli)
        return "$sign${a / 1000},${(a % 1000).toString().padStart(3, '0')}"
    }

    /** Dezimalzahl mit fester Nachkommastellenzahl und Komma: 45.5, 2 → "45,50". */
    fun decimal(value: Double, digits: Int): String =
        String.format(Locale.GERMANY, "%.${digits}f", value)

    fun km(km: Int): String = "${groupThousands(km.toLong())} km"

    private fun groupThousands(n: Long): String =
        n.toString().reversed().chunked(3).joinToString(".").reversed()

    /**
     * Liest eine vom Nutzer eingegebene Zahl. Akzeptiert „1,789“, „1.789“, „1.234,56“, „ 64 “.
     * Enthält die Eingabe ein Komma, sind Punkte Tausendertrenner; sonst ist ein einzelner Punkt
     * das Dezimalzeichen (häufige Eingabe auf englischen Tastaturen).
     */
    fun parseDecimal(input: String): Double? {
        val s = input.trim().replace(" ", "").replace("€", "")
        if (s.isEmpty()) return null
        val normalized = if (s.contains(',')) s.replace(".", "").replace(',', '.') else s
        if (normalized.count { it == '.' } > 1) return null
        return normalized.toDoubleOrNull()
    }

    fun parseCents(input: String): Long? = parseDecimal(input)?.let { (it * 100).roundToLong() }

    fun parseMilli(input: String): Long? = parseDecimal(input)?.let { (it * 1000).roundToLong() }

    fun parseInt(input: String): Int? = input.trim().replace(".", "").replace(" ", "").toIntOrNull()

    fun parseDate(input: String): LocalDate? =
        runCatching { LocalDate.parse(input.trim(), dateFormat) }.getOrNull()
}
