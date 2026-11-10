package de.blechakte.ui.common

import java.time.LocalDate

/** Häufige Zeiträume für Statistik und Suche. */
enum class Period(val label: String) {
    ALL("Gesamt"),
    LAST_12_MONTHS("12 Monate"),
    THIS_YEAR("Dieses Jahr"),
    LAST_YEAR("Letztes Jahr"),
    ;

    fun range(today: LocalDate = LocalDate.now()): Pair<LocalDate?, LocalDate?> = when (this) {
        ALL -> null to null
        LAST_12_MONTHS -> today.minusMonths(12).plusDays(1) to today
        THIS_YEAR -> today.withDayOfYear(1) to today
        LAST_YEAR -> today.minusYears(1).withDayOfYear(1) to today.withDayOfYear(1).minusDays(1)
    }
}
