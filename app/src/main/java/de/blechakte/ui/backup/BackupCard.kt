package de.blechakte.ui.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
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
import androidx.compose.ui.unit.dp
import de.blechakte.domain.Formats
import de.blechakte.domain.backup.BackupNotice
import java.time.Instant
import java.time.ZoneId

/** „Letztes Backup: 22.12.2026“. Ohne bekanntes Backup vorsichtig formuliert: Vor Version 0.9 wurde es nicht gemerkt. */
fun lastBackupText(millis: Long): String =
    if (millis > 0) "Letztes Backup: ${dateOf(millis)}" else "Letztes Backup: keins bekannt"

private fun dateOf(millis: Long) = Formats.date(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate())

/** Karte auf der Startseite: Änderungen stehen seit Längerem in keinem Backup. */
@Composable
fun BackupCard(notice: BackupNotice, onBackup: () -> Unit, onLater: () -> Unit, modifier: Modifier = Modifier) {
    val onCard = MaterialTheme.colorScheme.onSecondaryContainer
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = onCard),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Save, null, tint = onCard)
                Spacer(Modifier.width(12.dp))
                Text("Zeit für ein Backup", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                (notice.lastBackupMillis?.let { "Das letzte Backup ist vom ${dateOf(it)}, seit ${notice.unsavedDays} Tagen gibt es neuere Änderungen. " }
                    ?: "Von deinen Daten ist noch kein Backup bekannt. ") +
                    "Geht das Handy verloren, sind nicht gesicherte Einträge und Belege weg.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onLater, colors = ButtonDefaults.textButtonColors(contentColor = onCard)) { Text("Später") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onBackup) { Text("Zum Backup") }
            }
        }
    }
}
