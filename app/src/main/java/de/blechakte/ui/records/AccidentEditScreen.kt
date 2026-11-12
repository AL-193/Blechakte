package de.blechakte.ui.records

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import de.blechakte.data.BlechakteRepository
import de.blechakte.data.db.AccidentEntity
import de.blechakte.data.db.CostEntryEntity
import de.blechakte.data.files.AttachmentStore
import de.blechakte.data.location.LocationService
import de.blechakte.data.ocr.TextRecognizer
import de.blechakte.domain.AccidentStatus
import de.blechakte.domain.Fault
import de.blechakte.domain.Formats
import de.blechakte.ui.AccidentEditRoute
import de.blechakte.ui.common.AddressLocator
import de.blechakte.ui.common.DateInput
import de.blechakte.ui.common.Dropdown
import de.blechakte.ui.common.EditScaffold
import de.blechakte.ui.common.FormBaseline
import de.blechakte.ui.common.LocationAddressField
import de.blechakte.ui.common.NumberInput
import de.blechakte.ui.common.SectionTitle
import de.blechakte.ui.common.TextInput
import de.blechakte.ui.common.appViewModel
import de.blechakte.ui.entries.AttachmentDraft
import de.blechakte.ui.entries.AttachmentSection
import kotlinx.coroutines.launch
import java.time.LocalDate

data class AccidentForm(
    val date: LocalDate = LocalDate.now(),
    val location: String = "",
    val odometer: String = "",
    val description: String = "",
    val fault: Fault = Fault.UNCLEAR,
    val status: AccidentStatus = AccidentStatus.OPEN,
    val opponentName: String = "",
    val opponentPlate: String = "",
    val opponentInsurer: String = "",
    val policeReference: String = "",
    val claimNumber: String = "",
    val damage: String = "",
    val reimbursed: String = "",
    val reimbursedOn: LocalDate? = null,
    val note: String = "",
)

