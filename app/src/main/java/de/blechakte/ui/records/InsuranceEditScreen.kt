package de.blechakte.ui.records

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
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
import de.blechakte.data.db.InsuranceEntity
import de.blechakte.data.files.AttachmentStore
import de.blechakte.data.ocr.TextRecognizer
import de.blechakte.domain.ocr.InsuranceDocument
import de.blechakte.domain.ocr.InsuranceParser
import de.blechakte.ui.entries.OcrSuggestion
import de.blechakte.domain.Coverage
import de.blechakte.domain.Formats
import de.blechakte.domain.PaymentInterval
import de.blechakte.ui.InsuranceEditRoute
import de.blechakte.ui.common.DateInput
import de.blechakte.ui.common.Dropdown
import de.blechakte.ui.common.EditScaffold
import de.blechakte.ui.common.FormBaseline
import de.blechakte.ui.common.NumberInput
import de.blechakte.ui.common.SectionTitle
import de.blechakte.ui.common.Suggestions
import de.blechakte.ui.common.SwitchRow
import de.blechakte.ui.common.TextInput
import de.blechakte.ui.common.appViewModel
import de.blechakte.ui.entries.AttachmentDraft
import de.blechakte.ui.entries.AttachmentSection
import kotlinx.coroutines.launch
import java.time.LocalDate

data class InsuranceForm(
    val insurer: String = "",
    val contractNumber: String = "",
    val coverage: Coverage = Coverage.LIABILITY,
    val sfLiability: String = "",
    val sfComprehensive: String = "",
    val deductiblePartial: String = "",
    val deductibleFull: String = "",
    val periodStart: LocalDate = LocalDate.now().withDayOfYear(1),
    val periodEnd: LocalDate = LocalDate.now().withDayOfYear(1).plusYears(1).minusDays(1),
    val interval: PaymentInterval = PaymentInterval.YEARLY,
    val premium: String = "",
    val remindCancellation: Boolean = true,
    val note: String = "",
    val showErrors: Boolean = false,
) {
    val premiumError: String? get() = if (showErrors && (Formats.parseCents(premium) ?: 0L) <= 0L) "Bitte Beitrag angeben" else null
    val periodError: String? get() = if (periodEnd.isBefore(periodStart)) "Das Ende liegt vor dem Beginn" else null
    val cancellationDate: LocalDate get() = periodEnd.minusMonths(1)
}

