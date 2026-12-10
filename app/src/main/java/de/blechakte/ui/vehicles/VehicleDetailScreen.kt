package de.blechakte.ui.vehicles

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.CarCrash
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EvStation
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import de.blechakte.data.db.ReminderEntity
import de.blechakte.data.reminders.ReminderNotifier
import de.blechakte.domain.ReminderLogic
import de.blechakte.ui.reminders.RemindersTab
import kotlinx.coroutines.launch
import java.time.LocalDate
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import de.blechakte.data.BlechakteRepository
import de.blechakte.data.db.VehicleEntity
import de.blechakte.domain.CostGroup
import de.blechakte.domain.EnergyUnit
import de.blechakte.domain.EntryKind
import de.blechakte.domain.Formats
import de.blechakte.domain.LedgerEntry
import de.blechakte.domain.Statistics
import de.blechakte.domain.TrailerUse
import de.blechakte.ui.VehicleDetailRoute
import de.blechakte.ui.common.LabeledFab
import de.blechakte.ui.common.appViewModel
import de.blechakte.ui.stats.StatsTab
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.YearMonth

data class VehicleDetailState(
    val vehicle: VehicleEntity?,
    val entries: List<LedgerEntry>,
    val consumptionByEntry: Map<String, Double>,
    /** Gefahrene km seit der vorigen Tankung, je Tankung. */
    val distanceByEntry: Map<String, Int> = emptyMap(),
    val reminders: List<ReminderEntity>,
    /** Höchster bekannter km-Stand, für Termine nach Laufleistung. */
    val currentKm: Int?,
)

class VehicleDetailViewModel(
    private val repository: BlechakteRepository,
    private val notifier: ReminderNotifier,
    handle: SavedStateHandle,
) : ViewModel() {
    private val route = handle.toRoute<VehicleDetailRoute>()
    val vehicleId = route.vehicleId
    val initialTab = route.tab

    var message by mutableStateOf<String?>(null)

    fun canNotify() = notifier.canNotify()

    fun checkReminders() {
        viewModelScope.launch { notifier.check() }
    }

    fun completeReminder(id: String) {
        viewModelScope.launch {
            val next = repository.completeReminder(id)
            notifier.cancel(id)
            message = when {
                next == null -> "Termin erledigt"
                else -> "Erledigt. Nächster Termin: " + ReminderLogic.dueText(next.dueDate, next.dueOdometerKm, LocalDate.now(), null)
            }
        }
    }

    fun reopenReminder(id: String) {
        viewModelScope.launch { repository.reopenReminder(id) }
    }

    val state: StateFlow<VehicleDetailState?> = combine(
        repository.vehicle(vehicleId),
        repository.ledger(vehicleId),
        repository.reminders(vehicleId),
    ) { vehicle, entries, reminders ->
        VehicleDetailState(
            reminders = reminders,
            currentKm = (entries.mapNotNull { it.odometerKm } + listOfNotNull(vehicle?.purchaseOdometerKm)).maxOrNull(),
            vehicle = vehicle,
            entries = entries.sortedWith(compareByDescending<LedgerEntry> { it.date }.thenByDescending { it.odometerKm ?: 0 }),
            consumptionByEntry = Statistics.consumptionByEntry(entries),
            distanceByEntry = Statistics.distanceByEntry(entries),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleDetailScreen(
    onBack: () -> Unit,
    onEditVehicle: (String) -> Unit,
    onAddFuel: (String) -> Unit,
    onAddCost: (String) -> Unit,
    onAddInsurance: (String) -> Unit,
    onAddTax: (String) -> Unit,
    onAddAccident: (String) -> Unit,
    onAddReminder: (String) -> Unit,
    onOpenReminder: (vehicleId: String, reminderId: String) -> Unit,
    onOpenEntry: (LedgerEntry) -> Unit,
    onSearch: (String) -> Unit,
) {
    val vm = appViewModel { c, h -> VehicleDetailViewModel(c.repository, c.reminderNotifier, h) }
    val state by vm.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(vm.initialTab) }
    val vehicle = state?.vehicle
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) {
        vm.message?.let {
            vm.message = null
            snackbar.showSnackbar(it)
        }
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(vehicle?.nickname.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (!vehicle?.licensePlate.isNullOrBlank()) {
                                Text(vehicle!!.licensePlate, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") } },
                    actions = {
                        IconButton(onClick = { onSearch(vm.vehicleId) }) { Icon(Icons.Default.Search, "In diesem Fahrzeug suchen") }
                        IconButton(onClick = { onEditVehicle(vm.vehicleId) }) { Icon(Icons.Default.Edit, "Fahrzeug bearbeiten") }
                    },
                )
                PrimaryTabRow(selectedTabIndex = tab) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Einträge") })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Termine") })
                    Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Statistik") })
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (tab == 1) {
                LabeledFab("Termin", Icons.Default.Event, onClick = { onAddReminder(vm.vehicleId) })
            }
            if (tab == 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Seltenere Einträge hinter „Mehr“, damit Tanken und Kosten mit einem Tipp erreichbar bleiben.
                    Box {
                        var menuOpen by remember { mutableStateOf(false) }
                        FloatingActionButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreHoriz, "Weitere Einträge") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Versicherung") },
                                leadingIcon = { Icon(Icons.Default.Shield, null) },
                                onClick = { menuOpen = false; onAddInsurance(vm.vehicleId) },
                            )
                            DropdownMenuItem(
                                text = { Text("Kfz-Steuer") },
                                leadingIcon = { Icon(Icons.Default.AccountBalance, null) },
                                onClick = { menuOpen = false; onAddTax(vm.vehicleId) },
                            )
                            DropdownMenuItem(
                                text = { Text("Unfall") },
                                leadingIcon = { Icon(Icons.Default.CarCrash, null) },
                                onClick = { menuOpen = false; onAddAccident(vm.vehicleId) },
                            )
                        }
                    }
                    LabeledFab("Kosten", Icons.Default.Receipt, onClick = { onAddCost(vm.vehicleId) })
                    LabeledFab("Tanken", Icons.Default.LocalGasStation, onClick = { onAddFuel(vm.vehicleId) })
                }
            }
        },
    ) { padding ->
        val s = state ?: return@Scaffold
        Box(Modifier.padding(padding)) {
            when (tab) {
                0 -> EntryList(s, onOpenEntry)
                1 -> RemindersTab(
                    reminders = s.reminders,
                    currentKm = s.currentKm,
                    canNotify = vm::canNotify,
                    onNotificationsEnabled = vm::checkReminders,
                    onOpen = { onOpenReminder(vm.vehicleId, it) },
                    onComplete = vm::completeReminder,
                    onReopen = vm::reopenReminder,
                )
                else -> StatsTab(s.entries, s.vehicle)
            }
        }
    }
}

