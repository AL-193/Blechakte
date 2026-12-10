package de.blechakte.domain.ocr

import de.blechakte.domain.Coverage
import de.blechakte.domain.Formats
import de.blechakte.domain.PaymentInterval
import java.time.LocalDate

/** Aus einer Versicherungspolice oder Beitragsrechnung gelesene Werte. Nicht Erkanntes bleibt null. */
data class InsuranceDocument(
    val insurer: String? = null,
    val contractNumber: String? = null,
    val coverage: Coverage? = null,
    val sfLiability: String? = null,
    val sfComprehensive: String? = null,
    val deductiblePartialCents: Long? = null,
    val deductibleFullCents: Long? = null,
    val periodStart: LocalDate? = null,
    val periodEnd: LocalDate? = null,
    val interval: PaymentInterval? = null,
    val premiumCents: Long? = null,
    /** Namen der Felder, bei denen die Erkennung unsicher ist (Property-Namen wie "premiumCents"). */
    val unsure: Set<String> = emptySet(),
) {
    val isEmpty: Boolean
        get() = insurer == null && contractNumber == null && coverage == null && sfLiability == null &&
            sfComprehensive == null && deductiblePartialCents == null && deductibleFullCents == null &&
            periodStart == null && periodEnd == null && interval == null && premiumCents == null

    /** Nur erkannte Werte, mit deutscher Beschriftung für die Vorschlagskarte. */
    fun fields(): List<OcrField> = buildList {
        fun put(label: String, key: String, value: String?) {
            if (value != null) add(OcrField(label, value, key !in unsure, key))
        }
        put("Versicherer", "insurer", insurer)
        put("Vertragsnummer", "contractNumber", contractNumber)
        put("Deckung", "coverage", coverage?.label)
        put("SF Haftpflicht", "sfLiability", sfLiability)
        put("SF Vollkasko", "sfComprehensive", sfComprehensive)
        put("SB Teilkasko", "deductiblePartialCents", deductiblePartialCents?.let { Formats.euro(it) })
        put("SB Vollkasko", "deductibleFullCents", deductibleFullCents?.let { Formats.euro(it) })
        if (periodStart != null && periodEnd != null) {
            val sure = "periodStart" !in unsure && "periodEnd" !in unsure
            add(OcrField("Zeitraum", Formats.period(periodStart, periodEnd), sure, "period"))
        }
        put("Zahlweise", "interval", interval?.label)
        put("Beitrag", "premiumCents", premiumCents?.let { Formats.euro(it) })
    }

    /** Nur die angehakten Werte ([OcrField.key]); alle anderen gelten als nicht erkannt. */
    fun only(keys: Set<String>): InsuranceDocument = InsuranceDocument(
        insurer = insurer.takeIf { "insurer" in keys },
        contractNumber = contractNumber.takeIf { "contractNumber" in keys },
        coverage = coverage.takeIf { "coverage" in keys },
        sfLiability = sfLiability.takeIf { "sfLiability" in keys },
        sfComprehensive = sfComprehensive.takeIf { "sfComprehensive" in keys },
        deductiblePartialCents = deductiblePartialCents.takeIf { "deductiblePartialCents" in keys },
        deductibleFullCents = deductibleFullCents.takeIf { "deductibleFullCents" in keys },
        periodStart = periodStart.takeIf { "period" in keys },
        periodEnd = periodEnd.takeIf { "period" in keys },
        interval = interval.takeIf { "interval" in keys },
        premiumCents = premiumCents.takeIf { "premiumCents" in keys },
        unsure = unsure,
    )
}

object InsuranceParser {
    private val ci = RegexOption.IGNORE_CASE

