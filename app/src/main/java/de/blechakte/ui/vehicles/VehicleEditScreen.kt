package de.blechakte.ui.vehicles

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import de.blechakte.data.BlechakteRepository
import de.blechakte.data.db.VehicleEntity
import de.blechakte.domain.Formats
import de.blechakte.domain.FuelType
import de.blechakte.domain.EnergyUnit
import de.blechakte.ui.VehicleEditRoute
import de.blechakte.ui.common.ConfirmDialog
import de.blechakte.ui.common.DateInput
import de.blechakte.ui.common.Dropdown
import de.blechakte.ui.common.FormBaseline
import de.blechakte.ui.common.NumberInput
import de.blechakte.ui.common.SectionTitle
import de.blechakte.ui.common.SwitchRow
import de.blechakte.ui.common.TextInput
import de.blechakte.ui.common.appViewModel
import de.blechakte.ui.common.rememberLeaveGuard
import kotlinx.coroutines.launch
import java.time.LocalDate

data class VehicleForm(
    val nickname: String = "",
    val licensePlate: String = "",
    val vin: String = "",
    val make: String = "",
    val model: String = "",
    val modelYear: String = "",
    val firstRegistration: LocalDate? = null,
    val fuelType: FuelType = FuelType.PETROL,
    val tankCapacity: String = "",
    val batteryCapacity: String = "",
    val towsTrailer: Boolean = false,
    val purchaseDate: LocalDate? = null,
    val purchaseOdometer: String = "",
    val purchasePrice: String = "",
    val showErrors: Boolean = false,
) {
    val nicknameError: String? get() = if (showErrors && nickname.isBlank()) "Bitte einen Namen angeben" else null
    val vinError: String? get() = if (vin.isNotBlank() && vin.trim().length != 17) "Die FIN hat 17 Zeichen" else null
}

class VehicleEditViewModel(private val repository: BlechakteRepository, handle: SavedStateHandle) : ViewModel() {
    private val vehicleId = handle.toRoute<VehicleEditRoute>().vehicleId
    val isNew = vehicleId == null
    private var original: VehicleEntity? = null

    var form by mutableStateOf(VehicleForm())
        private set
    private val baseline = FormBaseline<VehicleForm> { it.copy(showErrors = false) }
    val hasChanges: Boolean get() = baseline.differs(form)

    init {
        if (vehicleId != null) {
            viewModelScope.launch {
                repository.getVehicle(vehicleId)?.let { v ->
                    original = v
                    form = VehicleForm(
                        nickname = v.nickname,
                        licensePlate = v.licensePlate,
                        vin = v.vin,
                        make = v.make,
                        model = v.model,
                        modelYear = v.modelYear?.toString().orEmpty(),
                        firstRegistration = v.firstRegistration,
                        fuelType = v.fuelType,
                        tankCapacity = v.tankCapacityLiters?.let { Formats.decimal(it, 0) }.orEmpty(),
                        batteryCapacity = v.batteryCapacityKwh?.let { Formats.decimal(it, 1) }.orEmpty(),
                        towsTrailer = v.towsTrailer,
                        purchaseDate = v.purchaseDate,
                        purchaseOdometer = v.purchaseOdometerKm?.toString().orEmpty(),
                        purchasePrice = v.purchasePriceCents?.let(Formats::centsPlain).orEmpty(),
                    )
                }
                baseline.set(form)
            }
        } else {
            baseline.set(form)
        }
    }

    fun update(change: VehicleForm.() -> VehicleForm) {
        form = form.change()
    }

