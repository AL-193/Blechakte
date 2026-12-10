package de.blechakte.domain

/**
 * CSV für deutsches Excel: Semikolon, Dezimalkomma, TT.MM.JJJJ, UTF-8 mit BOM, CRLF.
 * So öffnet Excel die Datei per Doppelklick mit korrekten Umlauten und Beträgen.
 */
object CsvExport {
    const val BOM = "﻿"

    data class VehicleInfo(val nickname: String, val licensePlate: String)

    val header = listOf(
        "Datum", "Fahrzeug", "Kennzeichen", "Art", "Kategorie", "Anbieter/Tankstelle", "km-Stand",
        "Menge", "Einheit", "Preis je Einheit €", "Betrag €", "Volltankung", "Zahlart", "Tankkarte",
        "Aus Kosten ausgeschlossen", "DIY/Werkstatt", "Positionen", "Notiz", "Belege",
        "Zeitraum bis", "Anhänger",
    )

    fun write(entries: List<LedgerEntry>, vehicles: Map<String, VehicleInfo>, withBom: Boolean = true): String {
        val sb = StringBuilder()
        if (withBom) sb.append(BOM)
        sb.appendRow(header)
        entries.sortedWith(compareBy<LedgerEntry> { it.date }.thenBy { it.odometerKm ?: 0 }).forEach { e ->
            val v = vehicles[e.vehicleId]
            sb.appendRow(
                listOf(
                    Formats.date(e.date),
                    v?.nickname.orEmpty(),
                    v?.licensePlate.orEmpty(),
                    e.kind.label,
                    e.categoryLabel,
                    e.title,
                    e.odometerKm?.toString().orEmpty(),
                    e.quantity?.let { Formats.decimal(it, 2) }.orEmpty(),
                    e.unit?.label.orEmpty(),
                    e.unitPriceMilli?.let { Formats.milliPlain(it) }.orEmpty(),
                    Formats.centsPlain(e.amountCents),
                    if (e.kind == EntryKind.FUEL) yesNo(e.fullTank) else "",
                    e.paymentMethod?.label.orEmpty(),
                    e.fuelCard,
                    if (e.kind == EntryKind.FUEL) yesNo(e.excludeFromCosts) else "",
                    e.execution?.label.orEmpty(),
                    e.lineItemsText,
                    e.note,
                    e.attachmentNames.joinToString(", "),
                    e.periodEnd?.let(Formats::date).orEmpty(),
                    if (e.kind == EntryKind.FUEL) e.trailer.label else "",
                ),
            )
        }
        return sb.toString()
    }

    private fun yesNo(b: Boolean) = if (b) "ja" else "nein"

    private fun StringBuilder.appendRow(fields: List<String>) {
        append(fields.joinToString(";") { escape(it) })
        append("\r\n")
    }

    fun escape(field: String): String {
        val needsQuotes = field.any { it == ';' || it == '"' || it == '\n' || it == '\r' } ||
            field.startsWith(" ") || field.endsWith(" ")
        // Schutz gegen Formel-Injektion: Excel würde z. B. „=HYPERLINK(…)“ aus einer Notiz ausführen.
        // Negative Zahlen („-12,50“) bleiben unverändert.
        val looksLikeFormula = field.isNotEmpty() &&
            (field[0] in "=+@\t" || (field[0] == '-' && field.length > 1 && !negativeNumber.matches(field)))
        val safe = if (looksLikeFormula) "'$field" else field
        return if (needsQuotes) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    private val negativeNumber = Regex("-[0-9][0-9.,]*")
}