class InsuranceEditViewModel(
    private val repository: BlechakteRepository,
    store: AttachmentStore,
    recognizer: TextRecognizer,
    handle: SavedStateHandle,
) : ViewModel() {
    private val route = handle.toRoute<InsuranceEditRoute>()
    val isNew = route.entryId == null
    private var original: InsuranceEntity? = null

    var form by mutableStateOf(InsuranceForm())
        private set
    private val baseline = FormBaseline<InsuranceForm> { it.copy(showErrors = false) }
    var knownInsurers by mutableStateOf<List<String>>(emptyList())
        private set
    val attachments: AttachmentDraft = AttachmentDraft(store, viewModelScope, recognizer) { rows ->
        val doc = InsuranceParser.parse(rows)
        attachments.suggestion = OcrSuggestion(doc.fields()) { keys -> apply(doc.only(keys)) }
    }

    init {
        viewModelScope.launch {
            knownInsurers = repository.knownInsurers()
            val entry = route.entryId?.let { repository.getInsurance(it) }
            if (entry != null) {
                original = entry
                attachments.existing = repository.attachmentsOf(entry.id)
                form = entry.toForm(remind = repository.hasCancellationReminder(entry.id), premium = Formats.centsPlain(entry.premiumCents))
            } else {
                // Folgejahr: Vertragsdaten übernehmen, Zeitraum schließt an den letzten an.
                repository.latestInsurance(route.vehicleId)?.let { last ->
                    val start = last.periodEnd.plusDays(1)
                    form = last.toForm(remind = true, premium = "").copy(
                        periodStart = start,
                        periodEnd = start.plusYears(1).minusDays(1),
                        note = "",
                    )
                }
            }
            baseline.set(form)
        }
    }

    val hasChanges: Boolean get() = baseline.differs(form) || attachments.hasChanges

    private fun InsuranceEntity.toForm(remind: Boolean, premium: String) = InsuranceForm(
        insurer = insurer,
        contractNumber = contractNumber,
        coverage = coverage,
        sfLiability = sfLiability,
        sfComprehensive = sfComprehensive,
        deductiblePartial = deductiblePartialCents?.let(Formats::centsPlain).orEmpty(),
        deductibleFull = deductibleFullCents?.let(Formats::centsPlain).orEmpty(),
        periodStart = periodStart,
        periodEnd = periodEnd,
        interval = paymentInterval,
        premium = premium,
        remindCancellation = remind,
        note = note,
    )

    private fun apply(d: InsuranceDocument) = update {
        copy(
            insurer = d.insurer ?: insurer,
            contractNumber = d.contractNumber ?: contractNumber,
            coverage = d.coverage ?: coverage,
            sfLiability = d.sfLiability ?: sfLiability,
            sfComprehensive = d.sfComprehensive ?: sfComprehensive,
            deductiblePartial = d.deductiblePartialCents?.let(Formats::centsPlain) ?: deductiblePartial,
            deductibleFull = d.deductibleFullCents?.let(Formats::centsPlain) ?: deductibleFull,
            periodStart = d.periodStart ?: periodStart,
            periodEnd = d.periodEnd ?: periodEnd,
            interval = d.interval ?: interval,
            premium = d.premiumCents?.let(Formats::centsPlain) ?: premium,
        )
    }

    fun update(change: InsuranceForm.() -> InsuranceForm) {
        form = form.change()
    }

    fun save(onDone: () -> Unit) {
        val f = form.copy(showErrors = true)
        form = f
        if (f.premiumError != null || f.periodError != null) return
        val base = original ?: InsuranceEntity(
            vehicleId = route.vehicleId, coverage = f.coverage, periodStart = f.periodStart, periodEnd = f.periodEnd, premiumCents = 0,
        )
        val entry = base.copy(
            insurer = f.insurer.trim(),
            contractNumber = f.contractNumber.trim(),
            coverage = f.coverage,
            sfLiability = f.sfLiability.trim(),
            sfComprehensive = if (f.coverage == Coverage.COMPREHENSIVE) f.sfComprehensive.trim() else "",
            deductiblePartialCents = if (f.coverage != Coverage.LIABILITY) Formats.parseCents(f.deductiblePartial) else null,
            deductibleFullCents = if (f.coverage == Coverage.COMPREHENSIVE) Formats.parseCents(f.deductibleFull) else null,
            periodStart = f.periodStart,
            periodEnd = f.periodEnd,
            paymentInterval = f.interval,
            premiumCents = Formats.parseCents(f.premium)!!,
            note = f.note.trim(),
        )
        viewModelScope.launch {
            repository.saveInsurance(entry, attachments.staged, attachments.removed, f.remindCancellation)
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = original?.id ?: return
        viewModelScope.launch {
            repository.deleteInsurance(id)
            onDone()
        }
    }

    override fun onCleared() {
        attachments.discardStaged()
    }
}

@Composable
fun InsuranceEditScreen(onBack: () -> Unit, onOpenAttachment: (String) -> Unit) {
    val vm = appViewModel { c, h -> InsuranceEditViewModel(c.repository, c.attachmentStore, c.textRecognizer, h) }
    val f = vm.form

    EditScaffold(
        title = if (vm.isNew) "Versicherung erfassen" else "Versicherung bearbeiten",
        onBack = onBack,
        onSave = { vm.save(onBack) },
        saveEnabled = !vm.attachments.busy,
        onDelete = if (vm.isNew) null else ({ vm.delete(onBack) }),
        deleteTitle = "Versicherung löschen?",
        deleteText = "Der Eintrag, seine Belege und der Termin zur Kündigungsfrist werden gelöscht.",
        hasChanges = vm.hasChanges,
    ) {
        AttachmentSection(vm.attachments, onOpenAttachment)
        SectionTitle("Vertrag")
        TextInput(f.insurer, { vm.update { copy(insurer = it) } }, "Versicherer")
        Suggestions(f.insurer, vm.knownInsurers) { vm.update { copy(insurer = it) } }
        TextInput(f.contractNumber, { vm.update { copy(contractNumber = it) } }, "Vertragsnummer")
        Dropdown(f.coverage, Coverage.entries, "Deckung", { it.label }, { vm.update { copy(coverage = it) } })
        SectionTitle("Schadenfreiheitsklasse (SF) und Selbstbeteiligung (SB)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextInput(f.sfLiability, { vm.update { copy(sfLiability = it) } }, "SF Haftpflicht", Modifier.weight(1f))
            if (f.coverage == Coverage.COMPREHENSIVE) {
                TextInput(f.sfComprehensive, { vm.update { copy(sfComprehensive = it) } }, "SF Vollkasko", Modifier.weight(1f))
            }
        }
        if (f.coverage != Coverage.LIABILITY) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberInput(f.deductiblePartial, { vm.update { copy(deductiblePartial = it) } }, "SB Teilkasko", Modifier.weight(1f), suffix = "€")
                if (f.coverage == Coverage.COMPREHENSIVE) {
                    NumberInput(f.deductibleFull, { vm.update { copy(deductibleFull = it) } }, "SB Vollkasko", Modifier.weight(1f), suffix = "€")
                }
            }
        }

        SectionTitle("Zeitraum und Beitrag")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DateInput(f.periodStart, { d -> d?.let { vm.update { copy(periodStart = it) } } }, "Beginn", Modifier.weight(1f))
            DateInput(f.periodEnd, { d -> d?.let { vm.update { copy(periodEnd = it) } } }, "Ende", Modifier.weight(1f))
        }
        f.periodError?.let { Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error) }
        NumberInput(
            f.premium, { vm.update { copy(premium = it) } }, "Beitrag für den Zeitraum", suffix = "€", error = f.premiumError,
            supporting = "Gesamtbetrag für Beginn bis Ende; die Statistik verteilt ihn auf die Monate",
        )
        Dropdown(f.interval, PaymentInterval.entries, "Zahlweise", { it.label }, { vm.update { copy(interval = it) } })
        SwitchRow(
            "An Kündigungsfrist erinnern", f.remindCancellation, { vm.update { copy(remindCancellation = it) } },
            supporting = "Termin am ${Formats.date(f.cancellationDate)}, ein Monat vor Vertragsende",
        )

        SectionTitle("Notiz")
        TextInput(f.note, { vm.update { copy(note = it) } }, "Notiz", singleLine = false)

        Text(" ")
    }
}
