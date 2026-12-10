package de.blechakte.domain.ocr

import de.blechakte.domain.CostCategory
import de.blechakte.domain.Execution
import de.blechakte.domain.Formats
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToLong

data class InvoiceItem(
    val description: String,
    val partNumber: String = "",
    val quantity: Double = 1.0,
    val totalCents: Long,
)

/** Aus einer Werkstatt- oder Teilerechnung gelesene Werte. Nicht erkannte Felder sind null. */
data class Invoice(
    val vendor: String? = null,
    val invoiceNumber: String? = null,
    val date: LocalDate? = null,
    val odometerKm: Int? = null,
    val netCents: Long? = null,
    val vatCents: Long? = null,
    val grossCents: Long? = null,
    /** Positionen als Bruttobeträge, passend zum Gesamtbetrag. */
    val items: List<InvoiceItem> = emptyList(),
    /** Die Rechnung weist Positionen netto aus; sie wurden auf brutto umgerechnet. */
    val itemsConvertedToGross: Boolean = false,
    val category: CostCategory? = null,
    val execution: Execution? = null,
    val unsure: Set<String> = emptySet(),
) {
    val isEmpty: Boolean get() = copy(unsure = emptySet()) == Invoice()

    fun fields(): List<OcrField> = listOfNotNull(
        vendor?.let { OcrField("Anbieter", it, "vendor" !in unsure, "vendor") },
        invoiceNumber?.let { OcrField("Rechnungsnr.", it, key = "invoiceNumber") },
        date?.let { OcrField("Datum", Formats.date(it), "date" !in unsure, "date") },
        grossCents?.let { OcrField("Gesamt (brutto)", Formats.euro(it), "grossCents" !in unsure, "grossCents") },
        vatCents?.let { OcrField("davon MwSt.", Formats.euro(it), "vatCents" !in unsure, "vatCents") },
        odometerKm?.let { OcrField("km-Stand", Formats.km(it), key = "odometerKm") },
        category?.let { OcrField("Kategorie", it.label, sure = false, key = "category") },
        execution?.let { OcrField("Ausführung", it.label, sure = false, key = "execution") },
        items.takeIf { it.isNotEmpty() }?.let {
            OcrField(
                "Positionen",
                "${it.size} (${Formats.euro(it.sumOf { i -> i.totalCents })})" + if (itemsConvertedToGross) ", in brutto umgerechnet" else "",
                "items" !in unsure,
                "items",
            )
        },
    )

    /** Nur die angehakten Werte ([OcrField.key]); alle anderen gelten als nicht erkannt. */
    fun only(keys: Set<String>): Invoice = Invoice(
        vendor = vendor.takeIf { "vendor" in keys },
        invoiceNumber = invoiceNumber.takeIf { "invoiceNumber" in keys },
        date = date.takeIf { "date" in keys },
        odometerKm = odometerKm.takeIf { "odometerKm" in keys },
        netCents = netCents.takeIf { "grossCents" in keys },
        vatCents = vatCents.takeIf { "vatCents" in keys },
        grossCents = grossCents.takeIf { "grossCents" in keys },
        items = if ("items" in keys) items else emptyList(),
        itemsConvertedToGross = itemsConvertedToGross && "items" in keys,
        category = category.takeIf { "category" in keys },
        execution = execution.takeIf { "execution" in keys },
        unsure = unsure,
    )
}

/**
 * Liest Rechnungen regelbasiert: Kopf über Schlüsselwörter, Summen mit der Probe Netto + MwSt. = Brutto,
 * Positionen als Zeilen mit Text und Betrag am Ende, geprüft gegen die Summen.
 */