    /** Speichert und liefert die Fahrzeug-ID, oder null bei Eingabefehlern. */
    fun save(onSaved: (String) -> Unit) {
        val f = form.copy(showErrors = true)
        form = f
        if (f.nicknameError != null || f.vinError != null) return
        val usesFuel = EnergyUnit.LITER in f.fuelType.units
        val usesPower = EnergyUnit.KWH in f.fuelType.units
        val base = original ?: VehicleEntity(nickname = f.nickname, fuelType = f.fuelType)
        val vehicle = base.copy(
            nickname = f.nickname.trim(),
            licensePlate = f.licensePlate.trim().uppercase(),
            vin = f.vin.trim().uppercase(),
            make = f.make.trim(),
            model = f.model.trim(),
            modelYear = f.modelYear.trim().toIntOrNull(),
            firstRegistration = f.firstRegistration,
            fuelType = f.fuelType,
            tankCapacityLiters = if (usesFuel) Formats.parseDecimal(f.tankCapacity) else null,
            batteryCapacityKwh = if (usesPower) Formats.parseDecimal(f.batteryCapacity) else null,
            towsTrailer = f.towsTrailer,
            purchaseDate = f.purchaseDate,
            purchaseOdometerKm = Formats.parseInt(f.purchaseOdometer),
            purchasePriceCents = Formats.parseCents(f.purchasePrice),
        )
        viewModelScope.launch {
            repository.saveVehicle(vehicle)
            onSaved(vehicle.id)
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val id = vehicleId ?: return
        viewModelScope.launch {
            repository.deleteVehicle(id)
            onDeleted()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleEditScreen(onBack: () -> Unit, onSaved: (String) -> Unit, onDeleted: () -> Unit) {
    val vm = appViewModel { c, h -> VehicleEditViewModel(c.repository, h) }
    val f = vm.form
    var confirmDelete by remember { mutableStateOf(false) }
    val leave = rememberLeaveGuard(vm.hasChanges, onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (vm.isNew) "Neues Fahrzeug" else "Fahrzeug bearbeiten") },
                navigationIcon = { IconButton(onClick = leave) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") } },
                actions = {
                    if (!vm.isNew) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Löschen") }
                    TextButton(onClick = { vm.save(onSaved) }) { Text("Speichern") }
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
            TextInput(f.nickname, { vm.update { copy(nickname = it) } }, "Spitzname *", error = f.nicknameError)
            Dropdown(f.fuelType, FuelType.entries, "Antrieb *", { it.label }, { vm.update { copy(fuelType = it) } })
            TextInput(
                f.licensePlate, { vm.update { copy(licensePlate = it) } }, "Kennzeichen",
                capitalization = KeyboardCapitalization.Characters,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextInput(f.make, { vm.update { copy(make = it) } }, "Hersteller", Modifier.weight(1f))
                TextInput(f.model, { vm.update { copy(model = it) } }, "Modell", Modifier.weight(1f))
            }
            TextInput(
                f.vin, { vm.update { copy(vin = it) } }, "Fahrgestellnummer (FIN)",
                capitalization = KeyboardCapitalization.Characters, error = f.vinError,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberInput(f.modelYear, { vm.update { copy(modelYear = it) } }, "Baujahr", Modifier.weight(1f), decimal = false)
                DateInput(f.firstRegistration, { vm.update { copy(firstRegistration = it) } }, "Erstzulassung", Modifier.weight(1f), optional = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (EnergyUnit.LITER in f.fuelType.units) {
                    NumberInput(f.tankCapacity, { vm.update { copy(tankCapacity = it) } }, "Tankvolumen", Modifier.weight(1f), suffix = "l")
                }
                if (EnergyUnit.KWH in f.fuelType.units) {
                    NumberInput(f.batteryCapacity, { vm.update { copy(batteryCapacity = it) } }, "Akku", Modifier.weight(1f), suffix = "kWh")
                }
            }
            SwitchRow(
                "Fährt mit Anhänger", f.towsTrailer, { vm.update { copy(towsTrailer = it) } },
                supporting = "Zeigt beim Tanken die Auswahl „Mit Anhänger gefahren“",
            )

            SectionTitle("Kauf (optional)")
            DateInput(f.purchaseDate, { vm.update { copy(purchaseDate = it) } }, "Kaufdatum", optional = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberInput(f.purchaseOdometer, { vm.update { copy(purchaseOdometer = it) } }, "km-Stand", Modifier.weight(1f), suffix = "km", decimal = false)
                NumberInput(f.purchasePrice, { vm.update { copy(purchasePrice = it) } }, "Kaufpreis", Modifier.weight(1f), suffix = "€")
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Fahrzeug löschen?",
            text = "Das Fahrzeug wird mit allen Tankungen, Kosten und Belegen gelöscht.",
            confirmLabel = "Löschen",
            onConfirm = { vm.delete(onDeleted) },
            onDismiss = { confirmDelete = false },
        )
    }
}
