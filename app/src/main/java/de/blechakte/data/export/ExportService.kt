package de.blechakte.data.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.sqlite.db.SimpleSQLiteQuery
import de.blechakte.BuildConfig
import de.blechakte.data.BlechakteRepository
import de.blechakte.data.db.BlechakteDatabase
import de.blechakte.data.files.AttachmentStore
import de.blechakte.domain.BackupCrypto
import de.blechakte.domain.CsvExport
import de.blechakte.domain.LedgerEntry
import de.blechakte.domain.ReceiptArchive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class BackupManifest(
    val format: Int,
    val databaseVersion: Int,
    val createdAt: String,
    val appVersion: String,
)

/** Schreibt CSV, Belegarchiv und Backups an vom Nutzer gewählte Orte und liest Backups wieder ein. */
class ExportService(
    private val context: Context,
    private val database: BlechakteDatabase,
    private val repository: BlechakteRepository,
    private val store: AttachmentStore,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun writeCsv(uri: Uri, entries: List<LedgerEntry>, vehicles: Map<String, CsvExport.VehicleInfo>) =
        withContext(Dispatchers.IO) {
            output(uri).use { it.write(CsvExport.write(entries, vehicles).toByteArray(Charsets.UTF_8)) }
        }

    suspend fun writeReceipts(uri: Uri, entries: List<LedgerEntry>, vehicles: Map<String, CsvExport.VehicleInfo>): Int =
        withContext(Dispatchers.IO) {
            val ids = entries.map { it.id }.toSet()
            val receipts = repository.allAttachments()
                .filter { it.ownerId in ids }
                .map { ReceiptArchive.Receipt(it.ownerId, it.displayName, it.mimeType, store.file(it.fileName)) }
            output(uri).use { ReceiptArchive.write(it, entries, receipts, vehicles) }
        }

    /**
     * Vollständige Sicherung (Datenbank + Belege), optional mit Passwort verschlüsselt.
     * @return Stand des Backups; vor dem Kopieren genommen, damit gleichzeitige Änderungen als ungesichert gelten
     */
    suspend fun writeBackup(uri: Uri, password: CharArray?): Instant = withContext(Dispatchers.IO) {
        val createdAt = Instant.now()
        // Alle Änderungen aus dem WAL in die Datenbankdatei schreiben, damit die Kopie vollständig ist.
        database.query(SimpleSQLiteQuery("PRAGMA wal_checkpoint(TRUNCATE)")).use { it.moveToFirst() }
        val dbFile = context.getDatabasePath(BlechakteDatabase.FILE_NAME)
        val manifest = BackupManifest(
            format = FORMAT,
            databaseVersion = database.openHelper.readableDatabase.version,
            createdAt = createdAt.toString(),
            appVersion = BuildConfig.VERSION_NAME,
        )
        val raw = output(uri)
        val target = if (password != null && password.isNotEmpty()) BackupCrypto.encrypt(raw, password) else raw
        ZipOutputStream(target).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(json.encodeToString(BackupManifest.serializer(), manifest).toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry(DB_ENTRY))
            dbFile.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
            store.directory.listFiles()?.filter { it.isFile }?.forEach { file ->
                zip.putNextEntry(ZipEntry("$ATTACHMENTS/${file.name}"))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        createdAt
    }

    /** Entfernt eine vom Speicherdialog angelegte, aber nicht beschriebene Datei (soweit der Anbieter das erlaubt). */
    suspend fun discard(uri: Uri) = withContext(Dispatchers.IO) {
        runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
        Unit
    }

    suspend fun isEncryptedBackup(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        input(uri).use { BackupCrypto.isEncrypted(it.readNBytesCompat(BackupCrypto.headerSize)) }
    }

    /**
     * Ersetzt alle Daten durch das Backup. Danach ist die Datenbank geschlossen und die App muss neu
     * starten ([restartApp]). Vor dem Ersetzen wird das Backup vollständig entpackt und geprüft:
     * ist es beschädigt oder passt das Passwort nicht, bleiben die bisherigen Daten unverändert.
     * @return Stand des Backups aus dem Manifest; null, wenn er dort unlesbar ist
     */
    suspend fun restore(uri: Uri, password: CharArray?): Instant? = withContext(Dispatchers.IO) {
        val workDir = File(context.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            val newDb = File(workDir, BlechakteDatabase.FILE_NAME)
            val newAttachments = File(workDir, ATTACHMENTS).apply { mkdirs() }
            var manifest: BackupManifest? = null

            val raw = BufferedInputStream(input(uri))
            raw.mark(64)
            val encrypted = BackupCrypto.isEncrypted(raw.readNBytesCompat(BackupCrypto.headerSize))
            raw.reset()
            if (encrypted && password == null) throw IOException("Dieses Backup ist verschlüsselt. Bitte Passwort angeben.")
            val source = if (encrypted) BackupCrypto.decrypt(raw, password!!) else raw

            ZipInputStream(source).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    when {
                        entry.isDirectory -> Unit
                        name == MANIFEST -> manifest = json.decodeFromString(BackupManifest.serializer(), zip.readBytes().decodeToString())
                        name == DB_ENTRY -> newDb.outputStream().use { zip.copyTo(it) }
                        name.startsWith("$ATTACHMENTS/") -> {
                            val fileName = name.removePrefix("$ATTACHMENTS/")
                            // Schutz vor Pfadangriffen („../“) aus manipulierten Archiven.
                            if (fileName.isBlank() || fileName.contains('/') || fileName.contains('\\') || fileName.startsWith(".")) {
                                throw IOException("Ungültiger Dateiname im Backup: $name")
                            }
                            File(newAttachments, fileName).outputStream().use { zip.copyTo(it) }
                        }
                    }
                }
            }

            val m = manifest ?: throw IOException("Kein Blechakte-Backup (manifest.json fehlt)")
            if (m.format != FORMAT) throw IOException("Unbekanntes Backup-Format ${m.format}")
            val currentVersion = database.openHelper.readableDatabase.version
            if (m.databaseVersion > currentVersion) {
                throw IOException("Das Backup stammt aus einer neueren App-Version. Bitte Blechakte aktualisieren.")
            }
            if (!newDb.exists() || !newDb.readHeader().startsWith("SQLite format 3")) {
                throw IOException("Datenbank im Backup fehlt oder ist beschädigt")
            }

            // Ab hier wird ersetzt.
            database.close()
            val dbFile = context.getDatabasePath(BlechakteDatabase.FILE_NAME)
            listOf("", "-wal", "-shm", "-journal").forEach { File(dbFile.path + it).delete() }
            newDb.copyTo(dbFile, overwrite = true)
            store.directory.listFiles()?.forEach { it.delete() }
            newAttachments.listFiles()?.forEach { f ->
                val target = File(store.directory, f.name)
                if (!f.renameTo(target)) f.copyTo(target, overwrite = true)
            }
            runCatching { Instant.parse(m.createdAt) }.getOrNull()
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun output(uri: Uri) = context.contentResolver.openOutputStream(uri, "wt")
        ?: throw IOException("Datei kann nicht geschrieben werden")

    private fun input(uri: Uri): InputStream = context.contentResolver.openInputStream(uri)
        ?: throw IOException("Datei kann nicht gelesen werden")

    private fun File.readHeader(): String = inputStream().use { String(it.readNBytesCompat(16), Charsets.US_ASCII) }

    companion object {
        private const val FORMAT = 1
        private const val MANIFEST = "manifest.json"
        private const val DB_ENTRY = "database/blechakte.db"
        private const val ATTACHMENTS = "attachments"

        /** Startet die App neu, z. B. nach einer Wiederherstellung. */
        fun restartApp(context: Context) {
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            context.startActivity(intent)
            Runtime.getRuntime().exit(0)
        }
    }
}

/** readNBytes gibt es erst ab Android 13; das hier liest bis zu [n] Bytes. */
private fun InputStream.readNBytesCompat(n: Int): ByteArray {
    val buffer = ByteArray(n)
    var read = 0
    while (read < n) {
        val r = read(buffer, read, n - read)
        if (r < 0) break
        read += r
    }
    return buffer.copyOf(read)
}
