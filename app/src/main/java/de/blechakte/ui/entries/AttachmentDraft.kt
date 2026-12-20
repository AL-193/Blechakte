package de.blechakte.ui.entries

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.result.IntentSenderRequest
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedCard
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.TextButton
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import android.util.Log
import de.blechakte.data.ocr.TextRecognizer
import kotlinx.coroutines.CancellationException
import de.blechakte.data.ocr.toOcrText
import de.blechakte.domain.ocr.OcrField
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import de.blechakte.data.db.AttachmentEntity
import de.blechakte.data.files.AttachmentStore
import de.blechakte.domain.Formats
import de.blechakte.ui.common.SectionTitle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

/**
 * Vorschlag aus der Texterkennung: gelesene Werte und die Aktion, die sie ins Formular übernimmt.
 * Jeder Wert lässt sich einzeln abhaken; [apply] bekommt die Schlüssel ([OcrField.key]) der angehakten Werte.
 */
class OcrSuggestion(
    val fields: List<OcrField>,
    val applied: Boolean = false,
    selected: Set<String> = fields.map { it.key }.toSet(),
    val apply: (Set<String>) -> Unit,
) {
    /** Angehakte Werte; zu Beginn alle. */
    var selected by mutableStateOf(selected)
        private set

    fun toggle(key: String) {
        selected = if (key in selected) selected - key else selected + key
    }

    val selectedCount: Int get() = fields.count { it.key in selected }

    /** Unsichere Werte unter den angehakten: nur diese muss man nach dem Übernehmen prüfen. */
    val unsureLabels: List<String> get() = fields.filter { !it.sure && it.key in selected }.map { it.label }
}

/**
 * Belege eines Formulars: gespeicherte, neu vorgemerkte und zum Entfernen markierte.
 *
 * Mit [recognizer] wird jeder neue Beleg sofort gelesen. Der Text bleibt am Beleg (für die Suche), und
 * [onText] bekommt die Zeilen aller neuen Belege, damit das Formular daraus Werte vorschlagen kann.
 */
class AttachmentDraft(
    private val store: AttachmentStore,
    private val scope: CoroutineScope,
    private val recognizer: TextRecognizer? = null,
    /** Das Formular schlägt Werte aus dem Beleg vor (sonst wird der Text nur für die Suche gelesen). */
    private val suggestsValues: Boolean = recognizer != null,
    private val onText: (List<String>) -> Unit = {},
) {
    var existing by mutableStateOf<List<AttachmentEntity>>(emptyList())
    var staged by mutableStateOf<List<AttachmentStore.Staged>>(emptyList())
        private set
    var removed by mutableStateOf<Set<String>>(emptySet())
        private set
    var busy by mutableStateOf(false)
        private set
    /** Die Texterkennung läuft gerade. */
    var reading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var suggestion by mutableStateOf<OcrSuggestion?>(null)

    val readsText: Boolean get() = suggestsValues

    /** Belege hinzugefügt, entfernt oder noch in Arbeit: Verlassen ohne Speichern würde sie verwerfen. */
    val hasChanges: Boolean get() = staged.isNotEmpty() || removed.isNotEmpty() || busy
    private var pending = 0
    private val rowsByFile = mutableMapOf<String, List<String>>()

    fun addFromUri(uri: Uri) = stage { store.stage(uri) }

    /** Seite aus dem Dokumentenscanner. */
    fun addScan(uri: Uri) = stage { store.stageScan(uri, "Scan ${Formats.date(LocalDate.now())}.jpg") }

    fun cameraTarget(): Pair<File, Uri> = store.newCameraTarget()

    fun addCameraPhoto(file: File) = stage {
        store.stageCameraPhoto(file, "Foto ${Formats.date(LocalDate.now())}.jpg")
    }

    fun removeExisting(id: String) {
        removed = removed + id
    }

    fun removeStaged(item: AttachmentStore.Staged) {
        store.discard(item)
        staged = staged - item
        rowsByFile.remove(item.file.absolutePath)
    }

    /** Nach dem Speichern sind die Dateien übernommen; beim Abbrechen werden sie verworfen. */
    fun discardStaged() {
        staged.forEach(store::discard)
        staged = emptyList()
    }

    fun applySuggestion() {
        val s = suggestion ?: return
        if (s.selectedCount == 0) return
        s.apply(s.selected)
        suggestion = OcrSuggestion(s.fields, applied = true, selected = s.selected, apply = s.apply)
    }

    private fun stage(block: suspend () -> AttachmentStore.Staged) {
        scope.launch {
            pending++
            busy = true
            error = null
            runCatching { block() }
                .onSuccess { read(it) }
                .onFailure { error = "Beleg konnte nicht übernommen werden: ${it.message}" }
            pending--
            busy = pending > 0
        }
    }

    private suspend fun read(item: AttachmentStore.Staged) {
        val recognizer = recognizer
        if (recognizer == null) {
            staged = staged + item
            return
        }
        reading = true
        val rows = try {
            recognizer.recognize(item.file, item.mimeType)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Nicht als „kein Text“ speichern: Der Beleg wird beim nächsten App-Start erneut gelesen.
            Log.w("Blechakte", "Texterkennung fehlgeschlagen", e)
            null
        }
        reading = pending > 1
        staged = staged + if (rows == null) item.copy(ocrFailed = true) else item.copy(ocrText = rows.toOcrText())
        rowsByFile[item.file.absolutePath] = rows.orEmpty()
        if (suggestsValues) onText(staged.flatMap { rowsByFile[it.file.absolutePath].orEmpty() })
    }
}

