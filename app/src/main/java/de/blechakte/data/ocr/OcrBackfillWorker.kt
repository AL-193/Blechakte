package de.blechakte.data.ocr

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.blechakte.BlechakteApp

/**
 * Liest einmalig den Text aller Belege nach, die noch nie durch die Texterkennung gelaufen sind
 * (aus älteren App-Versionen oder einem wiederhergestellten Backup). Danach findet die Suche auch deren Inhalt.
 */
class OcrBackfillWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as BlechakteApp).container
        container.repository.attachmentsWithoutOcrText().forEach { attachment ->
            val file = container.repository.fileOf(attachment)
            val text = try {
                if (file.exists()) container.textRecognizer.recognize(file, attachment.mimeType).toOcrText() else ""
            } catch (e: Exception) {
                Log.w("Blechakte", "Beleg ${attachment.displayName} nicht lesbar", e)
                ""
            }
            // Auch „nichts erkannt“ wird vermerkt (leerer Text), damit der Beleg nicht bei jedem Start erneut gelesen wird.
            container.repository.setOcrText(attachment.id, text)
        }
        return Result.success()
    }

    companion object {
        private const val NAME = "belege-nachlesen"

        fun schedule(context: Context) {
            WorkManager.getInstance(context)
                .enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<OcrBackfillWorker>().build())
        }
    }
}