    fun parse(rows: List<String>): InsuranceDocument {
        val clean = rows.map { it.trim() }.filter { it.isNotEmpty() }
        val unsure = mutableSetOf<String>()

        val sf = sfClasses(clean)
        if (sf.liabilityUnsure) unsure += "sfLiability"
        val coverage = coverage(clean)
        val ded = deductibles(clean, coverage)
        unsure += ded.unsure
        val period = period(clean)
        if (period != null && !period.endSure) unsure += "periodEnd"
        if (period != null && !period.startSure) unsure += "periodStart"
        val interval = interval(clean)
        if (interval != null && !interval.second) unsure += "interval"

        return InsuranceDocument(
            insurer = insurer(clean),
            contractNumber = contractNumber(clean),
            coverage = coverage,
            sfLiability = sf.liability,
            sfComprehensive = sf.comprehensive,
            deductiblePartialCents = ded.partial,
            deductibleFullCents = ded.full,
            periodStart = period?.start,
            periodEnd = period?.end,
            interval = interval?.first,
            premiumCents = premium(clean),
            unsure = unsure,
        )
    }

    // ---- Versicherer ----

    private val insurerNames = listOf(
        "HUK-COBURG", "HUK24", "Allianz", "AXA", "ERGO", "DEVK", "LVM", "R+V", "VHV", "Generali", "Württembergische",
        "Gothaer", "Provinzial", "ADAC", "CosmosDirekt", "Verti", "DA Direkt", "Zurich", "HDI", "Signal Iduna", "Debeka",
        "WGV", "Barmenia", "Continentale", "Nürnberger", "Itzehoer", "Concordia", "Alte Leipziger", "BavariaDirekt",
        "EUROPA", "Friday", "VGH", "Öffentliche", "Basler", "KRAVAG", "Mecklenburgische", "Helvetia",
        "SV SparkassenVersicherung", "Sparkassen DirektVersicherung",
    )

    /** Je Name ein Muster mit Wortgrenzen; Leerzeichen und Bindestrich im Namen sind beim Lesen austauschbar. */
    private val insurerPatterns: List<Pair<String, Regex>> = insurerNames.map { name ->
        val body = name.split(' ', '-').joinToString("""[\s-]*""") { Regex.escape(it) }
        name to Regex("""(?<![\p{L}\p{N}])$body(?![\p{L}\p{N}])""", ci)
    }

    private fun insurer(rows: List<String>): String? {
        for (row in rows) {
            // Frühester Treffer in der Zeile, bei gleichem Start der längere Name (HUK24 vor HUK).
            var best: Triple<Int, Int, String>? = null
            for ((name, re) in insurerPatterns) {
                val m = re.find(row) ?: continue
                val len = m.range.last - m.range.first + 1
                val b = best
                if (b == null || m.range.first < b.first || (m.range.first == b.first && len > b.second)) {
                    best = Triple(m.range.first, len, name)
                }
            }
            if (best != null) return best.third
        }
        return null
    }

    // ---- Vertragsnummer ----

    private val contractKey = Regex(
        """(?<![\p{L}])(?:Versicherungsschein[\s-]*(?:nummer|nr\.?)|Versicherungsnummer|Vertragsnummer|Vertrags-?\s?Nr\.?|VS-?\s?Nr\.?|VSNR)""",
        ci,
    )
    private val contractToken = Regex("""[A-Za-z0-9][A-Za-z0-9/.\-]*""")
    private val dateToken = Regex("""\d{1,2}\.\d{1,2}\.\d{2,4}""")

    private fun contractNumber(rows: List<String>): String? {
        rows.forEachIndexed { i, row ->
            val m = contractKey.find(row) ?: return@forEachIndexed
            val rest = row.substring(m.range.last + 1)
            val value = contractFrom(rest) ?: if (rest.isBlank() || rest.trim(':', ' ').isEmpty()) {
                rows.getOrNull(i + 1)?.let { contractFrom(it) }
            } else {
                null
            }
            if (value != null) return value
        }
        return null
    }

