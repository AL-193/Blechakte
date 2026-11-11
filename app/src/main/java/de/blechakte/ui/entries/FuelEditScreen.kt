package de.blechakte.ui.entries

import androidx.compose.foundation.layout.Arrangement
import de.blechakte.data.location.LocationService
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import de.blechakte.data.BlechakteRepository
import de.blechakte.data.db.FuelEntryEntity
import de.blechakte.data.db.VehicleEntity
import de.blechakte.data.files.AttachmentStore
import de.blechakte.data.ocr.TextRecognizer
import de.blechakte.domain.ocr.FuelReceipt
import de.blechakte.domain.ocr.FuelReceiptParser
import de.blechakte.domain.EnergyUnit
import de.blechakte.domain.Formats
import de.blechakte.domain.FuelCards
import de.blechakte.domain.PaymentMethod
import de.blechakte.ui.FuelEditRoute
import de.blechakte.ui.common.AddressLocator
import de.blechakte.ui.common.ConfirmDialog
import de.blechakte.ui.common.LocationAddressField
import de.blechakte.ui.common.DateInput
import de.blechakte.ui.common.Dropdown
import de.blechakte.ui.common.NumberInput
import de.blechakte.ui.common.SectionTitle
import de.blechakte.ui.common.SwitchRow
import de.blechakte.ui.common.TextInput
import de.blechakte.ui.common.appViewModel
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToLong

data class FuelForm(
    val date: LocalDate = LocalDate.now(),
    val unit: EnergyUnit = EnergyUnit.LITER,
    val odometer: String = "",
    val useTrip: Boolean = false,
    val trip: String = "",
    val quantity: String = "",
    val price: String = "",
    val total: String = "",
    /** Gesamtbetrag selbst eingegeben: dann nicht mehr automatisch aus Menge × Preis berechnen. */
    val totalManual: Boolean = false,
    val fullTank: Boolean = true,
    val missedPrevious: Boolean = false,
    val station: String = "",
    val address: String = "",
    val payment: PaymentMethod = PaymentMethod.DEBIT_CARD,
    val fuelCard: String = "",
    /** „Sonstiges“ gewählt: Kartenname wird frei eingetippt. */
    val customCard: Boolean = false,
    val excludeFromCosts: Boolean = false,
    val note: String = "",
    val showErrors: Boolean = false,
) {
    fun recalculated(): FuelForm {
        if (totalManual) return this
        val q = Formats.parseDecimal(quantity)
        val p = Formats.parseDecimal(price)
        return if (q != null && p != null) copy(total = Formats.centsPlain((q * p * 100).roundToLong())) else this
    }
}

