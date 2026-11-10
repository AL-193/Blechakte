package de.blechakte.ui.stats

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import de.blechakte.data.db.VehicleEntity
import de.blechakte.domain.LedgerEntry

@Composable
fun StatsTab(entries: List<LedgerEntry>, vehicle: VehicleEntity?) {
    Text("Statistik folgt")
}
