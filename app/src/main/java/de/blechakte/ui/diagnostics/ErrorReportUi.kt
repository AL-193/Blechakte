package de.blechakte.ui.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import de.blechakte.data.update.GitHubReleaseSource

const val REPORT_URL = "https://github.com/${GitHubReleaseSource.REPOSITORY}/issues/new/choose"

/** Karte auf der Startseite nach einem Absturz. */
@Composable
fun CrashCard(onShow: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val onCard = MaterialTheme.colorScheme.onSecondaryContainer
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = onCard),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.BugReport, null, tint = onCard)
                Spacer(Modifier.width(12.dp))
                Text("Blechakte ist abgestürzt", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                "Ein Fehlerbericht hilft, die Ursache zu finden. Er liegt nur auf diesem Handy und wird nicht von selbst gesendet.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = onCard)) { Text("Ausblenden") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onShow) { Text("Bericht ansehen") }
            }
        }
    }
}

/** Zeigt den Bericht vollständig, bevor er kopiert wird: Man sieht, was man weitergibt. */
@Composable
fun ErrorReportDialog(report: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var copied by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Fehlerbericht") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Enthält keine Fahrzeugdaten und keine Belege. Zum Melden kopieren, die Seite auf GitHub öffnen und dort einfügen.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    report,
                    Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("Blechakte-Fehlerbericht", report))
                        copied = true
                    }) { Text(if (copied) "Kopiert" else "Kopieren") }
                    TextButton(onClick = { runCatching { uriHandler.openUri(REPORT_URL) } }) { Text("Auf GitHub melden") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Schließen") } },
    )
}
