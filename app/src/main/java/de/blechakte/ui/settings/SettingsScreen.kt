package de.blechakte.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.blechakte.data.backup.BackupReminder
import de.blechakte.data.diagnostics.CrashReports
import de.blechakte.data.fuelprice.FuelPriceService
import de.blechakte.data.settings.AppSettings
import de.blechakte.data.update.UpdateCheckResult
import de.blechakte.data.update.UpdateChecker
import de.blechakte.domain.backup.BackupReminderLogic
import de.blechakte.domain.fuelprice.StationLookup
import de.blechakte.ui.backup.lastBackupText
import de.blechakte.ui.common.SectionTitle
import de.blechakte.ui.common.SwitchRow
import de.blechakte.ui.common.TextInput
import de.blechakte.ui.common.appViewModel
import de.blechakte.ui.diagnostics.ErrorReportDialog
import kotlinx.coroutines.launch

/** Ergebniszeile unter „Jetzt nach Updates suchen“. */
sealed interface UpdateStatus {
    data object Checking : UpdateStatus
    data class Done(val result: UpdateCheckResult) : UpdateStatus
}

/** Ergebniszeile unter dem Schlüsselfeld. */
sealed interface KeyStatus {
    data object Checking : KeyStatus
    data object Removed : KeyStatus
    data class Works(val stationCount: Int) : KeyStatus
    data class Error(val text: String) : KeyStatus
}

