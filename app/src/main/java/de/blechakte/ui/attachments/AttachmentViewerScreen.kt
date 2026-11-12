package de.blechakte.ui.attachments

import android.util.Log
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import de.blechakte.data.ocr.TextRecognizer
import de.blechakte.data.ocr.toOcrText
import kotlinx.coroutines.CancellationException
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import coil3.compose.AsyncImage
import de.blechakte.data.BlechakteRepository
import de.blechakte.data.db.AttachmentEntity
import de.blechakte.ui.AttachmentRoute
import de.blechakte.ui.common.appViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class AttachmentViewModel(
    private val repository: BlechakteRepository,
    private val recognizer: TextRecognizer,
    handle: SavedStateHandle,
) : ViewModel() {
    private val attachmentId = handle.toRoute<AttachmentRoute>().attachmentId
    var attachment by mutableStateOf<AttachmentEntity?>(null)
        private set
    var file by mutableStateOf<File?>(null)
        private set
    /** Die Texterkennung läuft gerade auf Wunsch erneut. */
    var reading by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    init {
        viewModelScope.launch { reload() }
    }

    private suspend fun reload() {
        repository.attachment(attachmentId)?.let {
            attachment = it
            file = repository.fileOf(it)
        }
    }

    /** Liest den Beleg jetzt noch einmal. Gelingt es, verschwindet der Hinweis; sonst bleibt er stehen. */
    fun retryOcr() {
        val a = attachment ?: return
        val f = file ?: return
        if (reading) return
        reading = true
        viewModelScope.launch {
            message = try {
                val text = recognizer.recognize(f, a.mimeType).toOcrText()
                repository.setOcrText(a.id, text)
                if (text.isBlank()) "Gelesen, aber kein Text gefunden." else "Text gelesen."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Blechakte", "Texterkennung fehlgeschlagen", e)
                "Der Text konnte wieder nicht gelesen werden."
            }
            reload()
            reading = false
        }
    }

    /** Hinweis dauerhaft ausblenden: Der Beleg gilt als gelesen, ohne Text. */
    fun dismissOcrFailure() {
        val a = attachment ?: return
        viewModelScope.launch {
            repository.dismissOcrFailure(a.id)
            reload()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachmentViewerScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, h -> AttachmentViewModel(c.repository, c.textRecognizer, h) }
    val attachment = vm.attachment
    val file = vm.file
    var showText by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(attachment?.displayName.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") } },
                actions = {
                    if (attachment != null) {
                        IconButton(onClick = { showText = true }) {
                            Icon(Icons.AutoMirrored.Filled.TextSnippet, "Erkannter Text")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (attachment != null && (attachment.ocrFailed || vm.reading || vm.message != null)) {
                OcrFailureCard(
                    failed = attachment.ocrFailed,
                    reading = vm.reading,
                    message = vm.message,
                    onRetry = vm::retryOcr,
                    onDismiss = vm::dismissOcrFailure,
                    onClose = { vm.message = null },
                )
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    attachment == null || file == null -> Unit
                    !file.exists() -> Text("Die Datei des Belegs fehlt.", Modifier.padding(16.dp))
                    attachment.mimeType == "application/pdf" -> PdfView(file)
                    else -> ZoomableImage(file, attachment.displayName)
                }
            }
        }
    }

    if (showText) {
        OcrTextSheet(attachment?.ocrText, onDismiss = { showText = false })
    }
}

/** Hinweis, wenn die Texterkennung an diesem Beleg gescheitert ist, mit „Erneut lesen“ und „Hinweis ausblenden“. */
@Composable
private fun OcrFailureCard(
    failed: Boolean,
    reading: Boolean,
    message: String?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onClose: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (failed) {
                Text("Text nicht gelesen", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Die Texterkennung ist an diesem Beleg zweimal gescheitert. Ohne Text findet die Suche ihn nicht. " +
                        "Ist das Bild unscharf oder enthält es keinen Text, kannst du den Hinweis ausblenden.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            if (reading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (failed) {
                    // Auf der roten Karte in deren Textfarbe, sonst ist der Kontrast zu schwach.
                    val onCard = MaterialTheme.colorScheme.onErrorContainer
                    TextButton(onClick = onDismiss, enabled = !reading, colors = ButtonDefaults.textButtonColors(contentColor = onCard)) {
                        Text("Hinweis ausblenden")
                    }
                    Button(
                        onClick = onRetry,
                        enabled = !reading,
                        colors = ButtonDefaults.buttonColors(containerColor = onCard, contentColor = MaterialTheme.colorScheme.errorContainer),
                    ) { Text("Erneut lesen") }
                } else if (!reading) {
                    TextButton(onClick = onClose) { Text("OK") }
                }
            }
        }
    }
}

/** Bottom Sheet mit dem per Texterkennung gelesenen Text des Belegs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OcrTextSheet(ocrText: String?, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(16.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Erkannter Text", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (!ocrText.isNullOrEmpty()) {
                    TextButton(onClick = { clipboard.setText(AnnotatedString(ocrText)) }) { Text("Kopieren") }
                }
            }
            if (ocrText.isNullOrEmpty()) {
                Text(
                    "Auf diesem Beleg wurde kein Text erkannt.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                SelectionContainer(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Text(ocrText, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

@Composable
private fun ZoomableImage(file: File, description: String) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    val state = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 6f)
        offsetX = if (scale == 1f) 0f else offsetX + pan.x
        offsetY = if (scale == 1f) 0f else offsetY + pan.y
    }
    AsyncImage(
        model = file,
        contentDescription = description,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .transformable(state)
            .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offsetX, translationY = offsetY),
    )
}

/** Zeigt ein PDF Seite für Seite. PdfRenderer ist nicht threadsicher, daher der Mutex. */
@Composable
private fun PdfView(file: File) {
    val holder = remember(file) { PdfHolder(file) }
    DisposableEffect(holder) { onDispose { holder.close() } }
    val widthPx = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }

    if (holder.error != null) {
        Text("PDF kann nicht angezeigt werden: ${holder.error}", Modifier.padding(16.dp))
        return
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
        items(holder.pageCount) { index ->
            val page by produceState<Bitmap?>(null, holder, index) { value = holder.render(index, widthPx) }
            val bitmap = page
            if (bitmap == null) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f / 1.414f), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                Image(
                    bitmap.asImageBitmap(),
                    contentDescription = "Seite ${index + 1}",
                    modifier = Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height),
                )
            }
        }
    }
}

private class PdfHolder(file: File) {
    private val mutex = Mutex()
    private var descriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    var error: String? = null
        private set
    val pageCount: Int

    init {
        pageCount = try {
            descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(descriptor!!)
            renderer!!.pageCount
        } catch (e: Exception) {
            error = e.message ?: e.javaClass.simpleName
            0
        }
    }

    suspend fun render(index: Int, widthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val r = renderer ?: return@withLock null
            r.openPage(index).use { page ->
                val height = (widthPx.toFloat() * page.height / page.width).toInt()
                Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888).also { bmp ->
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    }

    fun close() {
        runCatching { renderer?.close() }
        runCatching { descriptor?.close() }
        renderer = null
    }
}
