package de.blechakte.ui.entries

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import de.blechakte.data.BlechakteRepository
import de.blechakte.data.db.AccidentEntity
import de.blechakte.data.db.CostEntryEntity
import de.blechakte.data.db.CostLineItemEntity
import de.blechakte.data.db.newId
import de.blechakte.data.files.AttachmentStore
import de.blechakte.data.ocr.TextRecognizer
import de.blechakte.domain.ocr.Invoice
import de.blechakte.domain.ocr.InvoiceParser
import de.blechakte.domain.CostCategory
import de.blechakte.domain.Execution
import de.blechakte.domain.Formats
import de.blechakte.ui.CostEditRoute
import de.blechakte.ui.common.ConfirmDialog
import de.blechakte.ui.common.DateInput
import de.blechakte.ui.common.Dropdown
import de.blechakte.ui.common.FormBaseline
import de.blechakte.ui.common.NumberInput
import de.blechakte.ui.common.SectionTitle
import de.blechakte.ui.common.Suggestions
import de.blechakte.ui.common.TextInput
import de.blechakte.ui.common.appViewModel
import de.blechakte.ui.common.rememberLeaveGuard
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToLong

data class LineItemForm(
    val id: String = newId(),
    val description: String = "",
    val partNumber: String = "",
    val quantity: String = "1",
    val total: String = "",
)

data class CostForm(
    val date: LocalDate = LocalDate.now(),
    val category: CostCategory = CostCategory.SERVICE,
    val provider: String = "",
    val execution: Execution? = null,
    /** Zugeordneter Unfall; die Kosten zählen dann zur Gruppe „Unfall“. */
    val accidentId: String? = null,
    val odometer: String = "",
    val total: String = "",
    val vat: String = "",
    val note: String = "",
    val items: List<LineItemForm> = emptyList(),
    val showErrors: Boolean = false,
) {
    val itemsSumCents: Long get() = items.sumOf { Formats.parseCents(it.total) ?: 0L }
    val totalError: String? get() = if (showErrors && (Formats.parseCents(total) ?: 0L) <= 0L) "Bitte Betrag angeben" else null
}