class AccidentEditViewModel(
    private val repository: BlechakteRepository,
    store: AttachmentStore,
    location: LocationService,
    recognizer: TextRecognizer,
    handle: SavedStateHandle,
) : ViewModel() {
    private val route = handle.toRoute<AccidentEditRoute>()
    val vehicleId = route.vehicleId
    val accidentId = route.entryId
    val isNew = accidentId == null
    private var original: AccidentEntity? = null

    var form by mutableStateOf(AccidentForm())
        private set
    private val baseline = FormBaseline<AccidentForm>()
    /** Rechnungen, die diesem Unfall zugeordnet sind. */
    var costs by mutableStateOf<List<CostEntryEntity>>(emptyList())
        private set
    val attachments = AttachmentDraft(store, viewModelScope, recognizer, suggestsValues = false)
    val addressLocator = AddressLocator(location, viewModelScope)

    val costsSumCents: Long get() = costs.sumOf { it.totalCents }
    val reimbursedCents: Long get() = Formats.parseCents(form.reimbursed) ?: 0L

    init {
        if (accidentId != null) {
            viewModelScope.launch {
                repository.getAccident(accidentId)?.let { a ->
                    original = a
                    attachments.existing = repository.attachmentsOf(a.id)
                    form = AccidentForm(
                        date = a.date,
                        location = a.location,
                        odometer = a.odometerKm?.toString().orEmpty(),
                        description = a.description,
                        fault = a.fault,
                        status = a.status,
                        opponentName = a.opponentName,
                        opponentPlate = a.opponentPlate,
                        opponentInsurer = a.opponentInsurer,
                        policeReference = a.policeReference,
                        claimNumber = a.claimNumber,
                        damage = a.damageCents?.let(Formats::centsPlain).orEmpty(),
                        reimbursed = a.reimbursedCents?.let(Formats::centsPlain).orEmpty(),
                        reimbursedOn = a.reimbursedOn,
                        note = a.note,
                    )
                }
                baseline.set(form)
            }
            viewModelScope.launch { repository.costsOfAccident(accidentId).collect { costs = it } }
        } else {
            baseline.set(form)
        }
    }

    val hasChanges: Boolean get() = baseline.differs(form) || attachments.hasChanges

    fun update(change: AccidentForm.() -> AccidentForm) {
        form = form.change()
    }

    fun save(onDone: () -> Unit) {
        val f = form
        val base = original ?: AccidentEntity(vehicleId = vehicleId, date = f.date)
        val reimbursed = Formats.parseCents(f.reimbursed)?.takeIf { it > 0 }
        val entry = base.copy(
            date = f.date,
            location = f.location.trim(),
            odometerKm = Formats.parseInt(f.odometer),
            description = f.description.trim(),
            fault = f.fault,
            status = f.status,
            opponentName = f.opponentName.trim(),
            opponentPlate = f.opponentPlate.trim().uppercase(),
            opponentInsurer = f.opponentInsurer.trim(),
            policeReference = f.policeReference.trim(),
            claimNumber = f.claimNumber.trim(),
            damageCents = Formats.parseCents(f.damage),
            reimbursedCents = reimbursed,
            reimbursedOn = if (reimbursed != null) f.reimbursedOn else null,
            note = f.note.trim(),
        )
        viewModelScope.launch {
            repository.saveAccident(entry, attachments.staged, attachments.removed)
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = original?.id ?: return
        viewModelScope.launch {
            repository.deleteAccident(id)
            onDone()
        }
    }

    override fun onCleared() {
        attachments.discardStaged()
    }
}

@Composable
fun AccidentEditScreen(
    onBack: () -> Unit,
    onOpenAttachment: (String) -> Unit,
    onAddCost: (vehicleId: String, accidentId: String) -> Unit,
    onOpenCost: (vehicleId: String, costId: String) -> Unit,
) {
    val vm = appViewModel { c, h -> AccidentEditViewModel(c.repository, c.attachmentStore, c.locationService, c.textRecognizer, h) }
    val f = vm.form

    EditScaffold(
        title = if (vm.isNew) "Unfall erfassen" else "Unfall bearbeiten",
        onBack = onBack,
        onSave = { vm.save(onBack) },
        saveEnabled = !vm.attachments.busy,
        onDelete = if (vm.isNew) null else ({ vm.delete(onBack) }),
        deleteTitle = "Unfall löschen?",
        deleteText = "Der Unfall und seine Belege werden gelöscht. Zugeordnete Rechnungen bleiben als normale Kosten erhalten.",
        hasChanges = vm.hasChanges,
    ) {
        DateInput(f.date, { d -> d?.let { vm.update { copy(date = it) } } }, "Datum")
        LocationAddressField(f.location, { vm.update { copy(location = it) } }, "Unfallort", vm.addressLocator)
        TextInput(f.description, { vm.update { copy(description = it) } }, "Hergang", singleLine = false)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Dropdown(f.fault, Fault.entries, "Schuld", { it.label }, { vm.update { copy(fault = it) } }, Modifier.weight(1f))
            Dropdown(f.status, AccidentStatus.entries, "Status", { it.label }, { vm.update { copy(status = it) } }, Modifier.weight(1f))
        }
        NumberInput(f.odometer, { vm.update { copy(odometer = it) } }, "km-Stand (optional)", suffix = "km", decimal = false)

        SectionTitle("Unfallgegner")
        TextInput(f.opponentName, { vm.update { copy(opponentName = it) } }, "Name")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextInput(
                f.opponentPlate, { vm.update { copy(opponentPlate = it) } }, "Kennzeichen", Modifier.weight(1f),
                capitalization = KeyboardCapitalization.Characters,
            )
            TextInput(f.opponentInsurer, { vm.update { copy(opponentInsurer = it) } }, "Versicherung", Modifier.weight(1f))
        }

        SectionTitle("Aktenzeichen")
        TextInput(f.claimNumber, { vm.update { copy(claimNumber = it) } }, "Schadennummer der Versicherung")
        TextInput(f.policeReference, { vm.update { copy(policeReference = it) } }, "Aktenzeichen der Polizei")

        SectionTitle("Kosten und Erstattung")
        NumberInput(f.damage, { vm.update { copy(damage = it) } }, "Schadenshöhe laut Gutachten", suffix = "€")
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 8.dp)) {
                Text(
                    "Rechnungen",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
                val accidentId = vm.accidentId
                if (accidentId == null) {
                    Text(
                        "Nach dem Speichern kannst du dem Unfall Rechnungen zuordnen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                } else {
                    vm.costs.forEach { cost ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onOpenCost(vm.vehicleId, cost.id) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(cost.provider.ifBlank { cost.category.label }, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${Formats.date(cost.date)} · ${cost.category.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(Formats.euro(cost.totalCents), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    TextButton(onClick = { onAddCost(vm.vehicleId, accidentId) }, modifier = Modifier.padding(horizontal = 4.dp)) {
                        Icon(Icons.Default.Add, null)
                        Text(" Rechnung hinzufügen")
                    }
                    HorizontalDivider()
                    SumRow("Summe Rechnungen", vm.costsSumCents)
                    SumRow("Erstattung", -vm.reimbursedCents)
                    SumRow("Eigenanteil", vm.costsSumCents - vm.reimbursedCents, strong = true)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberInput(f.reimbursed, { vm.update { copy(reimbursed = it) } }, "Erstattet", Modifier.weight(1f), suffix = "€")
            DateInput(f.reimbursedOn, { vm.update { copy(reimbursedOn = it) } }, "Erstattet am", Modifier.weight(1f), optional = true)
        }

        SectionTitle("Notiz")
        TextInput(f.note, { vm.update { copy(note = it) } }, "Notiz", singleLine = false)

        Text(
            "Fotos vom Schaden, Gutachten und Schriftverkehr:",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        AttachmentSection(vm.attachments, onOpenAttachment)
        Text(" ")
    }
}

@Composable
private fun SumRow(label: String, cents: Long, strong: Boolean = false) {
    val style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Text(label, style = style, modifier = Modifier.weight(1f))
        Text(Formats.euro(cents), style = style)
    }
}
