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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import de.blechakte.ui.common.LabeledFab
import de.blechakte.data.BlechakteRepository
import de.blechakte.data.db.VehicleEntity
import de.blechakte.domain.Formats
import de.blechakte.domain.LedgerEntry
import de.blechakte.domain.ReminderLogic
import de.blechakte.domain.ReminderState
import de.blechakte.domain.Statistics
import de.blechakte.ui.reminders.color
import de.blechakte.ui.reminders.state
import de.blechakte.ui.common.appViewModel
import de.blechakte.data.update.UpdateChecker
import de.blechakte.domain.update.ReleaseInfo
import de.blechakte.ui.update.UpdateCard
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

data class VehicleSummary(
    val vehicle: VehicleEntity,
    val lastOdometerKm: Int?,
    val costsThisYearCents: Long,
    /** Ø Strecke einer Tankfüllung (letzte fünf Volltank-Intervalle). */
    val averageFillKm: Int? = null,
    /** Dringendster Termin, der bald fällig oder überfällig ist. */
    val dueReminder: String? = null,
    val dueReminderState: ReminderState = ReminderState.UPCOMING,
)

class VehicleListViewModel(repository: BlechakteRepository, private val updates: UpdateChecker) : ViewModel() {
    /** Neuere Version auf GitHub; null = keine Karte. */
    val update: StateFlow<ReleaseInfo?> = updates.card
    val installedVersion: String get() = updates.installedVersion

    fun dismissUpdate() = updates.dismiss()

    val vehicles: StateFlow<List<VehicleSummary>?> = combine(
        repository.vehicles(),
        repository.ledger,
        repository.reminders,
    ) { vehicles, ledger, reminders ->
        val today = LocalDate.now()
        val year = today.year
        val byVehicle = ledger.groupBy { it.vehicleId }
        val openReminders = reminders.filter { it.doneAt == null }.groupBy { it.vehicleId }
        vehicles.map { v ->
            val entries = byVehicle[v.id].orEmpty()
            val km = (entries.mapNotNull { it.odometerKm } + listOfNotNull(v.purchaseOdometerKm)).maxOrNull()
            val due = openReminders[v.id].orEmpty()
                .filter { it.state(today, km) != ReminderState.UPCOMING }
                .minByOrNull { ReminderLogic.urgency(it.dueDate, it.dueOdometerKm, today, km) }
            VehicleSummary(
                vehicle = v,
                dueReminder = due?.let { "${it.title}: ${ReminderLogic.dueText(it.dueDate, it.dueOdometerKm, today, km)}" },
                dueReminderState = due?.state(today, km) ?: ReminderState.UPCOMING,
                lastOdometerKm = entries.mapNotNull { it.odometerKm }.maxOrNull(),
                averageFillKm = Statistics.averageFillDistance(entries),
                costsThisYearCents = entries.filter { it.date.year == year && it.countsAsCost(false) }
                    .sumOf(LedgerEntry::amountCents),
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleListScreen(
    onOpen: (String) -> Unit,
    onAdd: () -> Unit,
    onSearch: () -> Unit,
    onExport: () -> Unit,
    onSettings: () -> Unit,
) {
    val vm = appViewModel { c, _ -> VehicleListViewModel(c.repository, c.updateChecker) }
    val vehicles by vm.vehicles.collectAsStateWithLifecycle()
    val update by vm.update.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Blechakte") },
                actions = {
                    IconButton(onClick = onSearch) { Icon(Icons.Default.Search, "Suchen") }
                    IconButton(onClick = onExport) { Icon(Icons.Default.FileDownload, "Export und Backup") }
                    IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Einstellungen") }
                },
            )
        },
        floatingActionButton = {
            LabeledFab("Fahrzeug", Icons.Default.Add, onClick = onAdd)
        },
    ) { padding ->
        val list = vehicles
        val updateCard: (@Composable (Modifier) -> Unit)? = update?.let { release ->
            { modifier -> UpdateCard(release, vm.installedVersion, onDismiss = vm::dismissUpdate, modifier = modifier) }
        }
        when {
            list == null -> Unit
            list.isEmpty() -> Column(Modifier.padding(padding)) {
                updateCard?.invoke(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
                EmptyState(Modifier.weight(1f))
            }
            else -> LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (updateCard != null) item(key = "update") { updateCard(Modifier) }
                items(list, key = { it.vehicle.id }) { VehicleCard(it, onClick = { onOpen(it.vehicle.id) }) }
            }
        }
    }
}

@Composable
private fun VehicleCard(summary: VehicleSummary, onClick: () -> Unit) {
    val v = summary.vehicle
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.DirectionsCar, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(v.nickname, style = MaterialTheme.typography.titleMedium)
                val details = listOf(v.licensePlate, listOf(v.make, v.model).filter { it.isNotBlank() }.joinToString(" "), v.fuelType.label)
                    .filter { it.isNotBlank() }.joinToString(" · ")
                Text(details, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val stats = listOfNotNull(
                    summary.lastOdometerKm?.let(Formats::km),
                    summary.averageFillKm?.let { "Ø ${Formats.km(it)} je Füllung" },
                    "${Formats.euro(summary.costsThisYearCents)} in ${LocalDate.now().year}",
                ).joinToString(" · ")
                Text(stats, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                summary.dueReminder?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = summary.dueReminderState.color())
                }
            }
        }
    }
}

@Composable
private fun EmptyState(modifier: Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.DirectionsCar, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.padding(4.dp))
            Text("Noch kein Fahrzeug", style = MaterialTheme.typography.titleMedium)
            Text(
                "Leg dein erstes Fahrzeug an, dann kannst du Tankungen, Kosten und Belege erfassen.",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