object InvoiceParser {
    private val companyMark = Regex("""(?i)\b(gmbh|mbh|ag|kg|ohg|ug|e\.\s?k\.|e\.\s?kfr\.|gbr|autohaus|werkstatt|kfz|reifen|auto\w*|karosserie|lackier\w*|teile\w*|motor\w*)\b|&\s?co""")
    private val invoiceNo = Regex("""(?i)(?:rechnungs?[- ]?(?:nr|nummer|no)\b\.?|beleg[- ]?(?:nr|nummer)\b\.?|rechnung\b)[ \t]*[:#]?[ \t]*([A-Z0-9][A-Z0-9/\-.]{2,24})""")
    private val odometer = Regex("""(?i)\b(?:km[- ]?stand|kilometerstand|laufleistung|tachostand)\D{0,6}(\d{1,3}(?:\.\d{3})+|\d{3,7})""")

    /** Eine Zeile, die nur aus der Rechtsform besteht („GmbH & Co. KG“); der Name steht dann in der Zeile davor. */
    private val legalFormOnly = Regex("""(?i)^(?:[\s&.,]*\b(?:gmbh|mbh|ag|kg|ohg|ug|co|e\.\s?k|gbr)\b\.?)+[\s&.,]*$""")
    private val netWord = Regex("""(?i)\bnetto\w*|\bzwischensumme\b|\bsumme\s+(ohne|exkl)""")
    /** „Zahlbar netto Kasse“ ist eine Zahlungsbedingung (ohne Abzug), kein Nettobetrag. */
    private val paymentTerms = Regex("""(?i)netto\s+kasse|ahlbar|ohne\s+abzug""")
    private val vatWord = Regex("""(?i)\bmwst\b\.?|\bmehrwertsteuer\b|\bust\b\.?|\bumsatzsteuer\b""")
    private val vatRate = Regex("""(?i)\b(?:mwst|ust|mehrwertsteuer|umsatzsteuer)\S*\s*(?:satz)?\D{0,4}?(\d{1,2})(?:[,.]0{1,2})?\s?%""")
    private val grossWord = Regex("""(?i)\b(gesamtbetrag|rechnungsbetrag|\w*endbetrag|zahlbetrag|zahlungsbetrag|rechnungssumme|gesamtsumme|endsumme|bruttobetrag|brutto|zu zahlen(der betrag)?|gesamt|summe|total)\b|^\s*betrag\b""")
    private val summaryWord = Regex("""(?i)\b(netto\w*|zwischensumme|mwst|mehrwertsteuer|ust|umsatzsteuer|gesamt\w*|rechnungsbetrag|\w*endbetrag|zahlbetrag|zahlungsbetrag|brutto\w*|summe|total|zu zahlen|rabatt|skonto|anzahlung|übertrag)\b""")
    /** Datumsangaben, die nie das Rechnungsdatum sind. */
    private val notInvoiceDate = Regex("""(?i)fällig|faellig|zahlbar\s+bis|gültig|gueltig|erstzulassung""")
    private val headerWord = Regex("""(?i)\b(bezeichnung|beschreibung|artikel|leistung|pos\.?|menge|einzelpreis|e-preis|gesamtpreis)\b""")
    private val notAnItem = Regex("""(?i)\b(datum|rechnung|kunde|kunden-?nr|tel\.?|telefon|fax|iban|bic|steuer-?nr|ust-?id|kennzeichen|fahrgestell|fin|erstzulassung|km[- ]?stand|seite|bankverbindung|zahlbar|fällig)\b""")
    private val unitWord = Regex("""(?i)^(stk\.?|st\.?|stück|l|ltr\.?|liter|aw|ze|std\.?|h|x|eur|€|pauschal|satz|paar|m|kg)$""")
    private val partNo = Regex("""^(?=.*\d)[A-Z0-9][A-Z0-9.\-/]{4,19}$""")

    private val workshopWords = Regex("""(?i)\b(arbeitslohn|arbeitswert\w*|aw|lohn|montage|einbau|werkstatt|autohaus|kfz[- ]?(meister\w*|werkstatt|service|technik)|inspektion|hauptuntersuchung|karosserie|lackier\w*|reifenservice|achsvermessung)\b""")
    private val shopWords = Regex("""(?i)\b(kfzteile24|autodoc|atp[- ]?autoteile|ebay|amazon|teilehaber|motointegrator|daparto|pkwteile|oscaro|autoteile\w*|teilehandel|versandkosten|bestellnummer|bestell-?nr|lieferschein)\b""")

