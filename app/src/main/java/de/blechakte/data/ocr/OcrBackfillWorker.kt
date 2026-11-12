package de.blechakte.data.ocr

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.blechakte.BlechakteApp
import de.blechakte.data.BlechakteRepository
import de.blechakte.data.db.AttachmentEntity
import kotlinx.coroutines.CancellationException

/**
 * Liest beim App-Start den Text aller Belege nach, die noch keinen haben: aus älteren App-Versionen, aus einem
 * wiederhergestellten Backup oder weil ein früherer Versuch gescheitert ist. Danach findet die Suche auch deren Inhalt.
 * Gescheiterte Versuche werden gezählt; nach [AttachmentEntity.MAX_OCR_ATTEMPTS] hört die App auf und zeigt einen Hinweis.
 */
class OcrBackfillWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as BlechakteApp).container
        readMissingText(container.repository, container.textRecognizer)
        return Result.success()
    }

    companion object {
        private const val NAME = "belege-nachlesen"

        /** Ein Durchgang über alle Belege ohne Text; eigene Funktion, damit Tests ihn ohne WorkManager ausführen können. */
        suspend fun readMissingText(repository: BlechakteRepository, recognizer: TextRecognizer) {
            repository.attachmentsWithoutOcrText().forEach { attachment ->
                val file = repository.fileOf(attachment)
                if (!file.exists()) {
                    // Ohne Datei hilft kein weiterer Versuch; als „ohne Text“ vermerken.
                    repository.setOcrText(attachment.id, "")
                    return@forEach
                }
                try {
                    // Auch „nichts erkannt“ wird vermerkt (leerer Text), damit der Beleg nicht bei jedem Start erneut gelesen wird.
                    repository.setOcrText(attachment.id, recognizer.recognize(file, attachment.mimeType).toOcrText())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("Blechakte", "Texterkennung fehlgeschlagen (Versuch ${attachment.ocrAttempts + 1})", e)
                    repository.recordOcrFailure(attachment.id)
                }
            }
        }

        fun schedule(context: Context) {
            WorkManager.getInstance(context)
                .enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<OcrBackfillWorker>().build())
        }
    }
}