    /** Liest die Nummer am Anfang des Textes: optionales Buchstabenpräfix, dann Zifferngruppen mit einzelnen Leerzeichen. */
    private fun contractFrom(text: String): String? {
        val tokens = text.trimStart { it == ':' || it.isWhitespace() }.split(' ')
        val taken = mutableListOf<String>()
        for (t in tokens) {
            if (!contractToken.matches(t) || dateToken.matches(t)) break
            taken += t
        }
        val firstDigit = taken.indexOfFirst { tk -> tk.any { it.isDigit() } }
        if (firstDigit < 0) return null
        val prefix = taken.take(firstDigit)
        if (prefix.any { p -> p.length > 3 || !p.all { it.isLetter() } }) return null
        val tail = taken.drop(firstDigit).takeWhile { tk -> tk.any { it.isDigit() } }
        val value = (prefix + tail).joinToString(" ").trimEnd('.', '-', '/')
        return value.takeIf { v -> v.any { it.isDigit() } }
    }

    // ---- Deckung ----

    private val negation = Regex(
        """^[\p{L}\s:,.]{0,20}?(?:nicht\s+(?:versichert|vereinbart|eingeschlossen|mitversichert|enthalten)|entf(?:ä|ae)llt|nein)""",
        ci,
    )

    private fun coverage(rows: List<String>): Coverage? {
        fun present(word: Regex) = rows.any { row ->
            word.findAll(row).any { m -> !negation.containsMatchIn(row.substring(m.range.last + 1)) }
        }
        return when {
            present(Regex("vollkasko", ci)) -> Coverage.COMPREHENSIVE
            present(Regex("teilkasko", ci)) -> Coverage.PARTIAL
            present(Regex("haftpflicht", ci)) -> Coverage.LIABILITY
            else -> null
        }
    }

    // ---- Schadenfreiheitsklassen ----

    private val sfPattern = Regex(
        """(?<![\p{L}\p{N}])SF[-\s]*(?:Klasse|Kl\.?)?\s*[:=]?\s*(?:(Haftpflicht|KH|Vollkasko|VK)\s*[:=]?\s*)?""" +
            """(½|1/2|\d{1,2}|M|S)(?![\p{L}\p{N}])""",
        ci,
    )
    private val sfContext = Regex("""(?<![\p{L}])(?:(Haftpflicht)|(Vollkasko)|(KH)(?![\p{L}])|(VK)(?![\p{L}]))""", ci)

    private class Sf {
        var liability: String? = null
        var comprehensive: String? = null
        var liabilityUnsure = false
    }

    private fun isLiability(m: MatchResult) = m.groups[1] != null || m.groups[3] != null

    private fun sfClasses(rows: List<String>): Sf {
        val result = Sf()
        rows.forEachIndexed { i, row ->
            val matches = sfPattern.findAll(row).toList()
            var cursor = 0
            matches.forEachIndexed { k, m ->
                val value = "SF " + m.groupValues[2].uppercase().let { if (it == "1/2") "½" else it }
                var liability: Boolean? = null
                var unsure = false
                val inline = m.groupValues[1]
                if (inline.isNotEmpty()) {
                    liability = inline.lowercase().let { it == "haftpflicht" || it == "kh" }
                    cursor = m.range.last + 1
                } else {
                    val before = sfContext.findAll(row.substring(cursor, m.range.first)).lastOrNull()
                    if (before != null) {
                        liability = isLiability(before)
                        cursor = m.range.last + 1
                    } else {
                        val end = if (k < matches.lastIndex) matches[k + 1].range.first else row.length
                        val after = sfContext.find(row.substring(m.range.last + 1, end))
                        if (after != null) {
                            liability = isLiability(after)
                            cursor = m.range.last + 1 + after.range.last + 1
                        } else {
                            cursor = m.range.last + 1
                        }
                    }
                }
                if (liability == null) {
                    for (j in i - 1 downTo maxOf(0, i - 4)) {
                        val prev = sfContext.findAll(rows[j]).lastOrNull() ?: continue
                        liability = isLiability(prev)
                        break
                    }
                }
                if (liability == null) {
                    liability = true
                    unsure = true
                }
                if (liability) {
                    if (result.liability == null) {
                        result.liability = value
                        result.liabilityUnsure = unsure
                    }
                } else if (result.comprehensive == null) {
                    result.comprehensive = value
                }
            }
        }
        return result
    }

