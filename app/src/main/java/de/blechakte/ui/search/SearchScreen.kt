package de.blechakte.ui.search

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import de.blechakte.domain.LedgerEntry

@Composable
fun SearchScreen(onBack: () -> Unit, onOpenEntry: (LedgerEntry) -> Unit) {
    Text("Suche folgt")
}