    private val categoryWords = listOf(
        CostCategory.TIRES to Regex("""(?i)\b(reifen\w*|räder\w*|radwechsel|einlagerung|auswuchten|winterr\w*|sommerr\w*|ganzjahresr\w*)\b"""),
        CostCategory.SERVICE to Regex("""(?i)\b(inspektion|service|ölwechsel|oelwechsel|wartung|hauptuntersuchung|hu/au|abgasuntersuchung|ölfilter|motoröl)\b"""),
        CostCategory.CARE to Regex("""(?i)\b(wäsche|waschstra\w*|autowäsche|waschprogramm|aufbereitung|innenreinigung|politur)\b"""),
        CostCategory.PARKING to Regex("""(?i)\b(parkhaus|parkgebühr\w*|parkschein|parkticket|parkdauer)\b"""),
        CostCategory.TOLL to Regex("""(?i)\b(maut|vignette|toll)\b"""),
        CostCategory.REPAIR to Regex("""(?i)\b(reparatur|instandsetzung|erneuert|ersetzt|austausch\w*|defekt|bremse\w*|bremsbeläge|bremsscheibe\w*|kupplung|auspuff|stoßdämpfer|zahnriemen)\b"""),
    )

    fun parse(rows: List<String>, today: LocalDate = LocalDate.now()): Invoice {
        val text = rows.joinToString("\n")
        val unsure = mutableSetOf<String>()

        // --- Anbieter ---
        val top = rows.take(8).map { it.trim() }.filter { r -> r.count { it.isLetter() } >= 3 }
        var vendor = top.firstOrNull { companyMark.containsMatchIn(it) && !notAnItem.containsMatchIn(it) }
        if (vendor == null) {
            vendor = top.firstOrNull { r -> r.none { it.isDigit() } }
            if (vendor != null) unsure += "vendor"
        }
        // Firmenname und Rechtsform stehen oft untereinander („Max Muster“ / „GmbH & Co. KG“).
        if (vendor != null && legalFormOnly.matches(vendor)) {
            val before = top.getOrNull(top.indexOf(vendor) - 1)
            if (before != null && before.none { it.isDigit() } && !notAnItem.containsMatchIn(before)) vendor = "$before $vendor"
        }
        // Steht die Anschrift in derselben Zeile, bleibt nur der Name davor.
        vendor = vendor?.split(Regex("""\s[·|,]\s|,\s"""))?.first()?.trim()?.take(60)

        // --- Datum ---
        var date = OcrParse.dateAfter(rows, Regex("""(?i)\brechnungsdatum\b|\bbelegdatum\b"""))
            ?: OcrParse.dateAfter(rows, Regex("""(?i)\bdatum\b"""))
        if (date == null) {
            // Ohne Beschriftung: das jüngste Datum. Das erste ist auf Werkstattrechnungen oft die Erstzulassung.
            date = rows.filterNot { notInvoiceDate.containsMatchIn(it) }
                .flatMap { r -> OcrParse.dates(r).map { it.second } }
                .filter { !it.isAfter(today.plusDays(1)) }
                .maxOrNull()
            if (date != null) unsure += "date"
        }

        // --- Summen ---
        var net = OcrParse.amountAfter(rows, netWord, skip = paymentTerms)?.cents
        var vat = OcrParse.amountAfter(rows, vatWord, skip = Regex("""(?i)\b(inkl|incl|enthalten)"""))?.cents
            ?: OcrParse.amountAfter(rows, vatWord)?.cents
        val grossCandidates = rows.flatMapIndexed { i, row ->
            if (netWord.containsMatchIn(row) && !Regex("""(?i)brutto""").containsMatchIn(row)) return@flatMapIndexed emptyList()
            val m = grossWord.findAll(row).lastOrNull() ?: return@flatMapIndexed emptyList()
            val inRow = OcrParse.amounts(row).filter { it.start >= m.range.first }
            when {
                inRow.isNotEmpty() -> listOf(inRow.last().cents)
                OcrParse.amounts(row).isEmpty() -> rows.getOrNull(i + 1)?.let { n -> OcrParse.amounts(n).singleOrNull()?.cents }.let(::listOfNotNull)
                else -> emptyList()
            }
        }
        var gross: Long? = when {
            net != null && vat != null && (net + vat) in grossCandidates -> net + vat
            else -> grossCandidates.maxOrNull()
        }
        when {
            gross != null && net != null && vat != null && abs(net + vat - gross) <= 1 -> Unit
            gross != null && net != null && vat == null && gross > net -> vat = gross - net
            gross != null && vat != null && net == null && gross > vat -> net = gross - vat
            gross == null && net != null && vat != null -> gross = net + vat
            gross != null && net != null && vat != null -> {
                // Die Probe geht nicht auf: Netto und MwSt. sind vermutlich falsch zugeordnet.
                unsure += "vatCents"
                unsure += "grossCents"
            }
            gross == null -> {
                gross = rows.flatMap { OcrParse.amounts(it) }.maxOfOrNull { it.cents }
                if (gross != null) unsure += "grossCents"
            }
        }
        if (gross != null && vat != null && vat >= gross) vat = null
        // Steht die MwSt. nur unter ihrer Spaltenüberschrift (Summenkästchen), hilft der Satz: Der daraus
        // berechnete Betrag wird nur genommen, wenn er auch auf dem Beleg steht.
        if (gross != null && vat == null) {
            val rate = vatRate.find(text)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 5..27 }
            if (rate != null) {
                val expected = (gross * rate / (100.0 + rate)).roundToLong()
                val printed = rows.flatMap { OcrParse.amounts(it) }.map { it.cents }
                if (printed.any { abs(it - expected) <= 1 }) {
                    vat = printed.first { abs(it - expected) <= 1 }
                    if (net == null) net = gross - vat
                }
            }
        }

