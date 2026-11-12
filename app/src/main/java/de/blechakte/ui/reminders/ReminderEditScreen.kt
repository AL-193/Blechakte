package de.blechakte.ui.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import de.blechakte.data.BlechakteRepository
import de.blechakte.data.db.ReminderEntity
import de.blechakte.data.reminders.ReminderNotifier
import de.blechakte.domain.Formats
import de.blechakte.domain.ReminderType
import de.blechakte.ui.ReminderEditRoute
import de.blechakte.ui.common.DateInput
import de.blechakte.ui.common.Dropdown
import de.blechakte.ui.common.EditScaffold
import de.blechakte.ui.common.FormBaseline
import de.blechakte.ui.common.NumberInput
import de.blechakte.ui.common.SectionTitle
import de.blechakte.ui.common.TextInput
import de.blechakte.ui.common.appViewModel
import kotlinx.coroutines.launch
import java.time.LocalDate

data class ReminderForm(
    val type: ReminderType = ReminderType.INSPECTION,
    val title: String = ReminderType.INSPECTION.label,
    val dueDate: LocalDate? = null,
    val dueKm: String = "",
    val repeatMonths: String = ReminderType.INSPECTION.defaultRepeatMonths?.toString().orEmpty(),
    val repeatKm: String = "",
    val notifyDaysBefore: String = "14",
    val note: String = "",
    val showErrors: Boolean = false,
) {
    val titleError: String? get() = if (showErrors && title.isBlank()) "Bitte einen Titel angeben" else null
    val dueError: String?
        get() = if (showErrors && dueDate == null && Formats.parseInt(dueKm) == null) "Bitte Datum oder km-Stand angeben" else null
}

class ReminderEditViewModel(
    private val repository: BlechakteRepository,
    private val notifier: ReminderNotifier,
    handle: SavedStateHandle,
) : ViewModel() {
    private val route = handle.toRoute<ReminderEditRoute>()
    val isNew = route.reminderId == null
    private var original: ReminderEntity? = null

    var form by mutableStateOf(ReminderForm())
        private set
    private val baseline = FormBaseline<ReminderForm> { it.copy(showErrors = false) }
    var currentKm by mutableStateOf<Int?>(null)
        private set

    init {
        viewModelScope.launch {
            currentKm = repository.currentOdometer(route.vehicleId)
            route.reminderId?.let { repository.getReminder(it) }?.let { r ->
                original = r
                form = ReminderForm(
                    type = r.type,
                    title = r.title,
                    dueDate = r.dueDate,
                    dueKm = r.dueOdometerKm?.toString().orEmpty(),
                    repeatMonths = r.repeatMonths?.toString().orEmpty(),
                    repeatKm = r.repeatKm?.toString().orEmpty(),
                    notifyDaysBefore = r.notifyDaysBefore.toString(),
                    note = r.note,
                )
            }
            baseline.set(form)
        }
    }

    val hasChanges: Boolean get() = baseline.differs(form)

    fun update(change: ReminderForm.() -> ReminderForm) {
        form = form.change()
    }

    /** Titel und übliche Wiederholung folgen der Art, solange der Nutzer sie nicht selbst geändert hat. */
    fun setType(type: ReminderType) = update {
        val titleUntouched = title.isBlank() || title == this.type.label
        val repeatUntouched = repeatMonths == this.type.defaultRepeatMonths?.toString().orEmpty()
        copy(
            type = type,
            title = if (titleUntouched) type.label.takeIf { type != ReminderType.CUSTOM }.orEmpty() else title,
            repeatMonths = if (repeatUntouched) type.defaultRepeatMonths?.toString().orEmpty() else repeatMonths,
        )
    }

    fun save(onDone: () -> Unit) {
        val f = form.copy(showErrors = true)
        form = f
        if (f.titleError != null || f.dueError != null) return
        val base = original ?: ReminderEntity(vehicleId = route.vehicleId, type = f.type, title = f.title)
        val reminder = base.copy(
            type = f.type,
            title = f.title.trim(),
            dueDate = f.dueDate,
            dueOdometerKm = Formats.parseInt(f.dueKm),
            repeatMonths = Formats.parseInt(f.repeatMonths)?.takeIf { it > 0 },
            repeatKm = Formats.parseInt(f.repeatKm)?.takeIf { it > 0 },
            notifyDaysBefore = Formats.parseInt(f.notifyDaysBefore)?.coerceIn(0, 365) ?: 14,
            note = f.note.trim(),
        )
        viewModelScope.launch {
            repository.saveReminder(reminder)
            // Ist der Termin schon (bald) fällig, sofort melden statt erst bei der nächsten Hintergrundprüfung.
            notifier.check()
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = original?.id ?: return
        viewModelScope.launch {
            repository.deleteReminder(id)
            notifier.cancel(id)
            onDone()
        }
    }
}

@Composable
fun ReminderEditScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, h -> ReminderEditViewModel(c.repository, c.reminderNotifier, h) }
    val f = vm.form

    EditScaffold(
        title = if (vm.isNew) "Termin anlegen" else "Termin bearbeiten",
        onBack = onBack,
        onSave = { vm.save(onBack) },
        onDelete = if (vm.isNew) null else ({ vm.delete(onBack) }),
        deleteTitle = "Termin löschen?",
        hasChanges = vm.hasChanges,
        deleteText = "Der Termin wird gelöscht.",
    ) {
        Dropdown(f.type, ReminderType.entries, "Art", { it.label }, vm::setType)
        TextInput(f.title, { vm.update { copy(title = it) } }, "Titel", error = f.titleError)

        SectionTitle("Fällig")
        DateInput(f.dueDate, { vm.update { copy(dueDate = it) } }, "Fällig am", optional = true)
        NumberInput(
            f.dueKm, { vm.update { copy(dueKm = it) } }, "Fällig bei km-Stand", suffix = "km", decimal = false,
            supporting = vm.currentKm?.let { "Aktueller km-Stand: ${Formats.km(it)}" },
        )
        f.dueError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        Text(
            "Datum und km-Stand lassen sich kombinieren; es gilt, was zuerst eintritt.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SectionTitle("Wiederholung (optional)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberInput(f.repeatMonths, { vm.update { copy(repeatMonths = it) } }, "Alle", Modifier.weight(1f), suffix = "Monate", decimal = false)
            NumberInput(f.repeatKm, { vm.update { copy(repeatKm = it) } }, "oder alle", Modifier.weight(1f), suffix = "km", decimal = false)
        }
        Text(
            "Beim Abhaken legt die App den nächsten Termin an.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SectionTitle("Erinnerung")
        NumberInput(
            f.notifyDaysBefore, { vm.update { copy(notifyDaysBefore = it) } }, "Vorher erinnern", suffix = "Tage", decimal = false,
            supporting = "Beim km-Stand erinnert die App 1.000 km vorher",
        )

        SectionTitle("Notiz")
        TextInput(f.note, { vm.update { copy(note = it) } }, "Notiz", singleLine = false)
        Text(" ")
    }
}
