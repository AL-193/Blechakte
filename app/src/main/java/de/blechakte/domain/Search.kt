package de.blechakte.domain

import java.time.LocalDate

data class SearchFilter(
    val text: String = "",
    val vehicleIds: Set<String> = emptySet(),
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val kinds: Set<EntryKind> = emptySet(),
    val categories: Set<CostCategory> = emptySet(),
    val minCents: Long? = null,
    val maxCents: Long? = null,
    val execution: Execution? = null,
    val paymentMethod: PaymentMethod? = null,
    val fuelCard: String = "",
    val onlyWithAttachment: Boolean = false,
) {
    val isEmpty: Boolean get() = this == SearchFilter()
}

object Search {
    /** Filtert Einträge; leere Filterfelder schränken nicht ein. Ergebnis neueste zuerst. */
    fun apply(entries: List<LedgerEntry>, filter: SearchFilter): List<LedgerEntry> {
        val words = fold(filter.text).split(' ').filter { it.isNotBlank() }
        return entries.filter { e ->
            (filter.vehicleIds.isEmpty() || e.vehicleId in filter.vehicleIds) &&
                (filter.from == null || !e.date.isBefore(filter.from)) &&
                (filter.to == null || !e.date.isAfter(filter.to)) &&
                (filter.kinds.isEmpty() || e.kind in filter.kinds) &&
                (filter.categories.isEmpty() || e.category in filter.categories) &&
                (filter.minCents == null || e.amountCents >= filter.minCents) &&
                (filter.maxCents == null || e.amountCents <= filter.maxCents) &&
                (filter.execution == null || e.execution == filter.execution) &&
                (filter.paymentMethod == null || e.paymentMethod == filter.paymentMethod) &&
                (filter.fuelCard.isBlank() || e.fuelCard.contains(filter.fuelCard.trim(), ignoreCase = true)) &&
                (!filter.onlyWithAttachment || e.attachmentNames.isNotEmpty()) &&
                words.all { it in haystack(e) }
        }.sortedWith(compareByDescending<LedgerEntry> { it.date }.thenByDescending { it.odometerKm ?: 0 })
    }

    private fun haystack(e: LedgerEntry): String = fold(
        listOf(
            e.title, e.note, e.fuelCard, e.categoryLabel, e.lineItemsText,
            e.attachmentNames.joinToString(" "), e.attachmentText, Formats.centsPlain(e.amountCents),
        ).joinToString(" "),
    )

    /** Akzentzeichen außer dem Trema der Umlaute (U+0308): „öl“ soll weiter nicht „Volltankung“ finden. */
    private val marks = Regex("""[\p{Mn}&&[^\x{0308}]]+""")

    /**
     * Kleinschreibung ohne fremde Akzente. Die Texterkennung liest auf Fotos gern „SCHRAUBE“ als „SČHRAUBE“;
     * gesucht wird trotzdem „Schraube“. Umlaute bleiben Umlaute.
     */
    fun fold(text: String): String {
        val stripped = marks.replace(java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD), "")
        return java.text.Normalizer.normalize(stripped, java.text.Normalizer.Form.NFC)
    }
}