class SettingsViewModel(
    private val settings: AppSettings,
    private val prices: FuelPriceService,
    private val updates: UpdateChecker,
    private val backups: BackupReminder,
    private val crashes: CrashReports,
) : ViewModel() {
    var updateCheck by mutableStateOf(updates.enabled)
        private set

    /** null = noch nicht geprüft; [UpdateStatus.Checking] während der Abfrage. */
    var updateStatus: UpdateStatus? by mutableStateOf(null)
        private set

    val installedVersion: String get() = updates.installedVersion

    fun onUpdateCheckChange(value: Boolean) {
        updateCheck = value
        updates.enabled = value
    }

    var backupReminder by mutableStateOf(backups.enabled)
        private set
    val lastBackupMillis: Long get() = backups.state.value.lastBackupMillis

    fun onBackupReminderChange(value: Boolean) {
        backupReminder = value
        backups.enabled = value
    }

    fun errorReport(): String = crashes.text()

    fun checkForUpdate() {
        if (updateStatus == UpdateStatus.Checking) return
        updateStatus = UpdateStatus.Checking
        viewModelScope.launch { updateStatus = UpdateStatus.Done(updates.checkNow()) }
    }

    var apiKey by mutableStateOf(settings.tankerkoenigApiKey)
        private set
    var status: KeyStatus? by mutableStateOf(null)
        private set
    var autoSearch by mutableStateOf(settings.autoStationSearch)
        private set

    fun onAutoSearchChange(value: Boolean) {
        autoSearch = value
        settings.autoStationSearch = value
    }

    val trimmedKey: String get() = apiKey.trim()
    val keyError: String? get() =
        if (trimmedKey.isNotEmpty() && !AppSettings.isValidKey(trimmedKey)) "Der Schlüssel hat die Form xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx" else null
    val canSave: Boolean get() = keyError == null && status != KeyStatus.Checking

    fun onKeyChange(value: String) {
        apiKey = value
    }

    /** Speichert den Schlüssel und prüft ihn mit einer Umkreissuche in Berlin Mitte. */
    fun saveAndCheck() {
        if (!canSave) return
        val key = trimmedKey
        settings.tankerkoenigApiKey = key
        if (key.isEmpty()) {
            status = KeyStatus.Removed
            return
        }
        status = KeyStatus.Checking
        viewModelScope.launch {
            status = when (val r = prices.stationsNear(52.5206, 13.4098, 1.0)) {
                is StationLookup.Found -> KeyStatus.Works(r.stations.size)
                is StationLookup.Failed -> {
                    val showDetail = r.reason == StationLookup.Reason.REJECTED || r.reason == StationLookup.Reason.NO_NETWORK
                    val detail = r.detail?.takeIf { showDetail && it.isNotBlank() }
                    KeyStatus.Error(if (detail != null) "${r.reason.message} ($detail)" else r.reason.message)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, _ -> SettingsViewModel(c.settings, c.fuelPriceService, c.updateChecker, c.backupReminder, c.crashReports) }
    val uriHandler = LocalUriHandler.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Einstellungen") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionTitle("Tankstellensuche (optional)")
            Text(
                "Mit einem eigenen, kostenlosen Schlüssel von Tankerkönig schlägt die App beim Tanken die nächste Tankstelle und den aktuellen Preis vor; " +
                    "dabei geht dein Standort an Tankerkönig. Ohne Schlüssel wird nichts abgefragt.",
                style = MaterialTheme.typography.bodyMedium,
            )
            TextButton(onClick = { runCatching { uriHandler.openUri("https://creativecommons.tankerkoenig.de") } }) {
                Text("Schlüssel kostenlos anfordern")
            }
            TextInput(
                value = vm.apiKey,
                onValueChange = vm::onKeyChange,
                label = "API-Schlüssel",
                capitalization = KeyboardCapitalization.None,
                error = vm.keyError,
            )
            Button(onClick = vm::saveAndCheck, enabled = vm.canSave) { Text("Speichern und prüfen") }
            when (val s = vm.status) {
                null -> Unit
                KeyStatus.Checking -> Text("Schlüssel wird geprüft …", style = MaterialTheme.typography.bodyMedium)
                KeyStatus.Removed -> Text("Schlüssel entfernt", style = MaterialTheme.typography.bodyMedium)
                is KeyStatus.Works ->
                    Text("Schlüssel funktioniert (${s.stationCount} Tankstellen im Testgebiet gefunden)", style = MaterialTheme.typography.bodyMedium)
                is KeyStatus.Error ->
                    Text(s.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            SwitchRow(
                "Beim Öffnen einer Tankung automatisch suchen",
                vm.autoSearch,
                vm::onAutoSearchChange,
                supporting = "Nur mit Schlüssel und Standortfreigabe. Ausgeschaltet sucht die App erst, wenn du „Tankstelle und Preis suchen“ antippst.",
            )
            Text(
                "Preise: Tankerkönig / MTS-K, Lizenz CC BY 4.0. Der Schlüssel bleibt auf diesem Gerät und ist nicht Teil von Backups.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SectionTitle("Backup")
            Text(lastBackupText(vm.lastBackupMillis), style = MaterialTheme.typography.bodyMedium)
            SwitchRow(
                "An Backups erinnern",
                vm.backupReminder,
                vm::onBackupReminderChange,
                supporting = "Hinweis auf der Startseite, wenn Änderungen ${BackupReminderLogic.AFTER_DAYS} Tage lang in keinem Backup stehen. " +
                    "Blechakte sichert nichts von selbst.",
            )
            SectionTitle("Über")
            Text("Blechakte Version ${vm.installedVersion}", style = MaterialTheme.typography.bodyMedium)
            var report by rememberSaveable { mutableStateOf<String?>(null) }
            TextButton(onClick = { report = vm.errorReport() }) { Text("Fehler melden") }
            report?.let { ErrorReportDialog(it, onClose = { report = null }) }
            SwitchRow(
                "Auf neue Versionen hinweisen",
                vm.updateCheck,
                vm::onUpdateCheckChange,
                supporting = "Fragt höchstens einmal am Tag beim Start bei GitHub nach. GitHub sieht dabei deine IP-Adresse; " +
                    "sonst wird nichts übertragen und nichts von selbst heruntergeladen.",
            )
            OutlinedButton(onClick = vm::checkForUpdate, enabled = vm.updateStatus != UpdateStatus.Checking) {
                Text("Jetzt nach Updates suchen")
            }
            // Das Ergebnis steht ganz unten; auf kleinen Bildschirmen läge es sonst unter dem Rand.
            val resultInView = remember { BringIntoViewRequester() }
            LaunchedEffect(vm.updateStatus) {
                if (vm.updateStatus != null) {
                    withFrameNanos { } // erst nach dem Layout ist die neue Höhe bekannt
                    resultInView.bringIntoView()
                }
            }
            Column(Modifier.bringIntoViewRequester(resultInView)) {
                when (val s = vm.updateStatus) {
                    null -> Unit
                    UpdateStatus.Checking -> Text("Suche läuft …", style = MaterialTheme.typography.bodyMedium)
                    is UpdateStatus.Done -> when (val r = s.result) {
                        UpdateCheckResult.UpToDate ->
                            Text("Du hast die neueste Version.", style = MaterialTheme.typography.bodyMedium)
                        is UpdateCheckResult.Available -> {
                            Text("${r.release.title} ist verfügbar.", style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { runCatching { uriHandler.openUri(r.release.url) } }) { Text("Zur Release-Seite") }
                        }
                        is UpdateCheckResult.Failed ->
                            Text("Prüfung nicht möglich: ${r.message}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}