class CostEditViewModel(
    private val repository: BlechakteRepository,
    store: AttachmentStore,
    recognizer: TextRecognizer,
    handle: SavedStateHandle,
) : ViewModel() {
    private val route = handle.toRoute<CostEditRoute>()
    val isNew = route.entryId == null
    private var original: CostEntryEntity? = null

    var form by mutableStateOf(CostForm())
        private set
    private val baseline = FormBaseline<CostForm> { it.copy(showErrors = false) }
    val hasChanges: Boolean get() = baseline.differs(form) || attachments.hasChanges
    var knownProviders by mutableStateOf<List<String>>(emptyList())
        private set
    /** Unfälle des Fahrzeugs, denen die Rechnung zugeordnet werden kann. */
    var accidents by mutableStateOf<List<AccidentEntity>>(emptyList())
        private set
    val attachments: AttachmentDraft = AttachmentDraft(store, viewModelScope, recognizer) { rows ->
        val invoice = InvoiceParser.parse(rows)
        attachments.suggestion = OcrSuggestion(invoice.fields()) { keys -> apply(invoice.only(keys)) }
    }

    init {
        // Aus einem Unfall heraus angelegt: Zuordnung und die übliche Einordnung vorbelegen.
        if (route.entryId == null && route.accidentId != null) {
            form = CostForm(accidentId = route.accidentId, category = CostCategory.REPAIR, execution = Execution.WORKSHOP)
        }
        viewModelScope.launch {
            knownProviders = repository.knownProviders()
            accidents = repository.accidentsOf(route.vehicleId)
            val entry = route.entryId?.let { repository.getCost(it) }
            if (entry != null) {
                original = entry
                attachments.existing = repository.attachmentsOf(entry.id)
                form = CostForm(
                    date = entry.date,
                    category = entry.category,
                    provider = entry.provider,
                    execution = entry.execution,
                    accidentId = entry.accidentId,
                    odometer = entry.odometerKm?.toString().orEmpty(),
                    total = Formats.centsPlain(entry.totalCents),
                    vat = entry.vatCents?.let(Formats::centsPlain).orEmpty(),
                    note = entry.note,
                    items = repository.lineItems(entry.id).map {
                        LineItemForm(
                            id = it.id,
                            description = it.description,
                            partNumber = it.partNumber,
                            quantity = Formats.decimal(it.quantity, if (it.quantity % 1.0 == 0.0) 0 else 2),
                            total = Formats.centsPlain(it.totalCents),
                        )
                    },
                )
            }
            baseline.set(form)
        }
    }

    fun update(change: CostForm.() -> CostForm) {
        form = form.change()
    }

    /** Übernimmt die aus der Rechnung gelesenen Werte; schon eingetragene Positionen bleiben erhalten. */
    private fun apply(r: Invoice) = update {
        copy(
            date = r.date ?: date,
            provider = r.vendor ?: provider,
            category = r.category ?: category,
            execution = r.execution ?: execution,
            odometer = r.odometerKm?.toString() ?: odometer,
            total = r.grossCents?.let(Formats::centsPlain) ?: total,
            vat = r.vatCents?.let(Formats::centsPlain) ?: vat,
            note = if (note.isBlank() && r.invoiceNumber != null) "Rechnung Nr. ${r.invoiceNumber}" else note,
            items = if (items.isNotEmpty()) items else r.items.map {
                LineItemForm(
                    description = it.description,
                    partNumber = it.partNumber,
                    quantity = Formats.decimal(it.quantity, if (it.quantity % 1.0 == 0.0) 0 else 2),
                    total = Formats.centsPlain(it.totalCents),
                )
            },
        )
    }

    fun setCategory(category: CostCategory) = update {
        // Teile kauft man meist selbst, Service/Reparatur macht meist die Werkstatt – nur ein Vorschlag.
        val suggested = when (category) {
            CostCategory.PARTS -> Execution.DIY
            CostCategory.SERVICE, CostCategory.REPAIR -> Execution.WORKSHOP
            else -> execution
        }
        copy(category = category, execution = execution ?: suggested)
    }

    fun updateItem(id: String, change: LineItemForm.() -> LineItemForm) = update {
        copy(items = items.map { if (it.id == id) it.change() else it })
    }

    fun addItem() = update { copy(items = items + LineItemForm()) }
    fun removeItem(id: String) = update { copy(items = items.filterNot { it.id == id }) }
    fun takeItemsSum() = update { copy(total = Formats.centsPlain(itemsSumCents)) }

    fun save(onDone: () -> Unit) {
        val f = form.copy(showErrors = true)
        form = f
        if (f.totalError != null) return
        val base = original ?: CostEntryEntity(vehicleId = route.vehicleId, date = f.date, category = f.category, totalCents = 0)
        val entry = base.copy(
            date = f.date,
            category = f.category,
            provider = f.provider.trim(),
            execution = f.execution,
            accidentId = f.accidentId,
            odometerKm = Formats.parseInt(f.odometer),
            totalCents = Formats.parseCents(f.total)!!,
            vatCents = Formats.parseCents(f.vat),
            note = f.note.trim(),
        )
        val items = f.items
            .filter { it.description.isNotBlank() || it.total.isNotBlank() }
            .mapIndexed { index, item ->
                val qty = Formats.parseDecimal(item.quantity)?.takeIf { it > 0 } ?: 1.0
                val total = Formats.parseCents(item.total) ?: 0L
                CostLineItemEntity(
                    id = item.id,
                    costEntryId = entry.id,
                    position = index,
                    description = item.description.trim(),
                    partNumber = item.partNumber.trim(),
                    quantity = qty,
                    unitPriceCents = (total / qty).roundToLong(),
                    totalCents = total,
                )
            }
        viewModelScope.launch {
            repository.saveCost(entry, items, attachments.staged, attachments.removed)
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = original?.id ?: return
        viewModelScope.launch {
            repository.deleteCost(id)
            onDone()
        }
    }

    override fun onCleared() {
        attachments.discardStaged()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CostEditScreen(onBack: () -> Unit, onOpenAttachment: (String) -> Unit) {
    val vm = appViewModel { c, h -> CostEditViewModel(c.repository, c.attachmentStore, c.textRecognizer, h) }
    val f = vm.form
    var confirmDelete by remember { mutableStateOf(false) }
    val leave = rememberLeaveGuard(vm.hasChanges, onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (vm.isNew) "Kosten erfassen" else "Kosten bearbeiten") },
                navigationIcon = { IconButton(onClick = leave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") } },
                actions = {
                    if (!vm.isNew) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Löschen") }
                    TextButton(onClick = { vm.save(onBack) }, enabled = !vm.attachments.busy) { Text("Speichern") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AttachmentSection(vm.attachments, onOpenAttachment)
            SectionTitle("Rechnung")
            DateInput(f.date, { d -> d?.let { vm.update { copy(date = it) } } }, "Datum")
            Dropdown(f.category, CostCategory.entries, "Kategorie", { it.label }, vm::setCategory)
            TextInput(f.provider, { vm.update { copy(provider = it) } }, "Anbieter / Werkstatt / Shop")
            Suggestions(f.provider, vm.knownProviders) { vm.update { copy(provider = it) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Ausführung:", style = MaterialTheme.typography.bodyMedium)
                Execution.entries.forEach { e ->
                    FilterChip(
                        selected = f.execution == e,
                        onClick = { vm.update { copy(execution = if (execution == e) null else e) } },
                        label = { Text(e.label) },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberInput(f.total, { vm.update { copy(total = it) } }, "Gesamt (brutto)", Modifier.weight(1f), suffix = "€", error = f.totalError)
                NumberInput(f.vat, { vm.update { copy(vat = it) } }, "davon MwSt.", Modifier.weight(1f), suffix = "€")
            }
            NumberInput(f.odometer, { vm.update { copy(odometer = it) } }, "km-Stand (optional)", suffix = "km", decimal = false)
            if (vm.accidents.isNotEmpty()) {
                Dropdown(
                    value = vm.accidents.find { it.id == f.accidentId },
                    options = listOf<AccidentEntity?>(null) + vm.accidents,
                    label = "Gehört zu Unfall",
                    optionLabel = { a ->
                        a?.let { listOf(Formats.date(it.date), it.location).filter { s -> s.isNotBlank() }.joinToString(" · ") } ?: "Kein Unfall"
                    },
                    onSelect = { a -> vm.update { copy(accidentId = a?.id) } },
                )
            }

            SectionTitle("Positionen (optional)")
            f.items.forEachIndexed { index, item ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Position ${index + 1}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                            IconButton(onClick = { vm.removeItem(item.id) }) { Icon(Icons.Default.RemoveCircleOutline, "Position entfernen") }
                        }
                        TextInput(item.description, { vm.updateItem(item.id) { copy(description = it) } }, "Artikel / Leistung")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextInput(item.partNumber, { vm.updateItem(item.id) { copy(partNumber = it) } }, "Teilenr.", Modifier.weight(1.4f))
                            NumberInput(item.quantity, { vm.updateItem(item.id) { copy(quantity = it) } }, "Menge", Modifier.weight(0.8f))
                            NumberInput(item.total, { vm.updateItem(item.id) { copy(total = it) } }, "Summe", Modifier.weight(1f), suffix = "€")
                        }
                    }
                }
            }
            TextButton(onClick = vm::addItem) {
                Icon(Icons.Default.Add, null)
                Text(" Position hinzufügen")
            }
            if (f.items.isNotEmpty()) {
                val sum = f.itemsSumCents
                val total = Formats.parseCents(f.total)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Summe Positionen: ${Formats.euro(sum)}" +
                            if (total != null && total != sum) " – weicht vom Gesamtbetrag ab" else "",
                        color = if (total != null && total != sum) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (total != sum) TextButton(onClick = vm::takeItemsSum) { Text("Als Gesamt übernehmen") }
                }
            }

            SectionTitle("Notiz")
            TextInput(f.note, { vm.update { copy(note = it) } }, "Notiz", singleLine = false)

            Text(" ")
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Kosten löschen?",
            text = "Der Eintrag, seine Positionen und Belege werden gelöscht.",
            confirmLabel = "Löschen",
            onConfirm = { vm.delete(onBack) },
            onDismiss = { confirmDelete = false },
        )
    }
}