    // ---- Selbstbeteiligung ----

    private val sbKey = Regex("""(?<![\p{L}])(?:Selbstbeteiligung|Selbstbehalt|SB(?![\p{L}]))""", ci)
    private val kindRegex = Regex("""(?<![\p{L}])(?:(Teilkasko)|(Vollkasko)|(TK)(?![\p{L}])|(VK)(?![\p{L}]))""", ci)
    private val currencyAfter = Regex("""^\s*(?:€|EUR\b|Euro\b|,-|\.-)""", ci)

    private fun isFull(m: MatchResult) = m.groups[2] != null || m.groups[4] != null

    /** Beträge einer Zeile, die als Selbstbeteiligung in Frage kommen: mit Währungszeichen, sonst ganze Zahlen oder xx,xx. */
    private fun sbCandidates(row: String): List<OcrNumber> {
        val dateRanges = OcrParse.dates(row).map { it.first }
        val sfRanges = sfPattern.findAll(row).map { it.range }.toList()
        val nums = OcrParse.numbers(row, dotIsThousands = true).filter { n ->
            n.value in 1.0..5000.0 && !OcrParse.followedByPercent(row, n) &&
                dateRanges.none { n.start in it } && sfRanges.none { n.start in it }
        }
        val marked = nums.filter { currencyAfter.containsMatchIn(row.substring(it.end)) }
        if (marked.isNotEmpty()) return marked
        return nums.filter { n ->
            (n.decimals == 0 || n.decimals == 2) && !(n.decimals == 0 && n.value in 1990.0..2100.0)
        }
    }

    private class Deductibles {
        var partial: Long? = null
        var full: Long? = null
        val unsure = mutableSetOf<String>()
    }

    /** Erster sicherer Wert gewinnt; ein unsicherer Wert wird nur durch einen sicheren ersetzt. */
    private fun Deductibles.put(isFull: Boolean, cents: Long, sure: Boolean) {
        val key = if (isFull) "deductibleFullCents" else "deductiblePartialCents"
        if ((if (isFull) full else partial) != null && (key !in unsure || !sure)) return
        if (isFull) full = cents else partial = cents
        if (sure) unsure -= key else unsure += key
    }

    private fun deductibles(rows: List<String>, coverage: Coverage?): Deductibles {
        val result = Deductibles()
        rows.forEachIndexed { i, row ->
            val headerAbove = (maxOf(0, i - 2) until i).any { j -> sbKey.containsMatchIn(rows[j]) && sbCandidates(rows[j]).isEmpty() }
            if (!sbKey.containsMatchIn(row) && !(headerAbove && kindRegex.containsMatchIn(row))) return@forEachIndexed
            val candidates = sbCandidates(row)
            if (candidates.isEmpty()) return@forEachIndexed
            // Stehen die Kürzel vor den Beträgen („SB VK 500 / TK 150“) oder dahinter („SB 150 EUR TK, 500 EUR VK“)?
            val kindsFirst = kindRegex.find(row)?.let { it.range.first < candidates.first().start } ?: false
            candidates.forEachIndexed { k, n ->
                var kind: Boolean? = null
                if (kindsFirst) {
                    val from = if (k > 0) candidates[k - 1].end else 0
                    kind = kindRegex.findAll(row.substring(from, n.start)).lastOrNull()?.let { isFull(it) }
                } else {
                    val to = if (k < candidates.lastIndex) candidates[k + 1].start else row.length
                    kind = kindRegex.find(row.substring(n.end, to))?.let { isFull(it) }
                }
                var sure = true
                if (kind == null) {
                    // Art nur aus einer Vorzeile: brauchbar, aber unsicher.
                    for (j in i - 1 downTo maxOf(0, i - 3)) {
                        val prev = kindRegex.findAll(rows[j]).lastOrNull() ?: continue
                        kind = isFull(prev)
                        sure = false
                        break
                    }
                }
                if (kind != null) {
                    result.put(kind, n.cents, sure)
                } else when (coverage) {
                    // Ohne Hinweis in der Zeile: die erkannte Deckung bestimmt die Art, aber unsicher.
                    Coverage.PARTIAL -> result.put(false, n.cents, sure = false)
                    Coverage.COMPREHENSIVE -> result.put(true, n.cents, sure = false)
                    else -> Unit
                }
            }
        }
        return result
    }

