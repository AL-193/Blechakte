package de.blechakte.ui.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import de.blechakte.BuildConfig
import de.blechakte.domain.update.ReleaseInfo

/** Hinweis für die Testversion: Ihre APKs tragen nicht immer denselben Signaturschlüssel. */
const val DEBUG_UPDATE_HINT =
    "Testversion: Lehnt Android die Installation ab, vorher ein Backup anlegen, die App deinstallieren, " +
        "die neue Version installieren und das Backup wiederherstellen."

/** Karte auf der Startseite: neuere Version auf GitHub, mit Link zur Release-Seite. Lädt nichts herunter. */
@Composable
fun UpdateCard(release: ReleaseInfo, installedVersion: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    // Alles auf der Karte in ihrer Inhaltsfarbe, damit Text und „Ausblenden“ auch mit dynamischen Farben lesbar bleiben.
    val onCard = MaterialTheme.colorScheme.onSecondaryContainer
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = onCard),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.SystemUpdate, null, tint = onCard)
                Spacer(Modifier.width(12.dp))
                Text("Neue Version: ${release.title}", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                "Installiert ist $installedVersion. Die neue Version liegt auf GitHub; dort stehen die Neuerungen und die APK.",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (BuildConfig.DEBUG) {
                Text(DEBUG_UPDATE_HINT, style = MaterialTheme.typography.bodySmall)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = onCard)) { Text("Ausblenden") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { runCatching { uriHandler.openUri(release.url) } }) { Text("Zur Release-Seite") }
            }
        }
    }
}
