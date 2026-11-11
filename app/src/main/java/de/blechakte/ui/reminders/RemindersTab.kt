package de.blechakte.ui.reminders

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.blechakte.data.db.ReminderEntity
import de.blechakte.domain.Formats
import de.blechakte.domain.ReminderLogic
import de.blechakte.domain.ReminderState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun ReminderState.color(): Color = when (this) {
    ReminderState.OVERDUE -> MaterialTheme.colorScheme.error
    ReminderState.DUE_SOON -> MaterialTheme.colorScheme.tertiary
    ReminderState.UPCOMING -> MaterialTheme.colorScheme.onSurfaceVariant
}

fun ReminderEntity.state(today: LocalDate, currentKm: Int?): ReminderState =
    ReminderLogic.state(dueDate, dueOdometerKm, notifyDaysBefore, today, currentKm)

fun ReminderEntity.repeatText(): String? = listOfNotNull(
    repeatMonths?.takeIf { it > 0 }?.let { if (it == 1) "jeden Monat" else "alle $it Monate" },
    repeatKm?.takeIf { it > 0 }?.let { "alle ${Formats.km(it)}" },
).joinToString(" oder ").takeIf { it.isNotEmpty() }

@Composable
fun RemindersTab(
    reminders: List<ReminderEntity>,
    currentKm: Int?,
    canNotify: () -> Boolean,
    onNotificationsEnabled: () -> Unit,
    onOpen: (String) -> Unit,
    onComplete: (String) -> Unit,
    onReopen: (String) -> Unit,
) {
    val today = LocalDate.now()
    val open = remember(reminders, currentKm) {
        reminders.filter { it.doneAt == null }
            .sortedBy { ReminderLogic.urgency(it.dueDate, it.dueOdometerKm, today, currentKm) }
    }
    val done = remember(reminders) { reminders.filter { it.doneAt != null }.sortedByDescending { it.doneAt }.take(10) }

    if (reminders.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                "Noch keine Termine. Lege zum Beispiel die nächste HU oder den Service an, dann erinnert dich die App rechtzeitig.",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
        if (open.isNotEmpty()) {
            item(key = "notifications") { NotificationHint(canNotify, onNotificationsEnabled) }
        }
        items(open, key = { it.id }) { r ->
            val state = r.state(today, currentKm)
            ReminderRow(
                title = r.title,
                detail = listOfNotNull(
                    ReminderLogic.dueText(r.dueDate, r.dueOdometerKm, today, currentKm),
                    r.repeatText(),
                ).joinToString(" · "),
                detailColor = state.color(),
                badge = state.label.takeIf { state != ReminderState.UPCOMING },
                done = false,
                onClick = { onOpen(r.id) },
                onToggle = { onComplete(r.id) },
            )
            HorizontalDivider(Modifier.padding(start = 56.dp))
        }
        if (done.isNotEmpty()) {
            item(key = "done-header") {
                Text(
                    "Erledigt",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
                )
            }
            items(done, key = { it.id }) { r ->
                val doneOn = Instant.ofEpochMilli(r.doneAt!!).atZone(ZoneId.systemDefault()).toLocalDate()
                ReminderRow(
                    title = r.title,
                    detail = "erledigt am ${Formats.date(doneOn)}",
                    detailColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    badge = null,
                    done = true,
                    onClick = { onOpen(r.id) },
                    onToggle = { onReopen(r.id) },
                )
                HorizontalDivider(Modifier.padding(start = 56.dp))
            }
        }
    }
}

@Composable
private fun ReminderRow(
    title: String,
    detail: String,
    detailColor: Color,
    badge: String?,
    done: Boolean,
    onClick: () -> Unit,
    onToggle: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onToggle) {
            if (done) {
                Icon(Icons.Default.CheckCircle, "Wieder öffnen: $title", tint = MaterialTheme.colorScheme.primary)
            } else {
                Icon(Icons.Default.RadioButtonUnchecked, "Erledigt: $title", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (done) TextDecoration.LineThrough else null,
                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            Text(detail, style = MaterialTheme.typography.bodySmall, color = detailColor)
        }
        if (badge != null) {
            Text(badge, style = MaterialTheme.typography.labelMedium, color = detailColor, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** Hinweis, wenn Benachrichtigungen fehlen: ab Android 13 braucht es eine Zustimmung. */
@Composable
private fun NotificationHint(canNotify: () -> Boolean, onEnabled: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(canNotify()) }
    // Nach der Rückkehr aus den Systemeinstellungen neu prüfen.
    LifecycleResumeEffect(Unit) {
        val now = canNotify()
        if (now && !enabled) onEnabled()
        enabled = now
        onPauseOrDispose {}
    }
    val openSettings = {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
        )
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && canNotify()) {
            enabled = true
            onEnabled()
        } else {
            // Abgelehnt oder in den Einstellungen abgeschaltet: dort lässt es sich wieder einschalten.
            openSettings()
        }
    }
    if (enabled) return
    Card(Modifier.fillMaxWidth().padding(16.dp)) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.NotificationsOff, null)
            Text(
                "Benachrichtigungen sind aus. Fällige Termine siehst du dann nur hier in der App.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 12.dp).weight(1f),
            )
        }
        TextButton(
            onClick = {
                val missingPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                if (missingPermission) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else openSettings()
            },
            modifier = Modifier.align(Alignment.End).padding(end = 8.dp, bottom = 4.dp),
        ) { Text("Einschalten") }
    }
}
