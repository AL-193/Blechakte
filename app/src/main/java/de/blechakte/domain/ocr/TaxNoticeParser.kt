package de.blechakte.domain.ocr

import de.blechakte.domain.Formats
import java.time.LocalDate

/** Aus einem Kraftfahrzeugsteuerbescheid gelesene Werte. Nicht Erkanntes bleibt null. */
data class TaxNotice(
    val periodStart: LocalDate? = null,
    val periodEnd: LocalDate? = null,
    /** Jahressteuer in Cent. */
    val amountCents: Long? = null,
    val noticeDate: LocalDate? = null,
    /** Kassenzeichen, wie gedruckt. */
    val reference: String? = null,
    val licensePlate: String? = null,
    /** Namen der Felder, bei denen die Erkennung unsicher ist (Property-Namen wie "noticeDate"). */
    val unsure: Set<String> = emptySet(),
) {
    val isEmpty: Boolean
        get() = periodStart == null && periodEnd == null && amountCents == null && noticeDate == null &&
            reference == null && licensePlate == null

    /** Nur erkannte Werte, mit deutscher Beschriftung für die Vorschlagskarte. */
    fun fields(): List<OcrField> = buildList {
        if (periodStart != null && periodEnd != null) {
            val sure = "periodStart" !in unsure && "periodEnd" !in unsure
            add(OcrField("Zeitraum", Formats.period(periodStart, periodEnd), sure, "period"))
        }
        if (amountCents != null) add(OcrField("Betrag", Formats.euro(amountCents), "amountCents" !in unsure, "amountCents"))
        if (reference != null) add(OcrField("Kassenzeichen", reference, "reference" !in unsure, "reference"))
        if (noticeDate != null) add(OcrField("Datum des Bescheids", Formats.date(noticeDate), "noticeDate" !in unsure, "noticeDate"))
        if (licensePlate != null) add(OcrField("Kennzeichen", licensePlate, "licensePlate" !in unsure, "licensePlate"))
    }

    /** Nur die angehakten Werte ([OcrField.key]); alle anderen gelten als nicht erkannt. */
    fun only(keys: Set<String>): TaxNotice = TaxNotice(
        periodStart = periodStart.takeIf { "period" in keys },
        periodEnd = periodEnd.takeIf { "period" in keys },
        amountCents = amountCents.takeIf { "amountCents" in keys },
        noticeDate = noticeDate.takeIf { "noticeDate" in keys },
        reference = reference.takeIf { "reference" in keys },
        licensePlate = licensePlate.takeIf { "licensePlate" in keys },
        unsure = unsure,
    )
}

object TaxNoticeParser {
    private val ci = RegexOption.IGNORE_CASE

    fun parse(rows: List<String>): TaxNotice {
        val clean = rows.map { it.trim() }.filter { it.isNotEmpty() }
        val unsure = mutableSetOf<String>()

        val period = period(clean)
        val amount = amount(clean)
        if (amount != null && !amount.second) unsure += "amountCents"
        val notice = noticeDate(clean, period?.first)
        if (notice != null && !notice.second) unsure += "noticeDate"
        val plate = licensePlate(clean)
        if (plate != null && !plate.second) unsure += "licensePlate"

        return TaxNotice(
            periodStart = period?.first,
            periodEnd = period?.second,
            amountCents = amount?.first,
            noticeDate = notice?.first,
            reference = reference(clean),
            licensePlate = plate?.first,
            unsure = unsure,
        )
    }

    // ---- Zeitraum ----

    private val rangeGap = Regex("""\s*(?:bis(?:\s+(?:zum|einschließlich))?|zum|[-–—])\s*""", ci)
    private val startKeys = listOf(
        Regex("""Zeit\s+ab(?:\s+dem)?""", ci),
        Regex("""Steuerpflicht\s+(?:ab|seit)(?:\s+dem)?""", ci),
        Regex("""(?<![\p{L}])Beginn""", ci),
        // Nur kleingeschrieben bzw. am Satzanfang und vor einer Zahl, damit das „AB“ im Kennzeichen nicht zählt.
        Regex("""(?<![\p{L}-])(?:ab|Ab)(?:\s+dem)?\s+(?=\d)"""),
    )

    /** Zeitraum des Bescheids. Ohne gedrucktes Ende gilt ein Jahr ab Beginn, das ist der Normalfall. */
    private fun period(rows: List<String>): Pair<LocalDate, LocalDate>? {
        for (row in rows) {
            val ds = OcrParse.dates(row)
            for (k in 0 until ds.size - 1) {
                val gap = row.substring(ds[k].first.last + 1, ds[k + 1].first.first)
                if (rangeGap.matches(gap) && ds[k + 1].second.isAfter(ds[k].second)) {
                    return ds[k].second to ds[k + 1].second
                }
            }
        }
        val start = startKeys.firstNotNullOfOrNull { OcrParse.dateAfter(rows, it) } ?: return null
        return start to start.plusYears(1).minusDays(1)
    }

    // ---- Betrag ----

    private val currencyAfter = Regex("""^\s*(?:€|EUR\b|Euro\b|,-|\.-)""", ci)
    private val currencyBefore = Regex("""(?<![\p{L}])(?:€|EUR|Euro)\s*$""", ci)
    private val amountKeys = listOf(
        Regex("""Jahressteuer""", ci),
        Regex("""Steuer\s+betr(?:ä|ae|a)gt""", ci),
        Regex("""festgesetzt\s+auf""", ci),
        Regex("""j(?:ä|ae|a)hrlich""", ci),
    )

