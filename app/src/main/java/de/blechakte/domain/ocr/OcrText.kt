package de.blechakte.domain.ocr

import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** Ein erkanntes Textstück (eine Zeile der Texterkennung) mit seiner Lage im Bild in Pixeln. */
data class OcrElement(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val page: Int = 0,
)

/**
 * Ein aus dem Beleg gelesener Wert für die Vorschlagskarte im Formular.
 * [key] benennt den Wert für die Auswahl beim Übernehmen (siehe `only` der Belegarten).
 */
data class OcrField(val label: String, val value: String, val sure: Boolean = true, val key: String = label)

object OcrLayout {
    /**
     * Fasst Textstücke zu Belegzeilen zusammen. Die Texterkennung liefert „Diesel“ links und „74,49 EUR“
     * rechts oft als getrennte Stücke; für die Auswertung gehören sie in eine Zeile. Stücke, deren Mitte
     * auf gleicher Höhe liegt, bilden eine Zeile und werden von links nach rechts verbunden.
     */
    fun rows(elements: List<OcrElement>): List<String> {
        val result = mutableListOf<String>()
        elements.filter { it.text.isNotBlank() }.groupBy { it.page }.toSortedMap().values.forEach { page ->
            val rows = mutableListOf<MutableList<OcrElement>>()
            page.sortedBy { it.top + it.bottom }.forEach { e ->
                val row = rows.lastOrNull()
                if (row != null && sameRow(row, e)) row += e else rows += mutableListOf(e)
            }
            rows.forEach { row -> result += row.sortedBy { it.left }.joinToString(" ") { it.text.trim() } }
        }
        return result
    }

    /**
     * Verglichen wird mit der mittleren Lage der bisherigen Zeile, nicht mit ihrer Gesamthöhe: Sonst wächst
     * die Zeile mit jedem Stück und zieht bei engem Zeilenabstand (Teiletabellen, Nadeldrucker) oder leicht
     * schiefem Papier die nächsten Zeilen mit hinein.
     */
    private fun sameRow(row: List<OcrElement>, e: OcrElement): Boolean {
        val top = row.map { it.top }.average()
        val bottom = row.map { it.bottom }.average()
        val overlap = min(bottom, e.bottom.toDouble()) - max(top, e.top.toDouble())
        val smaller = min(bottom - top, (e.bottom - e.top).toDouble()).coerceAtLeast(1.0)
        // Mindestens die halbe Höhe des kleineren Stücks muss sich überdecken.
        return overlap * 2 > smaller
    }
}

/** Eine Zahl im Text mit ihrer Position und der Anzahl Nachkommastellen. */
data class OcrNumber(val value: Double, val decimals: Int, val start: Int, val end: Int) {
    val cents: Long get() = (value * 100).roundToLong()
    val milli: Long get() = (value * 1000).roundToLong()
}

/** Gemeinsame Bausteine der Beleg-Auswertung: Zahlen, Beträge, Datumsangaben. */
object OcrParse {
    private val numberPattern = Regex("""(?<![\w,.])\d(?:[\d.,]*\d)?(?!\d)""")

    /**
     * Alle Zahlen einer Zeile. Mit Komma: Komma ist das Dezimalzeichen, Punkte sind Tausendertrenner.
     * Ohne Komma: ein einzelner Punkt mit ein bis drei Ziffern danach gilt als Dezimalzeichen
     * (Kassen drucken oft „1.759“ oder „74.49“), es sei denn [dotIsThousands] ist gesetzt und es folgen drei Ziffern.
     */
    fun numbers(row: String, dotIsThousands: Boolean = false): List<OcrNumber> =
        numberPattern.findAll(row).mapNotNull { m ->
            val raw = m.value
            val normalized: String
            val decimals: Int
            when {
                raw.contains(',') -> {
                    if (raw.count { it == ',' } > 1) return@mapNotNull null
                    decimals = raw.length - raw.lastIndexOf(',') - 1
                    normalized = raw.replace(".", "").replace(',', '.')
                }
                raw.contains('.') -> {
                    val parts = raw.split('.')
                    val allGroups = parts.drop(1).all { it.length == 3 } && parts.first().length in 1..3
                    if (parts.size > 2 || (dotIsThousands && allGroups)) {
                        if (!allGroups) return@mapNotNull null
                        decimals = 0
                        normalized = raw.replace(".", "")
                    } else {
                        decimals = parts[1].length
                        normalized = raw
                    }
                }
                else -> {
                    decimals = 0
                    normalized = raw
                }
            }
            val value = normalized.toDoubleOrNull() ?: return@mapNotNull null
            OcrNumber(value, decimals, m.range.first, m.range.last + 1)
        }.toList()

    /** Geldbeträge einer Zeile: Zahlen mit genau zwei Nachkommastellen, keine Prozentsätze. */
    fun amounts(row: String): List<OcrNumber> {
        val dateRanges = dates(row).map { it.first }
        return numbers(row, dotIsThousands = true).filter { n ->
            n.decimals == 2 && !followedByPercent(row, n) &&
                // „07.01.“ ist Tag und Monat, kein Betrag von 7,01 (Kartenbelege: „AS-Zeit 07.01. 15:38“).
                !(row.substring(n.start, n.end).let { it.contains('.') && !it.contains(',') } && row.getOrNull(n.end) == '.') &&
                dateRanges.none { r -> n.start <= r.last && n.end > r.first }
        }
    }

