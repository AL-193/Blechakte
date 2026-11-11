package de.blechakte.data

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import de.blechakte.BlechakteApp
import de.blechakte.data.db.FuelEntryEntity
import de.blechakte.data.db.VehicleEntity
import de.blechakte.data.ocr.TextRecognizer
import de.blechakte.domain.EnergyUnit
import de.blechakte.domain.FuelType
import de.blechakte.domain.Search
import de.blechakte.domain.SearchFilter
import de.blechakte.domain.ocr.FuelReceiptParser
import de.blechakte.ui.entries.AttachmentDraft
import de.blechakte.ui.entries.OcrSuggestion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/** Weg eines Belegs mit einer Attrappe statt ML Kit: lesen, vorschlagen, speichern, über den Text wiederfinden. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OcrFlowTest {
    private val app = ApplicationProvider.getApplicationContext<BlechakteApp>()
    private val repository = app.container.repository
    private val rows = listOf("Aral Tankstelle", "Super E10 42,35 l", "1,759 EUR/l", "Gesamtbetrag 74,49 EUR", "Bonuspunkte PAYBACK 37")
    private val recognizer = object : TextRecognizer {
        override suspend fun recognize(file: File, mimeType: String) = rows
    }

    @Test
    fun `Beleg wird gelesen vorgeschlagen gespeichert und gefunden`() = runBlocking {
        val vehicle = VehicleEntity(nickname = "Bulli", fuelType = FuelType.PETROL)
        repository.saveVehicle(vehicle)
        val scan = File(app.cacheDir, "scan.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }

        var applied = false
        lateinit var draft: AttachmentDraft
        draft = AttachmentDraft(app.container.attachmentStore, this, recognizer) { text ->
            draft.suggestion = OcrSuggestion(FuelReceiptParser.parse(text).fields()) { applied = true }
        }
        draft.addScan(Uri.fromFile(scan))
        while (draft.busy || draft.staged.isEmpty()) delay(10)

        val suggestion = draft.suggestion!!
        assertEquals("74,49 €", suggestion.fields.single { it.label == "Gesamt" }.value)
        assertTrue(suggestion.unsureLabels.isEmpty())
        draft.applySuggestion()
        assertTrue(applied && draft.suggestion!!.applied)
        assertEquals(rows.joinToString("\n"), draft.staged.single().ocrText)

        val entry = FuelEntryEntity(
            vehicleId = vehicle.id, date = LocalDate.of(2026, 3, 12), odometerKm = 1000, unit = EnergyUnit.LITER,
            quantity = 42.35, totalCents = 7449,
        )
        repository.saveFuel(entry, draft.staged, emptySet())
        assertEquals(rows.joinToString("\n"), repository.attachmentsOf(entry.id).single().ocrText)

        // Die Suche findet ein Wort, das nur auf dem Beleg steht.
        val hits = Search.apply(repository.ledger.first(), SearchFilter(text = "payback"))
        assertEquals(listOf(entry.id), hits.map { it.id })
    }

    @Test
    fun `Alte Belege ohne Text werden zum Nachlesen gefunden`() = runBlocking {
        val vehicle = VehicleEntity(nickname = "Alt", fuelType = FuelType.DIESEL)
        repository.saveVehicle(vehicle)
        val file = File(app.cacheDir, "alt.jpg").apply { writeBytes(byteArrayOf(9)) }
        val draft = AttachmentDraft(app.container.attachmentStore, this)
        draft.addScan(Uri.fromFile(file))
        while (draft.busy || draft.staged.isEmpty()) delay(10)
        val entry = FuelEntryEntity(
            vehicleId = vehicle.id, date = LocalDate.of(2025, 1, 1), odometerKm = 5, unit = EnergyUnit.LITER, quantity = 1.0, totalCents = 1,
        )
        repository.saveFuel(entry, draft.staged, emptySet())

        val open = repository.attachmentsWithoutOcrText().single { it.ownerId == entry.id }
        repository.setOcrText(open.id, "")
        assertTrue(repository.attachmentsWithoutOcrText().none { it.ownerId == entry.id })
    }
}