@Composable
private fun EntryList(state: VehicleDetailState, onOpen: (LedgerEntry) -> Unit) {
    if (state.entries.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                "Noch keine Einträge. Erfasse die erste Tankung oder Rechnung über die Knöpfe unten.",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    val byMonth = state.entries.groupBy { YearMonth.from(it.date) }
    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
        byMonth.forEach { (month, entries) ->
            item(key = "h$month") {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(Formats.month(month), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        Formats.euro(entries.filter { it.countsAsCost(false) }.sumOf { it.amountCents }),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            items(entries, key = { it.id }) { entry ->
                EntryRow(entry, state.consumptionByEntry[entry.id], onClick = { onOpen(entry) }, distanceKm = state.distanceByEntry[entry.id])
                HorizontalDivider(Modifier.padding(start = 56.dp))
            }
        }
    }
}

@Composable
fun EntryRow(entry: LedgerEntry, consumption: Double?, onClick: () -> Unit, vehicleName: String? = null, distanceKm: Int? = null) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val icon = when {
            entry.kind == EntryKind.FUEL && entry.unit == EnergyUnit.KWH -> Icons.Default.EvStation
            entry.kind == EntryKind.FUEL -> Icons.Default.LocalGasStation
            entry.kind == EntryKind.INSURANCE -> Icons.Default.Shield
            entry.kind == EntryKind.TAX -> Icons.Default.AccountBalance
            entry.kind == EntryKind.ACCIDENT -> Icons.Default.CarCrash
            entry.kind == EntryKind.REIMBURSEMENT -> Icons.Default.Payments
            entry.group == CostGroup.MAINTENANCE -> Icons.Default.Build
            else -> Icons.Default.Receipt
        }
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            val title = entry.title.ifBlank { entry.categoryLabel }
            Text(
                listOfNotNull(vehicleName, title).joinToString(" · "),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle(entry, consumption, distanceKm),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // Tankungen haben die meisten Angaben (Strecke, Anhänger, Menge, Preis, km-Stand, Verbrauch).
                maxLines = if (entry.kind == EntryKind.FUEL) 3 else 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                // Der Unfall selbst hat keinen Betrag; seine Rechnungen und Erstattungen stehen einzeln in der Liste.
                if (entry.kind == EntryKind.ACCIDENT) "" else Formats.euro(entry.amountCents),
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (entry.excludeFromCosts) TextDecoration.LineThrough else null,
                color = if (entry.excludeFromCosts) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (entry.ocrFailed) {
                    Icon(Icons.Default.Warning, "Beleg nicht gelesen", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.error)
                }
                if (entry.attachmentNames.isNotEmpty()) {
                    Icon(Icons.Default.AttachFile, "Mit Beleg", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(Formats.date(entry.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun subtitle(e: LedgerEntry, consumption: Double?, distanceKm: Int?): String = when (e.kind) {
    // Die Strecke seit der vorigen Tankung steht vorn: Sie zeigt, wie weit die letzte Füllung gereicht hat.
    EntryKind.FUEL -> listOfNotNull(
        distanceKm?.let { "${Formats.km(it)} gefahren" },
        if (e.trailer != TrailerUse.NONE) "${e.trailer.label} mit Anhänger" else null,
        e.quantity?.let { "${Formats.decimal(it, 2)} ${e.unit?.label.orEmpty()}" },
        e.unitPriceMilli?.let { "${Formats.milliPlain(it)} €/${e.unit?.label.orEmpty()}" },
        e.odometerKm?.let(Formats::km),
        consumption?.let { "${Formats.decimal(it, 1)} ${e.unit?.consumptionLabel.orEmpty()}" },
        if (!e.fullTank) "Teiltankung" else null,
        if (e.excludeFromCosts) "aus Kosten ausgeschlossen (${e.fuelCard.ifBlank { "Tankkarte" }})" else null,
    )
    EntryKind.COST -> listOfNotNull(
        if (e.accidentId != null) "Unfall" else null,
        e.categoryLabel,
        e.execution?.label,
        e.odometerKm?.let(Formats::km),
        e.lineItemsText.takeIf { it.isNotBlank() },
    )
    EntryKind.INSURANCE, EntryKind.TAX -> listOfNotNull(
        e.kind.label.takeIf { e.title.isNotBlank() },
        e.lineItemsText.takeIf { it.isNotBlank() },
        e.periodEnd?.let { Formats.period(e.date, it) },
    )
    EntryKind.ACCIDENT, EntryKind.REIMBURSEMENT -> listOfNotNull(
        e.kind.label.takeIf { e.title.isNotBlank() },
        e.lineItemsText.takeIf { it.isNotBlank() },
    )
}.joinToString(" · ")