@Composable
fun AttachmentSection(draft: AttachmentDraft, onOpen: (String) -> Unit) {
    var pendingCameraFile by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val path = pendingCameraFile
        if (ok && path != null) draft.addCameraPhoto(File(path)) else path?.let { File(it).delete() }
        pendingCameraFile = null
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach(draft::addFromUri)
    }

    val launchCamera = {
        val (file, uri) = draft.cameraTarget()
        pendingCameraFile = file.absolutePath
        camera.launch(uri)
    }
    // Dokumentenscanner der Google-Dienste (Kanten, Zuschnitt, Kontrast). Fehlt er, übernimmt die Kamera.
    val activity = LocalActivity.current
    val scanner = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pages?.forEach { draft.addScan(it.imageUri) }
        }
    }

    SectionTitle("Belege")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            if (activity == null) {
                launchCamera()
            } else {
                runCatching {
                    GmsDocumentScanning.getClient(scannerOptions).getStartScanIntent(activity)
                        .addOnSuccessListener { scanner.launch(IntentSenderRequest.Builder(it).build()) }
                        .addOnFailureListener { launchCamera() }
                }.onFailure { launchCamera() }
            }
        }) {
            Icon(Icons.Default.DocumentScanner, null)
            Text("  Scannen")
        }
        OutlinedButton(onClick = { picker.launch(arrayOf("image/*", "application/pdf")) }) {
            Icon(Icons.Default.AttachFile, null)
            Text("  Bild oder PDF")
        }
    }
    if (draft.readsText && draft.staged.isEmpty() && draft.suggestion == null && !draft.busy) {
        Text(
            "Die Werte werden aus dem Beleg gelesen und zum Übernehmen vorgeschlagen.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (draft.reading) Text("Beleg wird gelesen …", style = MaterialTheme.typography.bodySmall)
    if (draft.busy) LinearProgressIndicator(Modifier.padding(top = 8.dp))
    draft.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

    val visibleExisting = draft.existing.filter { it.id !in draft.removed }
    val fileOf = LocalAttachmentFiles.current
    val ocrFailed = LocalOcrFailedAttachments.current
    val failedCount = visibleExisting.count { it.id in ocrFailed }
    if (failedCount > 0) {
        Text(
            if (failedCount == 1) "Der Text eines Belegs konnte nicht gelesen werden. Beleg antippen, um es erneut zu versuchen oder den Hinweis auszublenden."
            else "Der Text von $failedCount Belegen konnte nicht gelesen werden. Beleg antippen, um es erneut zu versuchen oder den Hinweis auszublenden.",
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    if (draft.staged.any { it.ocrFailed }) {
        Text(
            "Der Text eines neuen Belegs konnte nicht gelesen werden. Die App versucht es beim nächsten Start noch einmal.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    if (visibleExisting.isNotEmpty() || draft.staged.isNotEmpty()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            items(visibleExisting, key = { it.id }) { a ->
                Thumbnail(
                    file = fileOf(a),
                    name = a.displayName,
                    isPdf = a.mimeType == "application/pdf",
                    onClick = { onOpen(a.id) },
                    onRemove = { draft.removeExisting(a.id) },
                    ocrFailed = a.id in ocrFailed,
                )
            }
            items(draft.staged, key = { it.file.absolutePath }) { s ->
                Thumbnail(
                    file = s.file,
                    name = s.displayName,
                    isPdf = s.mimeType == "application/pdf",
                    onClick = null,
                    onRemove = { draft.removeStaged(s) },
                )
            }
        }
    }
    draft.suggestion?.let { OcrSuggestionCard(it, onApply = draft::applySuggestion, onDismiss = { draft.suggestion = null }) }
}

private val scannerOptions = GmsDocumentScannerOptions.Builder()
    .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
    .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
    .setGalleryImportAllowed(false)
    .setPageLimit(10)
    .build()

/** Zeigt die aus dem Beleg gelesenen Werte; übernommen wird erst auf Knopfdruck. */
@Composable
fun OcrSuggestionCard(suggestion: OcrSuggestion, onApply: () -> Unit, onDismiss: () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            when {
                suggestion.fields.isEmpty() -> {
                    Text("Auf dem Beleg wurden keine Werte erkannt", style = MaterialTheme.typography.titleSmall)
                    Text("Der Beleg wird trotzdem gespeichert. Bitte die Felder von Hand ausfüllen.", style = MaterialTheme.typography.bodySmall)
                }
                suggestion.applied -> {
                    Text("Werte aus dem Beleg übernommen", style = MaterialTheme.typography.titleSmall)
                    val unsure = suggestion.unsureLabels
                    Text(
                        if (unsure.isEmpty()) "Bitte kurz mit dem Beleg vergleichen." else "Bitte prüfen: ${unsure.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (unsure.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    )
                }
                else -> {
                    Text("Aus dem Beleg gelesen", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Abhaken, was nicht übernommen werden soll.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    suggestion.fields.forEach { f ->
                        val checked = f.key in suggestion.selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .toggleable(value = checked, role = Role.Checkbox, onValueChange = { suggestion.toggle(f.key) }),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Die ganze Zeile ist der Schalter; die Checkbox selbst zeigt nur den Zustand.
                            Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(end = 8.dp, top = 6.dp, bottom = 6.dp))
                            Text(f.label, Modifier.weight(0.4f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                if (f.sure) f.value else "${f.value} (unsicher)",
                                Modifier.weight(0.6f),
                                style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    !f.sure -> MaterialTheme.colorScheme.error
                                    checked -> MaterialTheme.colorScheme.onSurface
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (suggestion.fields.isNotEmpty() && !suggestion.applied) {
                    val count = suggestion.selectedCount
                    TextButton(onClick = onDismiss) { Text("Verwerfen") }
                    TextButton(onClick = onApply, enabled = count > 0) {
                        Text(if (count == suggestion.fields.size) "Übernehmen" else "$count von ${suggestion.fields.size} übernehmen")
                    }
                } else {
                    TextButton(onClick = onDismiss) { Text("OK") }
                }
            }
        }
    }
}

@Composable
private fun Thumbnail(
    file: File,
    name: String,
    isPdf: Boolean,
    onClick: (() -> Unit)?,
    onRemove: () -> Unit,
    ocrFailed: Boolean = false,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(Modifier.size(width = 96.dp, height = 112.dp)) {
        Surface(
            shape = shape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxSize().clip(shape).let { if (onClick != null) it.clickable(onClick = onClick) else it },
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(width = 96.dp, height = 76.dp).background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isPdf) {
                        Icon(Icons.Default.PictureAsPdf, null, Modifier.size(36.dp))
                    } else {
                        AsyncImage(model = file, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
                Text(
                    name,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(4.dp),
                )
            }
        }
        if (ocrFailed) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.align(Alignment.TopStart).padding(4.dp),
            ) {
                Icon(
                    Icons.Default.Warning, "Text nicht gelesen", Modifier.padding(2.dp).size(16.dp),
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
        IconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd).size(28.dp)) {
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)) {
                Icon(Icons.Default.Close, "Beleg entfernen", Modifier.padding(2.dp).size(18.dp))
            }
        }
    }
}

/** Liefert die Datei zu einem gespeicherten Beleg (wird in MainActivity bereitgestellt). */
/** IDs der Belege, bei denen die Texterkennung endgültig gescheitert ist; ändert sich live mit der Datenbank. */
val LocalOcrFailedAttachments = androidx.compose.runtime.compositionLocalOf<Set<String>> { emptySet() }

val LocalAttachmentFiles = androidx.compose.runtime.staticCompositionLocalOf<(AttachmentEntity) -> File> {
    error("LocalAttachmentFiles nicht gesetzt")
}