        // --- Positionen ---
        var items = items(rows)
        var converted = false
        if (items.isNotEmpty()) {
            val sum = items.sumOf { it.totalCents }
            when {
                gross != null && abs(sum - gross) <= 2 -> Unit
                net != null && gross != null && abs(sum - net) <= 2 -> {
                    items = toGross(items, gross)
                    converted = true
                }
                else -> unsure += "items"
            }
        }

        val km = odometer.find(text)?.groupValues?.get(1)?.replace(".", "")?.toIntOrNull()
        val number = invoiceNo.findAll(text).map { it.groupValues[1].trimEnd('.', '-', '/') }
            .firstOrNull { n -> n.any { it.isDigit() } && OcrParse.dates(n).isEmpty() }

        val execution = when {
            shopWords.containsMatchIn(text) -> Execution.DIY
            workshopWords.containsMatchIn(text) -> Execution.WORKSHOP
            else -> null
        }
        val category = categoryWords.firstOrNull { it.second.containsMatchIn(text) }?.first
            ?: if (execution == Execution.DIY) CostCategory.PARTS else null

        return Invoice(
            vendor = vendor,
            invoiceNumber = number,
            date = date,
            odometerKm = km,
            netCents = net,
            vatCents = vat,
            grossCents = gross,
            items = items,
            itemsConvertedToGross = converted,
            category = category,
            execution = execution,
            unsure = unsure,
        )
    }

    /** Zeilen zwischen Tabellenkopf (falls vorhanden) und erster Summenzeile, die mit einem Betrag enden. */
    private fun items(rows: List<String>): List<InvoiceItem> {
        val headerIndex = rows.indexOfFirst { r -> headerWord.findAll(r).count() >= 2 }
        val body = rows.drop(headerIndex + 1)
        val end = body.indexOfFirst { r -> summaryWord.containsMatchIn(r) && OcrParse.amounts(r).isNotEmpty() }
            .let { if (it < 0) body.size else it }
        return body.take(end).mapNotNull { row -> item(row, strict = headerIndex < 0) }
    }

    private fun item(row: String, strict: Boolean): InvoiceItem? {
        if (summaryWord.containsMatchIn(row)) return null
        if (strict && notAnItem.containsMatchIn(row)) return null
        if (OcrParse.dates(row).isNotEmpty()) return null
        val amounts = OcrParse.amounts(row)
        val total = amounts.lastOrNull() ?: return null
        // Hinter dem letzten Betrag darf nur noch Währung oder ein Steuerkennzeichen stehen.
        if (row.substring(total.end).count { it.isLetter() } > 4) return null

        // Von rechts: Beträge, Mengen und Einheiten abtrennen; übrig bleibt die Beschreibung.
        val tokens = row.substring(0, total.start).trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }.toMutableList()
        val trailing = mutableListOf<Double>()
        while (tokens.isNotEmpty()) {
            val t = tokens.last()
            val n = OcrParse.numbers(t, dotIsThousands = true).singleOrNull()?.takeIf { it.start == 0 && it.end == t.trimEnd('%').length }
            when {
                unitWord.matches(t) -> tokens.removeAt(tokens.lastIndex)
                t.endsWith("%") -> tokens.removeAt(tokens.lastIndex)
                // Eine nackte Zahl ohne Nachkommastellen gehört nur dann zur Mengenspalte, wenn sie klein ist (sonst z. B. „5W30“, „205/55“).
                n != null && (n.decimals > 0 || n.value <= 999) && tokens.size > 1 -> {
                    trailing += n.value
                    tokens.removeAt(tokens.lastIndex)
                }
                else -> break
            }
        }
        // Führende Positionsnummer und Teilenummer.
        if (tokens.size > 1 && Regex("""^\d{1,3}[.)]?$""").matches(tokens.first())) tokens.removeAt(0)
        var part = ""
        if (tokens.size > 1 && partNo.matches(tokens.first()) && tokens.first().count { it.isDigit() } >= 3) part = tokens.removeAt(0)
        val description = tokens.joinToString(" ").trim().trim('-', ':', '*')
        if (description.count { it.isLetter() } < 3) return null

        // Menge: die Zahl, die mit einem Einzelpreis den Zeilenbetrag ergibt; sonst 1.
        // „trailing“ läuft von rechts nach links: Die Menge steht links vom Einzelpreis, hat also den höheren Index.
        val quantity = trailing.indices.reversed()
            .firstOrNull { i -> trailing[i] > 0 && (0 until i).any { j -> abs(trailing[i] * trailing[j] - total.value) <= 0.011 } }
            ?.let { trailing[it] }
            ?: trailing.singleOrNull()?.takeIf { it % 1.0 == 0.0 && it in 1.0..99.0 }
            ?: 1.0
        return InvoiceItem(description = description.take(120), partNumber = part, quantity = quantity, totalCents = total.cents)
    }

    /** Rechnet Nettopositionen so auf brutto um, dass ihre Summe genau den Bruttobetrag ergibt. */
    private fun toGross(items: List<InvoiceItem>, gross: Long): List<InvoiceItem> {
        val net = items.sumOf { it.totalCents }.coerceAtLeast(1)
        val scaled = items.map { it.copy(totalCents = (it.totalCents.toDouble() * gross / net).roundToLong()) }.toMutableList()
        val diff = gross - scaled.sumOf { it.totalCents }
        val largest = scaled.indices.maxBy { scaled[it].totalCents }
        scaled[largest] = scaled[largest].copy(totalCents = scaled[largest].totalCents + diff)
        return scaled
    }
}