    /** Beträge einer Zeile: zwei Nachkommastellen oder ganze Zahl mit Währung davor oder dahinter („EUR 284“, „284,- Euro“). */
    private fun amountsIn(row: String): List<OcrNumber> =
        OcrParse.numbers(row, dotIsThousands = true).filter { n ->
            n.value > 0 && !OcrParse.followedByPercent(row, n) &&
                (n.decimals == 2 || (n.decimals == 0 && (currencyAfter.containsMatchIn(row.substring(n.end)) ||
                    currencyBefore.containsMatchIn(row.substring(0, n.start)))))
        }

    /** Betrag in Cent und ob er sicher ist. */
    private fun amount(rows: List<String>): Pair<Long, Boolean>? {
        for (key in amountKeys) {
            rows.forEachIndexed { i, row ->
                val m = key.find(row) ?: return@forEachIndexed
                val here = amountsIn(row)
                here.firstOrNull { it.start >= m.range.last }?.let { return it.cents to true }
                if (here.isEmpty()) {
                    rows.getOrNull(i + 1)?.let { next ->
                        val a = amountsIn(next)
                        if (a.size == 1 && next.count { it.isLetter() } <= 4) return a.first().cents to true
                    }
                }
            }
        }
        // Betrag steht vor „jährlich“ („284,00 EUR jährlich“): brauchbar, aber weniger eindeutig.
        for (row in rows) {
            val m = amountKeys.last().find(row) ?: continue
            amountsIn(row).lastOrNull { it.end <= m.range.first }?.let { return it.cents to false }
        }
        return null
    }

    // ---- Datum des Bescheids ----

    private val noticeKeys = listOf(Regex("""Bescheid\s+vom""", ci), Regex("""(?<![\p{L}])Datum(?![\p{L}])""", ci))

    private fun noticeDate(rows: List<String>, periodStart: LocalDate?): Pair<LocalDate, Boolean>? {
        noticeKeys.firstNotNullOfOrNull { OcrParse.dateAfter(rows, it) }?.let { return it to true }
        val head = OcrParse.firstDate(rows.take(10)) ?: return null
        return if (head == periodStart) null else head to false
    }

    // ---- Kassenzeichen ----

    private val referenceKey = Regex("""Kassenzeichen""", ci)
    private val firstToken = Regex("""[A-Za-z]{1,2}\d[\d.]*""")
    private val digitToken = Regex("""\d[\d.]*""")
    private val dateToken = Regex("""\d{1,2}\.\d{1,2}\.\d{2,4}""")
    private val currencyToken = Regex("""(?:€|EUR|Euro|,-+|\.-+)""", ci)

    private fun reference(rows: List<String>): String? {
        rows.forEachIndexed { i, row ->
            val m = referenceKey.find(row) ?: return@forEachIndexed
            val rest = row.substring(m.range.last + 1).trimStart { it == ':' || it.isWhitespace() }
            val value = referenceFrom(rest) ?: if (rest.isEmpty()) rows.getOrNull(i + 1)?.let { referenceFrom(it) } else null
            if (value != null) return value
        }
        return null
    }

    /** Optionaler Buchstabe(n) und Zifferngruppen, Leerzeichen und Punkte wie gedruckt. Mindestens vier Ziffern; weder Datum noch Geldbetrag. */
    private fun referenceFrom(text: String): String? {
        val tokens = text.split(' ')
        val taken = mutableListOf<String>()
        var i = 0
        val first = tokens.firstOrNull() ?: return null
        when {
            firstToken.matches(first) -> { taken += first; i = 1 }
            first.length in 1..2 && first.all { it.isLetter() } && tokens.getOrNull(1)?.let { digitToken.matches(it) } == true -> {
                taken += first
                i = 1
            }
        }
        while (i < tokens.size) {
            val t = tokens[i]
            if (!digitToken.matches(t) || dateToken.matches(t)) break
            taken += t
            i++
        }
        // Steht eine Währung dahinter, ist es ein Geldbetrag.
        if (tokens.getOrNull(i)?.let { currencyToken.matches(it) } == true) return null
        val value = taken.joinToString(" ").trim().trimEnd('.')
        if (OcrParse.dates(value).isNotEmpty()) return null
        return value.takeIf { v -> v.count { it.isDigit() } >= 4 }
    }

    // ---- Kennzeichen ----

    private val plateKey = Regex("""(?:amtliches\s+)?Kennzeichen""", ci)
    private val platePattern = Regex(
        """(?<![\p{L}\p{N}])([A-ZÄÖÜ]{1,3})[\s-]+([A-Z]{1,2})\s?(\d{1,4})\s?([EH])?(?![\p{L}\p{N}])""",
    )

    private fun normalize(m: MatchResult): String =
        "${m.groupValues[1]}-${m.groupValues[2]} ${m.groupValues[3]}${m.groupValues[4]}"

    /** Kennzeichen, normalisiert „H-AB 1234“; ohne Schlüsselwort aus dem Gesamttext, dann unsicher. */
    private fun licensePlate(rows: List<String>): Pair<String, Boolean>? {
        rows.forEachIndexed { i, row ->
            val m = plateKey.find(row) ?: return@forEachIndexed
            platePattern.find(row.substring(m.range.last + 1))?.let { return normalize(it) to true }
            if (platePattern.find(row.substring(m.range.last + 1)) == null) {
                rows.getOrNull(i + 1)?.let { next -> platePattern.find(next)?.let { return normalize(it) to true } }
            }
        }
        for (row in rows) platePattern.find(row)?.let { return normalize(it) to false }
        return null
    }
}
