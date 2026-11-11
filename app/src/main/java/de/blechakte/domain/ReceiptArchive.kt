package de.blechakte.domain

import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Belege als ZIP: ein Ordner je Fahrzeug und Jahr, sprechende Dateinamen und eine `index.csv`,
 * die jeden Beleg seinem Eintrag zuordnet.
 */
object ReceiptArchive {

    data class Receipt(val ownerId: String, val displayName: String, val mimeType: String, val file: File)

    data class Item(val path: String, val receipt: Receipt)

    /** Legt die Pfade im Archiv fest. Reihenfolge: nach Datum, dann nach Beleg. */
    fun plan(
        entries: List<LedgerEntry>,
        receipts: List<Receipt>,
        vehicles: Map<String, CsvExport.VehicleInfo>,
    ): List<Item> {
        val byOwner = receipts.groupBy { it.ownerId }
        val used = mutableSetOf<String>()
        return entries.sortedWith(compareBy<LedgerEntry> { it.date }.thenBy { it.odometerKm ?: 0 }).flatMap { e ->
            val vehicle = vehicles[e.vehicleId]
            val folder = sanitize(listOfNotNull(vehicle?.nickname, vehicle?.licensePlate?.takeIf { it.isNotBlank() }).joinToString(" ").ifBlank { "Fahrzeug" })
            val kind = sanitize(e.kind.label)
            // Ohne Tankstelle/Anbieter wäre der Titel nur die Art noch einmal („Tankung_Tankung“), dann weglassen.
            val title = sanitize(e.title.ifBlank { e.categoryLabel }).take(40).takeUnless { it == kind || it == "_" }
            // Der Unfall selbst hat keinen Betrag (seine Kosten sind eigene Einträge).
            val amount = "${Formats.centsPlain(e.amountCents)}EUR".takeUnless { e.kind == EntryKind.ACCIDENT }
            val base = listOfNotNull(e.date.toString(), kind, title, amount).joinToString("_")
            byOwner[e.id].orEmpty().map { r ->
                val ext = r.displayName.substringAfterLast('.', "").lowercase().takeIf { it.length in 2..5 }
                    ?: extensionFor(r.mimeType)
                var path = "$folder/${e.date.year}/$base.$ext"
                var n = 2
                while (!used.add(path)) path = "$folder/${e.date.year}/${base}_${n++}.$ext"
                Item(path, r)
            }
        }
    }

    fun write(
        out: OutputStream,
        entries: List<LedgerEntry>,
        receipts: List<Receipt>,
        vehicles: Map<String, CsvExport.VehicleInfo>,
    ): Int {
        val items = plan(entries, receipts, vehicles)
        val pathsByOwner = items.groupBy({ it.receipt.ownerId }, { it.path })
        val indexEntries = entries.map { it.copy(attachmentNames = pathsByOwner[it.id].orEmpty()) }
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("index.csv"))
            zip.write(CsvExport.write(indexEntries, vehicles).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            items.forEach { item ->
                if (!item.receipt.file.exists()) return@forEach
                zip.putNextEntry(ZipEntry(item.path))
                item.receipt.file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return items.size
    }

    /** Entfernt Zeichen, die in Dateinamen unter Windows, macOS oder Android Probleme machen. */
    fun sanitize(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").replace(Regex("\\s+"), " ").trim().trim('.').ifBlank { "_" }

    private fun extensionFor(mime: String) = when (mime) {
        "application/pdf" -> "pdf"
        "image/png" -> "png"
        "image/webp" -> "webp"
        else -> "jpg"
    }
}
