package de.blechakte.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class ReminderState(val label: String) {
    OVERDUE("Überfällig"),
    DUE_SOON("Bald fällig"),
    UPCOMING("Geplant"),
}

/** Fälligkeit von Terminen nach Datum und/oder km-Stand. Ohne Android, damit es testbar bleibt. */
object ReminderLogic {
    /** Ab so vielen km vor dem Ziel-km-Stand gilt ein Termin als „bald fällig“. */
    const val KM_WARNING = 1000

    fun state(
        dueDate: LocalDate?,
        dueOdometerKm: Int?,
        notifyDaysBefore: Int,
        today: LocalDate,
        currentKm: Int?,
    ): ReminderState {
        val daysLeft = dueDate?.let { ChronoUnit.DAYS.between(today, it) }
        val kmLeft = if (dueOdometerKm != null && currentKm != null) dueOdometerKm - currentKm else null
        return when {
            (daysLeft != null && daysLeft < 0) || (kmLeft != null && kmLeft <= 0) -> ReminderState.OVERDUE
            (daysLeft != null && daysLeft <= notifyDaysBefore) || (kmLeft != null && kmLeft <= KM_WARNING) -> ReminderState.DUE_SOON
            else -> ReminderState.UPCOMING
        }
    }

    /** „in 12 Tagen (23.11.2026) · in 800 km (bei 120.000 km)“ */
    fun dueText(dueDate: LocalDate?, dueOdometerKm: Int?, today: LocalDate, currentKm: Int?): String {
        val datePart = dueDate?.let {
            val days = ChronoUnit.DAYS.between(today, it)
            val relative = when {
                days == 0L -> "heute"
                days == 1L -> "morgen"
                days > 1 -> "in $days Tagen"
                days == -1L -> "seit gestern überfällig"
                else -> "seit ${-days} Tagen überfällig"
            }
            "$relative (${Formats.date(it)})"
        }
        val kmPart = dueOdometerKm?.let {
            val left = currentKm?.let { now -> it - now }
            when {
                left == null -> "bei ${Formats.km(it)}"
                left > 0 -> "in ${Formats.km(left)} (bei ${Formats.km(it)})"
                left == 0 -> "km-Stand erreicht (${Formats.km(it)})"
                else -> "${Formats.km(-left)} überzogen (bei ${Formats.km(it)})"
            }
        }
        return listOfNotNull(datePart, kmPart).joinToString(" · ").ifEmpty { "ohne Fälligkeit" }
    }

    /** Sortierschlüssel: dringendste zuerst. */
    fun urgency(dueDate: LocalDate?, dueOdometerKm: Int?, today: LocalDate, currentKm: Int?): Long {
        val days = dueDate?.let { ChronoUnit.DAYS.between(today, it) }
        // 1000 km entsprechen grob einem Monat Fahren.
        val kmAsDays = if (dueOdometerKm != null && currentKm != null) (dueOdometerKm - currentKm) * 30L / 1000 else null
        return listOfNotNull(days, kmAsDays).minOrNull() ?: Long.MAX_VALUE
    }

    data class Next(val dueDate: LocalDate?, val dueOdometerKm: Int?)

    /**
     * Nächste Fälligkeit eines wiederkehrenden Termins, oder null, wenn er nicht wiederkehrt.
     * Die HU zählt ab dem alten Fälligkeitsdatum, alles andere ab dem Tag der Erledigung.
     */
    fun next(
        type: ReminderType,
        dueDate: LocalDate?,
        dueOdometerKm: Int?,
        repeatMonths: Int?,
        repeatKm: Int?,
        completedOn: LocalDate,
        completedKm: Int?,
    ): Next? {
        val months = repeatMonths?.takeIf { it > 0 }
        val km = repeatKm?.takeIf { it > 0 }
        if (months == null && km == null) return null
        val base = if (type == ReminderType.INSPECTION && dueDate != null) dueDate else completedOn
        return Next(
            dueDate = months?.let { base.plusMonths(it.toLong()) },
            dueOdometerKm = km?.let { (completedKm ?: dueOdometerKm)?.plus(it) },
        ).takeIf { it.dueDate != null || it.dueOdometerKm != null }
    }
}
