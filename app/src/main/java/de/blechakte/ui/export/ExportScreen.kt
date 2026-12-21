package de.blechakte.ui.export

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import de.blechakte.data.BlechakteRepository
import de.blechakte.data.backup.BackupReminder
import de.blechakte.data.db.VehicleEntity
import de.blechakte.data.export.ExportService
import de.blechakte.domain.BackupCrypto
import de.blechakte.domain.CsvExport
import de.blechakte.domain.LedgerEntry
import de.blechakte.ui.backup.lastBackupText
import de.blechakte.ui.common.Period
import de.blechakte.ui.common.appViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class ExportData(val vehicles: List<VehicleEntity>, val ledger: List<LedgerEntry>)

class ExportViewModel(
    repository: BlechakteRepository,
    private val service: ExportService,
    private val backups: BackupReminder,
    private val handle: SavedStateHandle,
) : ViewModel() {
    val data: StateFlow<ExportData?> = combine(repository.vehicles(), repository.ledger) { v, l ->
        val live = v.map { it.id }.toSet()
        ExportData(v, l.filter { it.vehicleId in live })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    // Filter im SavedStateHandle: Kommt das Ergebnis des Speicherdialogs erst nach einem Neustart
    // des App-Prozesses an, wird mit demselben Filter exportiert, den der Nutzer gewählt hatte.
    var vehicleId by mutableStateOf(handle.get<String>(KEY_VEHICLE))
        private set
    var period by mutableStateOf(handle.get<String>(KEY_PERIOD)?.let { n -> Period.entries.find { it.name == n } } ?: Period.ALL)
        private set

    fun selectVehicle(id: String?) {
        vehicleId = id
        handle[KEY_VEHICLE] = id
    }

    fun selectPeriod(p: Period) {
        period = p
        handle[KEY_PERIOD] = p.name
    }

    // Passwörter bewusst nur im ViewModel, nicht im gespeicherten Zustand (der landet im Klartext im Bundle).
    var password by mutableStateOf("")
    var passwordRepeat by mutableStateOf("")

    /** Passwort des offenen Backup-Auftrags; null, wenn keiner offen ist oder der Prozess zwischendurch beendet wurde. */
    private var pendingBackupPassword: String? = null

    val backupState: StateFlow<BackupReminder.State> = backups.state

    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    /** Nach erfolgreicher Wiederherstellung muss die App neu starten. */
    var restartRequired by mutableStateOf(false)
        private set

    fun selected(d: ExportData): List<LedgerEntry> {
        val (from, to) = period.range()
        return d.ledger.filter { e ->
            (vehicleId == null || e.vehicleId == vehicleId) &&
                (from == null || !e.date.isBefore(from)) && (to == null || !e.date.isAfter(to))
        }
    }

    private fun vehicleInfo(d: ExportData) = d.vehicles.associate { it.id to CsvExport.VehicleInfo(it.nickname, it.licensePlate) }

    private fun run(success: (Any?) -> String, block: suspend () -> Any?) {
        viewModelScope.launch {
            busy = true
            message = try {
                success(block())
            } catch (e: BackupCrypto.WrongPasswordException) {
                "Falsches Passwort oder beschädigte Datei."
            } catch (e: Exception) {
                "Fehler: ${e.message ?: e.javaClass.simpleName}"
            }
            busy = false
        }
    }

    // Direkt nach einem Neustart des Prozesses ist data noch null; deshalb auf die Daten warten,
    // statt still abzubrechen und eine leere Datei zu hinterlassen.
    private suspend fun loadedData(): ExportData = data.filterNotNull().first()

    fun exportCsv(uri: Uri) {
        run({ "${countLabel(it as Int, "Eintrag", "Einträge")} als CSV exportiert." }) {
            val d = loadedData()
            val entries = selected(d)
            service.writeCsv(uri, entries, vehicleInfo(d))
            entries.size
        }
    }

    fun exportReceipts(uri: Uri) {
        run({ "${countLabel(it as Int, "Beleg", "Belege")} als ZIP exportiert." }) {
            val d = loadedData()
            service.writeReceipts(uri, selected(d), vehicleInfo(d))
        }
    }

    /** Merkt den Auftrag vor dem Speicherdialog vor und liefert den vorgeschlagenen Dateinamen. */
    fun startBackup(today: LocalDate): String {
        pendingBackupPassword = password
        val encrypted = password.isNotEmpty()
        handle[KEY_BACKUP_ENCRYPTED] = encrypted
        return "blechakte-backup-$today.${if (encrypted) "blechakte" else "zip"}"
    }

    fun backupCancelled() {
        pendingBackupPassword = null
        handle.remove<Boolean>(KEY_BACKUP_ENCRYPTED)
    }

    fun backup(uri: Uri) {
        val wantedEncryption = handle.remove<Boolean>(KEY_BACKUP_ENCRYPTED)
        val pw = pendingBackupPassword ?: if (wantedEncryption == false) "" else null
        pendingBackupPassword = null
        if (pw == null) {
            // Prozess wurde während des Speicherdialogs beendet, das Passwort ist weg. Nie still
            // unverschlüsselt schreiben; die angelegte leere Datei wieder entfernen.
            run({ "Backup abgebrochen, weil Blechakte zwischendurch beendet wurde. Bitte Passwort erneut eingeben und noch einmal speichern." }) {
                service.discard(uri)
            }
            return
        }
        run({ if (pw.isEmpty()) "Backup erstellt." else "Verschlüsseltes Backup erstellt." }) {
            backups.saved(service.writeBackup(uri, pw.takeIf { it.isNotEmpty() }?.toCharArray()).toEpochMilli())
        }
    }

    suspend fun isEncrypted(uri: Uri): Boolean = runCatching { service.isEncryptedBackup(uri) }.getOrDefault(false)

    fun restore(uri: Uri, password: String?) {
        run({ restartRequired = true; "Backup wiederhergestellt. Die App startet neu." }) {
            service.restore(uri, password?.toCharArray())?.let { backups.restored(it.toEpochMilli()) }
        }
    }

    private companion object {
        const val KEY_VEHICLE = "export.vehicleId"
        const val KEY_PERIOD = "export.period"
        const val KEY_BACKUP_ENCRYPTED = "export.backupEncrypted"
    }
}

/** „1 Eintrag“, „3 Einträge“. */
fun countLabel(n: Int, singular: String, plural: String) = "$n ${if (n == 1) singular else plural}"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExportScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, h -> ExportViewModel(c.repository, c.exportService, c.backupReminder, h) }
    val data by vm.data.collectAsStateWithLifecycle()
    val backupState by vm.backupState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val today = LocalDate.now()

    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    var restoreNeedsPassword by remember { mutableStateOf(false) }
    var restorePassword by remember { mutableStateOf("") }

    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let(vm::exportCsv) }
    val zipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { it?.let(vm::exportReceipts) }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.backup(uri) else vm.backupCancelled()
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                restoreNeedsPassword = vm.isEncrypted(uri)
                restorePassword = ""
                restoreUri = uri
            }
        }
    }

    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.message = null
        }
    }
    LaunchedEffect(vm.restartRequired) {
        if (vm.restartRequired) {
            kotlinx.coroutines.delay(1_500)
            ExportService.restartApp(context)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Export und Backup") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val d = data ?: return@Scaffold
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())

            Section("Kosten und Belege exportieren", "Gilt für CSV und ZIP. Das Backup enthält immer alles.") {
                if (d.vehicles.size > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = vm.vehicleId == null, onClick = { vm.selectVehicle(null) }, label = { Text("Alle Fahrzeuge") })
                        d.vehicles.forEach { v ->
                            FilterChip(selected = vm.vehicleId == v.id, onClick = { vm.selectVehicle(v.id) }, label = { Text(v.nickname) })
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Period.entries.forEach { p -> FilterChip(selected = vm.period == p, onClick = { vm.selectPeriod(p) }, label = { Text(p.label) }) }
                }
                val selected = vm.selected(d)
                Text(
                    "${countLabel(selected.size, "Eintrag", "Einträge")}, " +
                        countLabel(selected.sumOf { it.attachmentNames.size }, "Beleg", "Belege"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { csvLauncher.launch("blechakte-kosten-$today.csv") }, enabled = !vm.busy && selected.isNotEmpty()) {
                        Text("CSV für Excel")
                    }
                    OutlinedButton(onClick = { zipLauncher.launch("blechakte-belege-$today.zip") }, enabled = !vm.busy && selected.isNotEmpty()) {
                        Text("Belege als ZIP")
                    }
                }
            }

            Section(
                "Backup erstellen",
                "Sichert alle Fahrzeuge, Einträge und Belege in eine Datei, z. B. auf USB, SD-Karte oder in einen Cloud-Ordner. " +
                    "Mit Passwort ist die Datei verschlüsselt; ohne das Passwort lässt sie sich nicht wiederherstellen.",
            ) {
                Text(lastBackupText(backupState.lastBackupMillis), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = vm.password, onValueChange = { vm.password = it }, label = { Text("Passwort (optional)") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
                )
                if (vm.password.isNotEmpty()) {
                    OutlinedTextField(
                        value = vm.passwordRepeat, onValueChange = { vm.passwordRepeat = it }, label = { Text("Passwort wiederholen") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true,
                        isError = vm.passwordRepeat.isNotEmpty() && vm.passwordRepeat != vm.password,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth(),
                    )
                }
                val passwordOk = vm.password.isEmpty() || vm.password == vm.passwordRepeat
                Button(
                    onClick = { backupLauncher.launch(vm.startBackup(today)) },
                    enabled = !vm.busy && passwordOk,
                ) { Text("Backup speichern") }
            }

            Section("Backup wiederherstellen", "Ersetzt alle Daten in der App durch den Stand des Backups.") {
                OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("*/*")) }, enabled = !vm.busy) { Text("Backup auswählen") }
            }
        }
    }

    restoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { restoreUri = null },
            title = { Text("Alle Daten ersetzen?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Alle Fahrzeuge, Einträge und Belege in der App werden durch das Backup ersetzt. Das lässt sich nicht rückgängig machen.")
                    if (restoreNeedsPassword) {
                        OutlinedTextField(
                            value = restorePassword, onValueChange = { restorePassword = it }, label = { Text("Passwort des Backups") },
                            visualTransformation = PasswordVisualTransformation(), singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.restore(uri, if (restoreNeedsPassword) restorePassword else null)
                        restoreUri = null
                    },
                    enabled = !restoreNeedsPassword || restorePassword.isNotEmpty(),
                ) { Text("Ersetzen") }
            },
            dismissButton = { TextButton(onClick = { restoreUri = null }) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun Section(title: String, description: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}
