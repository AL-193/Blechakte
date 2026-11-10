package de.blechakte.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import de.blechakte.data.BlechakteRepository
import de.blechakte.data.db.VehicleEntity
import de.blechakte.domain.CostCategory
import de.blechakte.domain.EntryKind
import de.blechakte.domain.Execution
import de.blechakte.domain.Formats
import de.blechakte.domain.LedgerEntry
import de.blechakte.domain.PaymentMethod
import de.blechakte.domain.Search
import de.blechakte.domain.SearchFilter
import de.blechakte.ui.SearchRoute
import de.blechakte.ui.common.Period
import de.blechakte.ui.common.appViewModel
import de.blechakte.ui.vehicles.EntryRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class SearchState(
    val filter: SearchFilter,
    val period: Period,
    val vehicles: List<VehicleEntity>,
    val results: List<LedgerEntry>,
)

class SearchViewModel(repository: BlechakteRepository, handle: SavedStateHandle) : ViewModel() {
    private val initialVehicle = handle.toRoute<SearchRoute>().vehicleId
    private val filter = MutableStateFlow(SearchFilter(vehicleIds = setOfNotNull(initialVehicle)))
    private val period = MutableStateFlow(Period.ALL)

    val state: StateFlow<SearchState?> = combine(repository.ledger, repository.vehicles(), filter, period) { ledger, vehicles, f, p ->
        val (from, to) = p.range()
        val live = vehicles.map { it.id }.toSet()
        SearchState(
            filter = f,
            period = p,
            vehicles = vehicles,
            results = Search.apply(ledger.filter { it.vehicleId in live }, f.copy(from = from, to = to)),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun update(change: SearchFilter.() -> SearchFilter) = filter.update(change)
    fun setPeriod(p: Period) {
        period.value = p
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(onBack: () -> Unit, onOpenEntry: (LedgerEntry) -> Unit) {
    val vm = appViewModel { c, h -> SearchViewModel(c.repository, h) }
    val state by vm.state.collectAsStateWithLifecycle()
    val s = state

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") } },
                title = {
                    TextField(
                        value = s?.filter?.text.orEmpty(),
                        onValueChange = { t -> vm.update { copy(text = t) } },
                        placeholder = { Text("Suchen: Tankstelle, Werkstatt, Teil, Notiz …") },
                        singleLine = true,
                        trailingIcon = {
                            if (!s?.filter?.text.isNullOrEmpty()) {
                                IconButton(onClick = { vm.update { copy(text = "") } }) { Icon(Icons.Default.Clear, "Leeren") }
                            }
                        },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
            )
        },
    ) { padding ->
        if (s == null) return@Scaffold
        Column(Modifier.padding(padding).fillMaxSize()) {
            Filters(s, vm)
            val sum = s.results.filter { it.countsAsCost(false) }.sumOf { it.amountCents }
            Text(
                "${s.results.size} Treffer · ${Formats.euro(sum)}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            HorizontalDivider()
            val names = s.vehicles.associate { it.id to it.nickname }
            val showVehicle = s.vehicles.size > 1 && s.filter.vehicleIds.size != 1
            LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                items(s.results, key = { it.id }) { e ->
                    EntryRow(e, consumption = null, onClick = { onOpenEntry(e) }, vehicleName = if (showVehicle) names[e.vehicleId] else null)
                    HorizontalDivider(Modifier.padding(start = 56.dp))
                }
            }
        }
    }
}

@Composable
private fun Filters(s: SearchState, vm: SearchViewModel) {
    val f = s.filter
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        if (s.vehicles.size > 1) {
            item {
                val label = f.vehicleIds.singleOrNull()?.let { id -> s.vehicles.find { it.id == id }?.nickname } ?: "Alle Fahrzeuge"
                MenuChip(label, f.vehicleIds.isNotEmpty(), listOf<VehicleEntity?>(null) + s.vehicles, { it?.nickname ?: "Alle Fahrzeuge" }) { v ->
                    vm.update { copy(vehicleIds = setOfNotNull(v?.id)) }
                }
            }
        }
        item {
            MenuChip(s.period.label.takeIf { s.period != Period.ALL } ?: "Zeitraum", s.period != Period.ALL, Period.entries, { it.label }, vm::setPeriod)
        }
        item {
            val kind = f.kinds.singleOrNull()
            MenuChip(kind?.label ?: "Art", kind != null, listOf(null) + EntryKind.entries, { it?.label ?: "Alle" }) { k ->
                vm.update { copy(kinds = setOfNotNull(k), categories = if (k == EntryKind.FUEL) emptySet() else categories) }
            }
        }
        item {
            val cat = f.categories.singleOrNull()
            MenuChip(cat?.label ?: "Kategorie", cat != null, listOf(null) + CostCategory.entries, { it?.label ?: "Alle" }) { c ->
                vm.update { copy(categories = setOfNotNull(c), kinds = if (c != null) setOf(EntryKind.COST) else kinds) }
            }
        }
        item {
            MenuChip(f.execution?.label ?: "DIY/Werkstatt", f.execution != null, listOf(null) + Execution.entries, { it?.label ?: "Alle" }) { e ->
                vm.update { copy(execution = e) }
            }
        }
        item {
            MenuChip(f.paymentMethod?.label ?: "Zahlart", f.paymentMethod != null, listOf(null) + PaymentMethod.entries, { it?.label ?: "Alle" }) { p ->
                vm.update { copy(paymentMethod = p) }
            }
        }
        item {
            FilterChip(
                selected = f.onlyWithAttachment,
                onClick = { vm.update { copy(onlyWithAttachment = !onlyWithAttachment) } },
                label = { Text("Mit Beleg") },
            )
        }
    }
}

@Composable
private fun <T> MenuChip(label: String, active: Boolean, options: List<T>, optionLabel: (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected = active,
            onClick = { open = true },
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o ->
                DropdownMenuItem(text = { Text(optionLabel(o)) }, onClick = { onSelect(o); open = false })
            }
        }
    }
}
