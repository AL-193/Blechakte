package de.blechakte.data.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * Belege liegen als Dateien im app-eigenen Speicher (`files/attachments`) und sind nur in der App sichtbar.
 *
 * Neue Belege werden zuerst in `cache/staging` abgelegt („vorgemerkt“) und erst beim Speichern des
 * Eintrags übernommen. Bricht der Nutzer das Formular ab, bleiben keine verwaisten Dateien zurück.
 */
class AttachmentStore(private val context: Context) {

    val directory: File get() = File(context.filesDir, DIR).apply { mkdirs() }
    private val stagingDir: File get() = File(context.cacheDir, "staging").apply { mkdirs() }
    private val cameraDir: File get() = File(context.cacheDir, "camera").apply { mkdirs() }

    data class Staged(
        val file: File,
        val displayName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val sha256: String,
        /** Per Texterkennung gelesener Text; null = (noch) nicht gelesen. */
        val ocrText: String? = null,
        /** Die Texterkennung ist an diesem Beleg gescheitert; beim nächsten App-Start wird es erneut versucht. */
        val ocrFailed: Boolean = false,
    )

    /** Kopiert eine vom Nutzer gewählte Datei (Bild oder PDF) in den Zwischenspeicher. */
    suspend fun stage(uri: Uri): Staged = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: "Beleg.${extensionFor(mime)}"
        val input = resolver.openInputStream(uri) ?: error("Datei konnte nicht geöffnet werden")
        input.use { copyToStaging(it, name, mime) }
    }

    /** Übernimmt eine Seite aus dem Dokumentenscanner (JPEG-Datei im Cache der App). */
    suspend fun stageScan(uri: Uri, displayName: String): Staged = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: error("Scan konnte nicht geöffnet werden")
        input.use { copyToStaging(it, displayName, "image/jpeg") }
    }

    /** Liefert Datei und content://-Uri für ein neues Kamerafoto. */
    fun newCameraTarget(): Pair<File, Uri> {
        val file = File(cameraDir, "foto_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        return file to uri
    }

    suspend fun stageCameraPhoto(file: File, displayName: String): Staged = withContext(Dispatchers.IO) {
        try {
            file.inputStream().use { copyToStaging(it, displayName, "image/jpeg") }
        } finally {
            file.delete()
        }
    }

    /** Übernimmt eine vorgemerkte Datei endgültig; liefert den Dateinamen im Belegordner. */
    fun commit(staged: Staged, attachmentId: String): String {
        val fileName = "$attachmentId.${extensionFor(staged.mimeType)}"
        val target = File(directory, fileName)
        if (!staged.file.renameTo(target)) {
            staged.file.copyTo(target, overwrite = true)
            staged.file.delete()
        }
        return fileName
    }

    fun discard(staged: Staged) {
        staged.file.delete()
    }

    fun file(fileName: String): File = File(directory, fileName)

    fun delete(fileName: String) {
        File(directory, fileName).delete()
    }

    private fun copyToStaging(input: InputStream, displayName: String, mime: String): Staged {
        val target = File(stagingDir, "${System.nanoTime()}.${extensionFor(mime)}")
        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        target.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
                out.write(buffer, 0, read)
                size += read
            }
        }
        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        return Staged(target, displayName, mime, size, hex)
    }

    companion object {
        const val DIR = "attachments"

        fun extensionFor(mime: String): String = when (mime.lowercase()) {
            "image/jpeg", "image/jpg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/heic", "image/heif" -> "heic"
            "application/pdf" -> "pdf"
            else -> "bin"
        }
    }
}
