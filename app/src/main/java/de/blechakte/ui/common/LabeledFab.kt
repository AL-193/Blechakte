package de.blechakte.ui.common

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/**
 * Schwebender Knopf mit Symbol und Text („Tanken“, „Kosten“, „Fahrzeug“, „Termin“).
 *
 * Bewusst die Variante mit freiem Inhalt: Bei der ausklappbaren Variante (`icon =`, `text =`) kam der Text auf dem
 * Galaxy S9 nicht im Bedienungsbaum an, TalkBack hätte nur „Schaltfläche“ vorgelesen.
 */
@Composable
fun LabeledFab(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ExtendedFloatingActionButton(onClick = onClick, modifier = modifier) {
        Icon(icon, contentDescription = null)
        Spacer(Modifier.width(12.dp))
        Text(text)
    }
}
