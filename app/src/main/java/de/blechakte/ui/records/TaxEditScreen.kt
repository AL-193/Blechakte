package de.blechakte.ui.records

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
import de.blechakte.data.db.VehicleTaxEntity
import de.blechakte.data.files.AttachmentStore
import de.blechakte.data.ocr.TextRecognizer
import de.blechakte.domain.ocr.TaxNotice
import de.blechakte.domain.ocr.TaxNoticeParser
import de.blechakte.ui.entries.OcrSuggestion
import de.blechakte.domain.Formats
import de.blechakte.ui.TaxEditRoute
import de.blechakte.ui.common.DateInput
import de.blechakte.ui.common.EditScaffold
import de.blechakte.ui.common.FormBaseline
import de.blechakte.ui.common.NumberInput
import de.blechakte.ui.common.SectionTitle
import de.blechakte.ui.common.TextInput
import de.blechakte.ui.common.appViewModel
import de.blechakte.ui.entries.AttachmentDraft
import de.blechakte.ui.entries.AttachmentSection
import kotlinx.coroutines.launch
import java.time.LocalDate

data class TaxForm(
    val periodStart: LocalDate = LocalDate.now().withDayOfYear(1),
    val periodEnd: LocalDate = LocalDate.now().withDayOfYear(1).plusYears(1).minusDays(1),
    val amount: String = "",
    val noticeDate: LocalDate? = null,
    val reference: String = "",
    val note: String = "",
    val showErrors: Boolean = false,
) {
    val amountError: String? get() = if (showErrors && (Formats.parseCents(amount) ?: 0L) <= 0L) "Bitte Betrag angeben" else null
    val periodError: String? get() = if (periodEnd.isBefore(periodStart)) "Das Ende liegt vor dem Beginn" else null
}

class TaxEditViewModel(
    private val repository: BlechakteRepository,
    store: AttachmentStore,
    recognizer: TextRecognizer,
    handle: SavedStateHandle,
) : ViewModel() {
    private val route = handle.toRoute<TaxEditRoute>()
    val isNew = route.entryId == null
    private var original: VehicleTaxEntity? = null

    var form by mutableStateOf(TaxForm())
        private set
    private val baseline = FormBaseline<TaxForm> { it.copy(showErrors = false) }
    val attachments: AttachmentDraft = AttachmentDraft(store, viewModelScope, recognizer) { rows ->
        val notice = TaxNoticeParser.parse(rows)
        attachments.suggestion = OcrSuggestion(notice.fields()) { keys -> apply(notice.only(keys)) }
    }

    init {
        viewModelScope.launch {
            val entry = route.entryId?.let { repository.getTax(it) }
            if (entry != null) {
                original = entry
                attachments.existing = repository.attachmentsOf(entry.id)
                form = TaxForm(
                    periodStart = entry.periodStart,
                    periodEnd = entry.periodEnd,
                    amount = Formats.centsPlain(entry.amountCents),
                    noticeDate = entry.noticeDate,
                    reference = entry.reference,
                    note = entry.note,
                )
            } else {
                // Die Kfz-Steuer bleibt meist gleich: Betrag und Kassenzeichen vom Vorjahr vorschlagen.
                repository.latestTax(route.vehicleId)?.let { last ->
                    val start = last.periodEnd.plusDays(1)
                    form = TaxForm(
                        periodStart = start,
                        periodEnd = start.plusYears(1).minusDays(1),
                        amount = Formats.centsPlain(last.amountCents),
                        reference = last.reference,
                    )
                }
            }
            baseline.set(form)
        }
    }

    val hasChanges: Boolean get() = baseline.differs(form) || attachments.hasChanges

    private fun apply(n: TaxNotice) = update {
        copy(
            periodStart = n.periodStart ?: periodStart,
            periodEnd = n.periodEnd ?: periodEnd,
            amount = n.amountCents?.let(Formats::centsPlain) ?: amount,
            noticeDate = n.noticeDate ?: noticeDate,
            reference = n.reference ?: reference,
        )
    }

    fun update(change: TaxForm.() -> TaxForm) {
        form = form.change()
    }

    fun save(onDone: () -> Unit) {
        val f = form.copy(showErrors = true)
        form = f
        if (f.amountError != null || f.periodError != null) return
        val base = original ?: VehicleTaxEntity(
            vehicleId = route.vehicleId, periodStart = f.periodStart, periodEnd = f.periodEnd, amountCents = 0,
        )
        val entry = base.copy(
            periodStart = f.periodStart,
            periodEnd = f.periodEnd,
            amountCents = Formats.parseCents(f.amount)!!,
            noticeDate = f.noticeDate,
            reference = f.reference.trim(),
            note = f.note.trim(),
        )
        viewModelScope.launch {
            repository.saveTax(entry, attachments.staged, attachments.removed)
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = original?.id ?: return
        viewModelScope.launch {
            repository.deleteTax(id)
            onDone()
        }
    }

    override fun onCleared() {
        attachments.discardStaged()
    }
}

@Composable
fun TaxEditScreen(onBack: () -> Unit, onOpenAttachment: (String) -> Unit) {
    val vm = appViewModel { c, h -> TaxEditViewModel(c.repository, c.attachmentStore, c.textRecognizer, h) }
    val f = vm.form

    EditScaffold(
        title = if (vm.isNew) "Kfz-Steuer erfassen" else "Kfz-Steuer bearbeiten",
        onBack = onBack,
        onSave = { vm.save(onBack) },
        saveEnabled = !vm.attachments.busy,
        onDelete = if (vm.isNew) null else ({ vm.delete(onBack) }),
        deleteTitle = "Kfz-Steuer löschen?",
        hasChanges = vm.hasChanges,
    ) {
        AttachmentSection(vm.attachments, onOpenAttachment)
        SectionTitle("Bescheid")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DateInput(f.periodStart, { d -> d?.let { vm.update { copy(periodStart = it) } } }, "Beginn", Modifier.weight(1f))
            DateInput(f.periodEnd, { d -> d?.let { vm.update { copy(periodEnd = it) } } }, "Ende", Modifier.weight(1f))
        }
        f.periodError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        NumberInput(
            f.amount, { vm.update { copy(amount = it) } }, "Betrag für den Zeitraum", suffix = "€", error = f.amountError,
            supporting = "Die Statistik verteilt ihn auf die Monate",
        )
        TextInput(f.reference, { vm.update { copy(reference = it) } }, "Kassenzeichen")
        DateInput(f.noticeDate, { vm.update { copy(noticeDate = it) } }, "Datum des Bescheids", optional = true)

        SectionTitle("Notiz")
        TextInput(f.note, { vm.update { copy(note = it) } }, "Notiz", singleLine = false)

        Text(" ")
    }
}