    // ---- Zeitraum ----

    private class Period(val start: LocalDate, val end: LocalDate, val endSure: Boolean, val startSure: Boolean = true)

    private val rangeGap = Regex(
        """(?:\s*\d{1,2}:\d{2}(?:\s*Uhr)?)?\s*(?:bis(?:\s+(?:zum|einschließlich))?|zum|[-–—])\s*(?:\d{1,2}:\d{2}(?:\s*Uhr)?\s*)?""",
        ci,
    )
    private val rangeKeyword = Regex("""zeitraum|laufzeit|vom|von|versicherungsperiode|beitragsperiode|versicherungsjahr""", ci)
    private val beginKey = Regex("""(?<![\p{L}])(?:Versicherungs|Vertrags)?beginn""", ci)
    private val endKey = Regex("""(?<![\p{L}])(?:(?:Versicherungs|Vertrags)?(?:ablauf|ende(?![\p{L}])))""", ci)

    /** Ende genau n Monate nach dem Beginn am selben Kalendertag (Ablauf mittags): einen Tag abziehen. */
    private fun adjustEnd(start: LocalDate, end: LocalDate): LocalDate =
        if (end.isAfter(start) && end.dayOfMonth == start.dayOfMonth) end.minusDays(1) else end

    private val bisKey = Regex("""(?<![\p{L}])bis(?:\s+(?:zum|einschließlich))?""", ci)
    private val endBlock = Regex("""k(?:ü|ue|u)nd|f(?:ä|ae|a)llig|frist|zahlbar""", ci)

    /** Nur ein Ende erkennbar: Beginn = Ende − 1 Jahr + 1 Tag, beides unsicher. Ablauf auf einen Monatsersten endet am Vortag. */
    private fun endOnly(rows: List<String>): Period? {
        val usable = rows.filter { !endBlock.containsMatchIn(it) }
        val end = OcrParse.dateAfter(usable, endKey) ?: usable.firstNotNullOfOrNull { row ->
            val m = bisKey.find(row) ?: return@firstNotNullOfOrNull null
            OcrParse.dates(row).firstOrNull { it.first.first >= m.range.last }?.second
        } ?: return null
        val last = if (end.dayOfMonth == 1) end.minusDays(1) else end
        return Period(last.minusYears(1).plusDays(1), last, endSure = false, startSure = false)
    }

    private fun period(rows: List<String>): Period? {
        val ranges = mutableListOf<Pair<String, Pair<LocalDate, LocalDate>>>()
        for (row in rows) {
            val ds = OcrParse.dates(row)
            for (k in 0 until ds.size - 1) {
                val gap = row.substring(ds[k].first.last + 1, ds[k + 1].first.first)
                if (rangeGap.matches(gap) && ds[k + 1].second.isAfter(ds[k].second)) {
                    ranges += row to (ds[k].second to ds[k + 1].second)
                    break
                }
            }
        }
        val range = ranges.firstOrNull { rangeKeyword.containsMatchIn(it.first) } ?: ranges.firstOrNull()
        if (range != null) return Period(range.second.first, adjustEnd(range.second.first, range.second.second), true)

        val start = OcrParse.dateAfter(rows, beginKey) ?: return endOnly(rows)
        val end = OcrParse.dateAfter(rows, endKey)
        if (end != null && end.isAfter(start)) return Period(start, adjustEnd(start, end), true)
        return Period(start, start.plusYears(1).minusDays(1), false)
    }

    // ---- Zahlweise ----