    fun followedByPercent(row: String, n: OcrNumber): Boolean = row.substring(n.end).trimStart().startsWith("%")

    /** Erster Betrag hinter dem Schlüsselwort in derselben Zeile, sonst der Betrag der Folgezeile, wenn die Zeile selbst keinen hat. */
    fun amountAfter(rows: List<String>, keyword: Regex, skip: Regex? = null): OcrNumber? {
        rows.forEachIndexed { i, row ->
            val m = keyword.find(row) ?: return@forEachIndexed
            if (skip != null && skip.containsMatchIn(row)) return@forEachIndexed
            amounts(row).firstOrNull { it.start >= m.range.last }?.let { return it }
            if (amounts(row).isEmpty()) {
                rows.getOrNull(i + 1)?.let { next ->
                    val a = amounts(next)
                    if (a.size == 1 && next.count { it.isLetter() } <= 4) return a.first()
                }
            }
        }
        return null
    }

    /**
     * Die Texterkennung setzt auf Fotos oft ein Leerzeichen hinter den Punkt („07.01. 2026“, „07. 01.26“).
     * Ein zweistelliges Jahr gilt nur ohne Leerzeichen davor und ohne Doppelpunkt dahinter, damit
     * „07.01. 15:38“ (Datum ohne Jahr, dann Uhrzeit) nicht als 2015 gelesen wird.
     */
    private val datePattern = Regex("""(?<!\d)(\d{1,2})[./] ?(\d{1,2})[./](?: ?(\d{4})(?!\d)|(\d{2})(?![\d:]))""")
    private val isoDatePattern = Regex("""(?<!\d)(\d{4})-(\d{2})-(\d{2})(?!\d)""")

    /** Alle gültigen Datumsangaben einer Zeile (TT.MM.JJJJ, TT.MM.JJ, TT/MM/JJJJ, JJJJ-MM-TT). */
    fun dates(row: String): List<Pair<IntRange, LocalDate>> {
        val found = datePattern.findAll(row).mapNotNull { m ->
            val (d, mo, y4, y2) = m.destructured
            val year = if (y4.isNotEmpty()) y4.toInt() else 2000 + y2.toInt()
            runCatching { LocalDate.of(year, mo.toInt(), d.toInt()) }.getOrNull()
                ?.takeIf { it.year in 1990..2100 }?.let { m.range to it }
        } + isoDatePattern.findAll(row).mapNotNull { m ->
            val (y, mo, d) = m.destructured
            runCatching { LocalDate.of(y.toInt(), mo.toInt(), d.toInt()) }.getOrNull()?.let { m.range to it }
        }
        return found.sortedBy { it.first.first }.toList()
    }

    fun firstDate(rows: List<String>): LocalDate? = rows.firstNotNullOfOrNull { dates(it).firstOrNull()?.second }

    /** Datum hinter einem Schlüsselwort (gleiche Zeile, sonst Folgezeile). */
    fun dateAfter(rows: List<String>, keyword: Regex): LocalDate? {
        rows.forEachIndexed { i, row ->
            val m = keyword.find(row) ?: return@forEachIndexed
            dates(row).firstOrNull { it.first.first >= m.range.last }?.let { return it.second }
            if (dates(row).isEmpty()) rows.getOrNull(i + 1)?.let { next -> dates(next).firstOrNull()?.let { return it.second } }
        }
        return null
    }

    private val postalRow = Regex("""(?<!\d)(\d{5})\s+([A-ZÄÖÜ][A-Za-zÄÖÜäöüß./() -]{1,40})""")
    private val streetRow = Regex("""(?i)(str\.|straße|strasse|weg|platz|allee|ring|damm|chaussee|gasse|ufer|markt|hof)\b.*\d|^[A-ZÄÖÜ][A-Za-zÄÖÜäöüß. -]{2,40}\s\d{1,4}\s?[a-zA-Z]?$""")

    /** Anschrift aus „Straße Nr.“ und „PLZ Ort“ (gleiche Zeile oder zwei aufeinanderfolgende Zeilen). */
    fun address(rows: List<String>): String? {
        rows.forEachIndexed { i, row ->
            val m = postalRow.find(row) ?: return@forEachIndexed
            val city = "${m.groupValues[1]} ${m.groupValues[2].trim().trimEnd('.', ',', '-')}"
            val before = row.substring(0, m.range.first).trim().trimEnd(',', '·', '-', '|').trim()
            val street = when {
                streetRow.containsMatchIn(before) -> before
                i > 0 && streetRow.containsMatchIn(rows[i - 1].trim()) -> rows[i - 1].trim()
                else -> null
            }
            return listOfNotNull(street, city).joinToString(", ")
        }
        return null
    }
}
