package de.blechakte.data.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import de.blechakte.domain.ocr.OcrElement
import de.blechakte.domain.ocr.OcrLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** Liest den Text eines Belegs als Zeilen von oben nach unten. Austauschbar, damit Tests ohne ML Kit laufen. */
interface TextRecognizer {
    suspend fun recognize(file: File, mimeType: String): List<String>
}

/**
 * Texterkennung mit ML Kit, vollständig auf dem Gerät. Bilder werden direkt gelesen; PDFs werden Seite
 * für Seite gerendert und wie ein Bild behandelt (ein Weg für PDFs mit und ohne Textebene).
 */
class MlKitTextRecognizer(private val context: Context) : TextRecognizer {
    private val client by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    override suspend fun recognize(file: File, mimeType: String): List<String> = withContext(Dispatchers.Default) {
        val elements = if (mimeType == "application/pdf") readPdf(file) else read(InputImage.fromFilePath(context, Uri.fromFile(file)), 0)
        OcrLayout.rows(elements)
    }

    private suspend fun readPdf(file: File): List<OcrElement> {
        val result = mutableListOf<OcrElement>()
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                for (index in 0 until minOf(renderer.pageCount, MAX_PDF_PAGES)) {
                    val bitmap = renderer.openPage(index).use { page ->
                        val height = (PDF_WIDTH_PX.toFloat() * page.height / page.width).toInt()
                        Bitmap.createBitmap(PDF_WIDTH_PX, height, Bitmap.Config.ARGB_8888).also { bmp ->
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        }
                    }
                    try {
                        result += read(InputImage.fromBitmap(bitmap, 0), index)
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        }
        return result
    }

    private suspend fun read(image: InputImage, page: Int): List<OcrElement> {
        val text: Text = suspendCancellableCoroutine { cont ->
            client.process(image)
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }
        val lines = text.textBlocks.flatMap { it.lines }
        // Schief fotografierte Belege: alle Zeilen um den mittleren Neigungswinkel zurückdrehen,
        // damit „Diesel“ links und der Betrag rechts wieder auf gleicher Höhe liegen.
        val angles = lines.map { it.angle }.sorted()
        val tilt = if (angles.isEmpty()) 0.0 else Math.toRadians(angles[angles.size / 2].toDouble())
        val cosT = cos(-tilt)
        val sinT = sin(-tilt)
        return lines.mapNotNull { line ->
            val corners = line.cornerPoints
            val box = line.boundingBox
            if (corners == null || corners.size < 4) {
                box?.let { OcrElement(line.text, it.left, it.top, it.right, it.bottom, page) }
            } else {
                val cx = corners.map { it.x }.average()
                val cy = corners.map { it.y }.average()
                val width = hypot((corners[1].x - corners[0].x).toDouble(), (corners[1].y - corners[0].y).toDouble())
                val height = hypot((corners[3].x - corners[0].x).toDouble(), (corners[3].y - corners[0].y).toDouble())
                val x = cx * cosT - cy * sinT
                val y = cx * sinT + cy * cosT
                OcrElement(
                    line.text,
                    (x - width / 2).roundToInt(), (y - height / 2).roundToInt(),
                    (x + width / 2).roundToInt(), (y + height / 2).roundToInt(),
                    page,
                )
            }
        }
    }

    private companion object {
        const val MAX_PDF_PAGES = 6
        /** A4 mit rund 200 dpi: reicht für kleine Schrift und bleibt unter 20 MB je Seite. */
        const val PDF_WIDTH_PX = 1654
    }
}

/** Fügt die Zeilen zum gespeicherten Belegtext zusammen (für Suche und Anzeige). */
fun List<String>.toOcrText(): String = joinToString("\n").take(20_000)