    private val payKey = Regex("""zahlweise|zahlungsweise|zahlungsart|zahlungsrhythmus|beitragszahlung|zahlungsperiode""", ci)
    private val cancelWord = Regex("""k(?:ü|ue|u)nd""", ci)
    private val half = Regex("""halbj(?:ä|ae|a)hr|(?:½|1/2)[\s-]*j(?:ä|ae|a)hr""", ci)
    private val quarter = Regex("""viertelj(?:ä|ae|a)hr|1/4[\s-]*j(?:ä|ae|a)hr|quartalsweise""", ci)
    private val monthly = Regex("""monatlich|monatsbeitrag""", ci)
    private val yearly = Regex("""(?<![\p{L}])j(?:ä|ae|a)hrlich""", ci)

    private fun intervalOf(text: String): PaymentInterval? = when {
        half.containsMatchIn(text) -> PaymentInterval.HALF_YEARLY
        quarter.containsMatchIn(text) -> PaymentInterval.QUARTERLY
        monthly.containsMatchIn(text) -> PaymentInterval.MONTHLY
        yearly.containsMatchIn(text) -> PaymentInterval.YEARLY
        else -> null
    }

    /** Zahlweise und ob sie sicher ist; Kündigungszeilen zählen nie, der Fallback ohne Schlüsselwort ist unsicher. */
    private fun interval(rows: List<String>): Pair<PaymentInterval, Boolean>? {
        rows.forEachIndexed { i, row ->
            if (!payKey.containsMatchIn(row) || cancelWord.containsMatchIn(row)) return@forEachIndexed
            val next = rows.getOrNull(i + 1)?.takeIf { !payKey.containsMatchIn(it) && !cancelWord.containsMatchIn(it) }
            (intervalOf(row) ?: next?.let { intervalOf(it) })?.let { return it to true }
        }
        return rows.filter { !cancelWord.containsMatchIn(it) }.firstNotNullOfOrNull { intervalOf(it) }?.let { it to false }
    }

    // ---- Beitrag ----

    private val premiumKeys = listOf(
        Regex("""Jahresbeitrag""", ci),
        Regex("""Gesamtbeitrag""", ci),
        Regex("""Gesamtbetrag""", ci),
        Regex("""Beitrag\s+für\s+den\s+Zeitraum""", ci),
        Regex("""zu\s+zahlende[rn]?\s+Beitrag""", ci),
        Regex("""zu\s+zahlen""", ci),
        Regex("""(?<![\p{L}])Beitrag(?![\p{L}])""", ci),
    )

    private val moneyAfter = Regex("""^\s*(?:€|EUR\b|Euro\b|,--?|\.--?)""", ci)
    private val moneyBefore = Regex("""(?<![\p{L}])(?:€|EUR|Euro)\s*$""", ci)

    /** Beträge ab Position [from]: zwei Nachkommastellen haben Vorrang, ganze Zahlen zählen nur mit Währung davor/dahinter. */
    private fun premiumIn(row: String, from: Int): List<OcrNumber> {
        val nums = OcrParse.numbers(row, dotIsThousands = true).filter {
            it.start >= from && it.value > 0 && !OcrParse.followedByPercent(row, it)
        }
        val exact = nums.filter { it.decimals == 2 }
        if (exact.isNotEmpty()) return exact
        return nums.filter {
            it.decimals == 0 && (moneyAfter.containsMatchIn(row.substring(it.end)) || moneyBefore.containsMatchIn(row.substring(0, it.start)))
        }
    }

    private fun premiumAfter(rows: List<String>, keyword: Regex): OcrNumber? {
        rows.forEachIndexed { i, row ->
            val m = keyword.find(row) ?: return@forEachIndexed
            premiumIn(row, m.range.last).firstOrNull()?.let { return it }
            if (premiumIn(row, 0).isEmpty()) {
                rows.getOrNull(i + 1)?.let { next ->
                    val a = premiumIn(next, 0)
                    if (a.size == 1 && next.count { it.isLetter() } <= 4) return a.first()
                }
            }
        }
        return null
    }

    private fun premium(rows: List<String>): Long? =
        premiumKeys.firstNotNullOfOrNull { premiumAfter(rows, it)?.cents }
}