class FuelEditViewModel(
    private val repository: BlechakteRepository,
    store: AttachmentStore,
    location: LocationService,
    recognizer: TextRecognizer,
    handle: SavedStateHandle,
) : ViewModel() {
    private val route = handle.toRoute<FuelEditRoute>()

    val addressLocator = AddressLocator(location, viewModelScope)
    val isNew = route.entryId == null
    private var original: FuelEntryEntity? = null

    var vehicle by mutableStateOf<VehicleEntity?>(null)
        private set
    var form by mutableStateOf(FuelForm())
        private set
    /** Letzter bekannter km-Stand für Strecken-Eingabe und Plausibilitätsprüfung. */
    var previousOdometer by mutableStateOf<Int?>(null)
        private set
    var knownCards by mutableStateOf<List<String>>(emptyList())
        private set
    val attachments: AttachmentDraft = AttachmentDraft(store, viewModelScope, recognizer) { rows ->
        val receipt = FuelReceiptParser.parse(rows)
        attachments.suggestion = OcrSuggestion(receipt.fields()) { apply(receipt) }
    }

    init {
        viewModelScope.launch {
            val v = repository.getVehicle(route.vehicleId)
            vehicle = v
            knownCards = repository.knownFuelCards()
            val entry = route.entryId?.let { repository.getFuel(it) }
            if (entry != null) {
                original = entry
                attachments.existing = repository.attachmentsOf(entry.id)
                form = FuelForm(
                    date = entry.date,
                    unit = entry.unit,
                    odometer = entry.odometerKm.toString(),
                    quantity = Formats.decimal(entry.quantity, 2),
                    price = entry.unitPriceMilli?.let(Formats::milliPlain).orEmpty(),
                    total = Formats.centsPlain(entry.totalCents),
                    totalManual = true,
                    fullTank = entry.fullTank,
                    missedPrevious = entry.missedPrevious,
                    station = entry.stationName,
                    address = entry.stationAddress,
                    payment = entry.paymentMethod,
                    fuelCard = entry.fuelCard,
                    excludeFromCosts = entry.excludeFromCosts,
                    note = entry.note,
                )
            } else {
                val last = repository.latestFuel(route.vehicleId)
                previousOdometer = last?.odometerKm ?: v?.purchaseOdometerKm
                // Zahlart der letzten Tankung und die zuletzt genutzte Tankkarte des Fahrzeugs vorbelegen.
                val lastCard = repository.lastFuelCard(route.vehicleId)
                form = FuelForm(
                    unit = v?.fuelType?.units?.first() ?: EnergyUnit.LITER,
                    payment = last?.paymentMethod ?: PaymentMethod.DEBIT_CARD,
                    fuelCard = lastCard.orEmpty(),
                    excludeFromCosts = lastCard?.let { repository.lastExcludeForCard(it) } ?: false,
                )
            }
        }
    }

    fun update(change: FuelForm.() -> FuelForm) {
        form = form.change()
    }

    /** Übernimmt die aus dem Beleg gelesenen Werte; nicht erkannte Felder bleiben, wie sie sind. */
    private fun apply(r: FuelReceipt) {
        val units = vehicle?.fuelType?.units ?: listOf(EnergyUnit.LITER)
        update {
            copy(
                date = r.date ?: date,
                unit = r.unit?.takeIf { it in units } ?: unit,
                odometer = r.odometerKm?.toString() ?: odometer,
                useTrip = if (r.odometerKm != null) false else useTrip,
                quantity = r.quantity?.let { Formats.decimal(it, 2) } ?: quantity,
                price = r.unitPriceMilli?.let(Formats::milliPlain) ?: price,
                total = r.totalCents?.let(Formats::centsPlain) ?: total,
                totalManual = if (r.totalCents != null) true else totalManual,
                station = r.station ?: station,
                address = r.address ?: address,
                payment = r.payment ?: payment,
                note = if (note.isBlank() && r.fuelLabel != null) r.fuelLabel else note,
            ).recalculated()
        }
        r.fuelCard?.let { card ->
            update { copy(customCard = cardOptions.none { it.equals(card, ignoreCase = true) }) }
            setFuelCard(cardOptions.firstOrNull { it.equals(card, ignoreCase = true) } ?: card)
        }
    }

    fun setQuantity(v: String) = update { copy(quantity = v).recalculated() }
    fun setPrice(v: String) = update { copy(price = v).recalculated() }
    fun setTotal(v: String) = update { copy(total = v, totalManual = v.isNotBlank()) }

    val cardOptions: List<String> get() = FuelCards.options(knownCards)

    fun chooseFuelCard(option: String) {
        if (option == FuelCards.OTHER) {
            update { copy(customCard = true, fuelCard = "") }
        } else {
            update { copy(customCard = false) }
            setFuelCard(option)
        }
    }

    fun fuelCardError(f: FuelForm = form): String? = when {
        !f.showErrors || f.payment != PaymentMethod.FUEL_CARD || f.fuelCard.isNotBlank() -> null
        f.customCard -> "Bitte Namen der Karte angeben"
        else -> "Bitte Tankkarte wählen"
    }

    fun setFuelCard(card: String) {
        update { copy(fuelCard = card) }
        viewModelScope.launch {
            repository.lastExcludeForCard(card)?.let { exclude -> update { copy(excludeFromCosts = exclude) } }
        }
    }

    fun odometerKm(f: FuelForm = form): Int? =
        if (f.useTrip) Formats.parseInt(f.trip)?.let { trip -> previousOdometer?.plus(trip) } else Formats.parseInt(f.odometer)

    fun odometerError(f: FuelForm = form): String? {
        if (!f.showErrors) return null
        val odo = odometerKm(f) ?: return if (f.useTrip) "Bitte gefahrene km angeben" else "Bitte km-Stand angeben"
        return if (odo <= 0) "Ungültiger km-Stand" else null
    }

    fun odometerHint(f: FuelForm = form): String? {
        val prev = previousOdometer ?: return null
        val odo = odometerKm(f)
        return when {
            f.useTrip && odo != null -> "Neuer km-Stand: ${Formats.km(odo)}"
            !f.useTrip && odo != null && odo < prev -> "Kleiner als der letzte km-Stand (${Formats.km(prev)})"
            !f.useTrip && odo != null -> "Seit letzter Tankung: ${Formats.km(odo - prev)}"
            else -> "Letzter km-Stand: ${Formats.km(prev)}"
        }
    }

    fun quantityError(f: FuelForm = form): String? =
        if (f.showErrors && (Formats.parseDecimal(f.quantity) ?: 0.0) <= 0.0) "Bitte Menge angeben" else null

    fun totalError(f: FuelForm = form): String? {
        if (!f.showErrors) return null
        val total = Formats.parseCents(f.total)
        val computable = Formats.parseDecimal(f.quantity) != null && Formats.parseDecimal(f.price) != null
        return if ((total == null || total <= 0) && !computable) "Bitte Betrag oder Preis angeben" else null
    }

    fun save(onDone: () -> Unit) {
        val f = form.copy(showErrors = true)
        form = f
        if (odometerError(f) != null || quantityError(f) != null || totalError(f) != null || fuelCardError(f) != null) return
        val quantity = Formats.parseDecimal(f.quantity)!!
        val priceMilli = Formats.parseMilli(f.price)
        val totalCents = Formats.parseCents(f.total)?.takeIf { it > 0 }
            ?: (quantity * priceMilli!! / 10.0).roundToLong()
        val unitPrice = priceMilli ?: (totalCents * 10.0 / quantity).roundToLong()
        val isFuelCard = f.payment == PaymentMethod.FUEL_CARD
        val base = original ?: FuelEntryEntity(
            vehicleId = route.vehicleId, date = f.date, odometerKm = 0, unit = f.unit, quantity = 0.0, totalCents = 0,
        )
        val entry = base.copy(
            date = f.date,
            odometerKm = odometerKm(f)!!,
            unit = f.unit,
            quantity = quantity,
            unitPriceMilli = unitPrice,
            totalCents = totalCents,
            fullTank = f.fullTank,
            missedPrevious = f.missedPrevious,
            stationName = f.station.trim(),
            stationAddress = f.address.trim(),
            paymentMethod = f.payment,
            fuelCard = if (isFuelCard) f.fuelCard.trim() else "",
            excludeFromCosts = isFuelCard && f.excludeFromCosts,
            note = f.note.trim(),
        )
        viewModelScope.launch {
            repository.saveFuel(entry, attachments.staged, attachments.removed)
            onDone()
        }
    }

    fun delete(onDone: () -> Unit) {
        val id = original?.id ?: return
        viewModelScope.launch {
            repository.deleteFuel(id)
            onDone()
        }
    }

    override fun onCleared() {
        attachments.discardStaged()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FuelEditScreen(onBack: () -> Unit, onOpenAttachment: (String) -> Unit) {
    val vm = appViewModel { c, h -> FuelEditViewModel(c.repository, c.attachmentStore, c.locationService, c.textRecognizer, h) }
    val f = vm.form
    val units = vm.vehicle?.fuelType?.units ?: listOf(EnergyUnit.LITER)
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (vm.isNew) "Tankung erfassen" else "Tankung bearbeiten") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") } },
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
            SectionTitle("Tankung")
            if (units.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    units.forEach { u ->
                        FilterChip(
                            selected = f.unit == u,
                            onClick = { vm.update { copy(unit = u) } },
                            label = { Text(if (u == EnergyUnit.LITER) "Tanken (l)" else "Laden (kWh)") },
                        )
                    }
                }
            }
            DateInput(f.date, { d -> d?.let { vm.update { copy(date = it) } } }, "Datum")

            if (vm.isNew && vm.previousOdometer != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !f.useTrip, onClick = { vm.update { copy(useTrip = false) } }, label = { Text("km-Stand") })
                    FilterChip(selected = f.useTrip, onClick = { vm.update { copy(useTrip = true) } }, label = { Text("Gefahrene km") })
                }
            }
            if (f.useTrip) {
                NumberInput(f.trip, { vm.update { copy(trip = it) } }, "Gefahrene km seit letzter Tankung", suffix = "km",
                    decimal = false, error = vm.odometerError(f), supporting = vm.odometerHint(f))
            } else {
                NumberInput(f.odometer, { vm.update { copy(odometer = it) } }, "km-Stand", suffix = "km",
                    decimal = false, error = vm.odometerError(f), supporting = vm.odometerHint(f))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberInput(f.quantity, vm::setQuantity, "Menge", Modifier.weight(1f), suffix = f.unit.label, error = vm.quantityError(f))
                NumberInput(f.price, vm::setPrice, "Preis", Modifier.weight(1f), suffix = "€/${f.unit.label}")
            }
            NumberInput(
                f.total, vm::setTotal, "Gesamt", suffix = "€", error = vm.totalError(f),
                supporting = if (!f.totalManual) "Wird aus Menge × Preis berechnet" else null,
            )
            SwitchRow(
                if (f.unit == EnergyUnit.KWH) "Voll geladen" else "Volltankung",
                f.fullTank, { vm.update { copy(fullTank = it) } },
                supporting = "Nur Volltankungen ergeben einen exakten Verbrauch",
            )
            SwitchRow(
                "Vorherige Tankung nicht erfasst", f.missedPrevious, { vm.update { copy(missedPrevious = it) } },
                supporting = "Der Abschnitt davor wird beim Verbrauch nicht gewertet",
            )

            SectionTitle(if (f.unit == EnergyUnit.KWH) "Ladepunkt" else "Tankstelle")
            TextInput(f.station, { vm.update { copy(station = it) } }, "Name, z. B. Aral")
            LocationAddressField(f.address, { vm.update { copy(address = it) } }, "Adresse", vm.addressLocator)

            SectionTitle("Bezahlung")
            Dropdown(f.payment, PaymentMethod.entries, "Zahlart", { it.label }, { vm.update { copy(payment = it) } })
            if (f.payment == PaymentMethod.FUEL_CARD) {
                Dropdown(
                    value = if (f.customCard) FuelCards.OTHER else f.fuelCard,
                    options = vm.cardOptions,
                    label = "Karte",
                    optionLabel = { it.ifBlank { "Bitte wählen" } },
                    onSelect = vm::chooseFuelCard,
                )
                if (f.customCard) {
                    TextInput(f.fuelCard, vm::setFuelCard, "Name der Karte", error = vm.fuelCardError(f))
                } else {
                    vm.fuelCardError(f)?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
                SwitchRow(
                    "Aus Kostenrechnung ausschließen", f.excludeFromCosts, { vm.update { copy(excludeFromCosts = it) } },
                    supporting = "Zählt für Verbrauch und km-Stand, aber nicht für die Kosten",
                )
            }

            SectionTitle("Notiz")
            TextInput(f.note, { vm.update { copy(note = it) } }, "Notiz", singleLine = false)

            Text(" ", style = MaterialTheme.typography.bodySmall)
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Tankung löschen?",
            text = "Die Tankung und ihre Belege werden gelöscht.",
            confirmLabel = "Löschen",
            onConfirm = { vm.delete(onBack) },
            onDismiss = { confirmDelete = false },
        )
    }
}
