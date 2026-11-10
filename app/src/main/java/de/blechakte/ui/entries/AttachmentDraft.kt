package de.blechakte.ui.entries

import android.net.Uri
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
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PictureAsPdf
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

/** Belege eines Formulars: gespeicherte, neu vorgemerkte und zum Entfernen markierte. */
class AttachmentDraft(private val store: AttachmentStore, private val scope: CoroutineScope) {
    var existing by mutableStateOf<List<AttachmentEntity>>(emptyList())
    var staged by mutableStateOf<List<AttachmentStore.Staged>>(emptyList())
        private set
    var removed by mutableStateOf<Set<String>>(emptySet())
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun addFromUri(uri: Uri) = stage { store.stage(uri) }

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
    }

    /** Nach dem Speichern sind die Dateien übernommen; beim Abbrechen werden sie verworfen. */
    fun discardStaged() {
        staged.forEach(store::discard)
        staged = emptyList()
    }

    private fun stage(block: suspend () -> AttachmentStore.Staged) {
        scope.launch {
            busy = true
            error = null
            runCatching { block() }
                .onSuccess { staged = staged + it }
                .onFailure { error = "Beleg konnte nicht übernommen werden: ${it.message}" }
            busy = false
        }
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

    SectionTitle("Belege")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = {
            val (file, uri) = draft.cameraTarget()
            pendingCameraFile = file.absolutePath
            camera.launch(uri)
        }) {
            Icon(Icons.Default.PhotoCamera, null)
            Text("  Foto")
        }
        OutlinedButton(onClick = { picker.launch(arrayOf("image/*", "application/pdf")) }) {
            Icon(Icons.Default.AttachFile, null)
            Text("  Bild oder PDF")
        }
    }
    if (draft.busy) LinearProgressIndicator(Modifier.padding(top = 8.dp))
    draft.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

    val visibleExisting = draft.existing.filter { it.id !in draft.removed }
    val fileOf = LocalAttachmentFiles.current
    if (visibleExisting.isNotEmpty() || draft.staged.isNotEmpty()) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            items(visibleExisting, key = { it.id }) { a ->
                Thumbnail(
                    file = fileOf(a),
                    name = a.displayName,
                    isPdf = a.mimeType == "application/pdf",
                    onClick = { onOpen(a.id) },
                    onRemove = { draft.removeExisting(a.id) },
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
}

@Composable
private fun Thumbnail(
    file: File,
    name: String,
    isPdf: Boolean,
    onClick: (() -> Unit)?,
    onRemove: () -> Unit,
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
        IconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd).size(28.dp)) {
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)) {
                Icon(Icons.Default.Close, "Beleg entfernen", Modifier.padding(2.dp).size(18.dp))
            }
        }
    }
}

/** Liefert die Datei zu einem gespeicherten Beleg (wird in MainActivity bereitgestellt). */
val LocalAttachmentFiles = androidx.compose.runtime.staticCompositionLocalOf<(AttachmentEntity) -> File> {
    error("LocalAttachmentFiles nicht gesetzt")
}
