package de.blechakte.domain

import de.blechakte.domain.ocr.InvoiceParser
import de.blechakte.domain.ocr.OcrElement
import de.blechakte.domain.ocr.OcrLayout
import de.blechakte.domain.ocr.OcrParse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Texte, wie ML Kit sie auf dem Galaxy S9 aus Handyfotos echter Belege gelesen hat (Zeilen nach [OcrLayout]),
 * mit allen OCR-Fehlern. Persönliche Daten, Firmenname, Nummern und Bankdaten sind durch Platzhalter ersetzt.
 */
class OcrPhotoTest {
    private val today = LocalDate.of(2026, 11, 12)

    /** Teilerechnung eines Autohauses, schräg und gewellt fotografiert; Summen stehen als „Beschriftung über Wert“ in Kästchen. */
    private val teilerechnungFoto = listOf(
        "Uauyaejun sep ypeinuggteOossea uON BunsojulajBN",
        "epueunyqogsettS",
        "302802hou4",
        "Hans Muster",
        "GmbH& Co.KG",
        "Autorisjerter Marken Pkw und",
        "Transporter Service",
        "Autohaus Muster GmbH & Co.KG | Musterstr. 1|12345 Musterstat",
        "T+49 0000 00 00 00 00",
        "MB K WO1 09 F+49 0000 00 00 00 01",
        "& Bei Zahlungen und Schriftverkehr bitte angeben:",
        "|KD-NR . Rechnung Datun",
        "\\Blatt",
        "Herrn",
        "Max Mustermann 100001 200002 07.0.26",
        "Musterweg 1 Das Auftragsdaturm ist der Tag der Lieferung oder sonstigen Leistung",
        "54321 Musterdorf",
        "G",
        "km-Stand Auftrags-Nr.",
        "Typ Amtl, Kennzeichen Telefon",
        "E 200 CDI T-Mod XX-AB123 +49 000 00000000 300003 01",
        "Fahrzeug-ldent-Nr. Motor Erstzulassung angenommen durch Auftragsdatum",
        "B XXX000000-0A-000000 0 000000-00-000000 23.03.10 Muster 07.01.26",
        "4",
        "Leistungs da tum: 07. 01.26",
        "Teile-Nummer Bezeichnung Menge E-Preis",
        "A651 016 0 A001 990 26 07 04 38 KUGELBUNDSČHRAUBE 4 3,97 87,92 15.88 1",
        "A611 017 00 60 HALTER 2198",
        "DICHTRING 4 1 56 6,24",
        "SONDERFORM",
        "|A651 016 00 21 64",
        "1 34,49 34,49",
        "DICHTUNG ZYL.KOPFHAUBE",
        "Summe Ersatzteile:",
        "144,53 *",
        "Es durfte Sie bedienen: Herr Muster",
        "Bitte beachten Sie:",
        "Leider können wir keine",
        "Eine RüÇknahme von Original- Bdankend nrhaten",
        "und in unbes chädigter 0 7Jan. 2025",
        "**** * **** * **** ********* * *** * **",
        "AUTOHAUS MUSTFR",
        "GMBH & CO KG",
        "Zahlungsbetrag Rechnung Nr.",
        "171,99 EUR 200002",
        "Verwendungszweck",
        "MwSt-Satz: 19,00 % KD.-Nr.:100001 , RG.-Nr.:200002",
        "unsere Bankverbindung",
        "Zwischensumme DE00 0000 0000 0000 0000 00",
        "Mehrwertsteuer",
        "MwSt. Altteile",
        "144,53 Auslagen Rechnungsendbetrag",
        "7ahlbar netto Kasse nach Erhalt der Rechnung. 27,46",
        "MUSTFR EUR 171,99",
        "Autohaus",
        "www.autohaus-muster.de Muster GmbH & Co. KG| Musterstr. 1 | 12345",
        "Sparkasse Musterstadt IBAN DE00 0000 0000 0000 0000 00 |BIC XXXXDEXX",
        "USt-ldNr. DE000000000 | VersSt-Nr. 000/V00000000000",
        "Autohaus Muster GmbH & Co. KG | Sitz und Registergericht Musterstadt, HRA 0000",
        "Geschäftsführer: Max Muster haftende Gesellschafterin: Muster Verwaltungsgesellschaft mbH",
    )

    /** Kartenzahlungsbeleg (Kundenbeleg) zur selben Rechnung, auf der Rechnung liegend fotografiert. */
    private val kartenbelegFoto = listOf(
        "K",
        "** Kundenbeleg * *",
        "Hans Muster",
        "GmbH KG",
        "M Musterstr 1",
        "12345 Musterstadt",
        "Datum: 07.01. 2026",
        "Uhrzeit: 15:38:23 Uhr",
        "Beleg- Nr. 0001 S-von-Muster",
        "Trace-Nr. 000002",
        "Bezahlung",
        "Contactless",
        "Visa Debit",
        "Nr.",
        "##**##*##*#*####0000 0000",
        "gültig bis 06/28",
        "VU- Nr. 0000000000",
        "Genehmigungs -Nr. 000000",
        "Terminal - ID 00000000",
        "Pos -In fo 00 075 00",
        "AS- Zeit 07.01. 15:38 Uhr 193",
        "Otor",
        "00000-0",
        "AS -Proc -Code = 00 075 00",
        "Capt , -Ref. = 000o",
        "APPROVED",
        "Betrag EUR 171,99 eichnun",
        "ELBUNDS",
        "TER",
        "Zahlung er folgt NDERFORM CHTRING,",
        "Bitte Beleg aufbewahren",
        "CCHTUNG ZY",
    )

    @Test
    fun `Teilerechnung vom Foto - Summen aus Kaestchen, Zahlungsbedingung ist kein Nettobetrag`() {
        val r = InvoiceParser.parse(teilerechnungFoto, today)
        assertEquals("Hans Muster GmbH& Co.KG", r.vendor)
        assertEquals(17199L, r.grossCents)
        assertEquals(2746L, r.vatCents)
        assertEquals(14453L, r.netCents)
        assertFalse("grossCents" in r.unsure)
        assertFalse("vatCents" in r.unsure)
        // Ohne lesbares „Datum“: das jüngste Datum, nicht die Erstzulassung 23.03.10. Unsicher.
        assertEquals(LocalDate.of(2026, 1, 7), r.date)
        assertTrue("date" in r.unsure)
        // Die eng gedruckte Teiletabelle ist verschmolzen; die Positionen gehen nicht auf und bleiben unsicher.
        assertTrue(r.items.isEmpty() || "items" in r.unsure)
    }

    @Test
    fun `Kartenbeleg vom Foto - Datum mit Leerzeichen, Betrag, keine Uhrzeit als Position`() {
        val r = InvoiceParser.parse(kartenbelegFoto, today)
        assertEquals("Hans Muster GmbH KG", r.vendor)
        assertEquals(LocalDate.of(2026, 1, 7), r.date)
        assertFalse("date" in r.unsure)
        assertEquals(17199L, r.grossCents)
        assertFalse("grossCents" in r.unsure)
        assertEquals(emptyList<Any>(), r.items)
    }

    @Test
    fun `Datum mit Leerzeichen und Tag-Monat ohne Jahr`() {
        assertEquals(LocalDate.of(2026, 1, 7), OcrParse.firstDate(listOf("Datum: 07.01. 2026")))
        assertEquals(LocalDate.of(2026, 1, 7), OcrParse.firstDate(listOf("Leistungs da tum: 07. 01.26")))
        // „07.01. 15:38“: Tag und Monat, dann Uhrzeit. Weder Datum 2015 noch Betrag 7,01.
        assertEquals(emptyList<Any>(), OcrParse.dates("AS- Zeit 07.01. 15:38 Uhr 193"))
        assertEquals(emptyList<Any>(), OcrParse.amounts("AS- Zeit 07.01. 15:38 Uhr 193"))
        // Bisheriges Verhalten bleibt: Punkt als Dezimalzeichen bei Kassenbons.
        assertEquals(listOf(74.49), OcrParse.amounts("Summe 74.49 EUR").map { it.value })
        assertEquals(LocalDate.of(2026, 3, 12), OcrParse.firstDate(listOf("Beleg 4711 12.03.26 17:45")))
    }

    @Test
    fun `Enger Zeilenabstand - Zeilen verketten sich nicht`() {
        // Jede Zeile steht 4 px tiefer als die vorige Spalte (leicht schiefes Papier), Zeilenabstand 14 px bei 18 px Boxhöhe.
        val rows = OcrLayout.rows(
            listOf(
                OcrElement("Teile-Nummer", 10, 100, 200, 118),
                OcrElement("Bezeichnung", 300, 106, 450, 124),
                OcrElement("Menge", 500, 110, 560, 128),
                OcrElement("A001 990 26 07", 10, 116, 200, 134),
                OcrElement("KUGELBUNDSCHRAUBE", 300, 120, 480, 138),
                OcrElement("15,88", 700, 124, 760, 142),
                OcrElement("A651 016 04 38", 10, 130, 200, 148),
                OcrElement("HALTER", 300, 134, 380, 152),
                OcrElement("87,92", 700, 138, 760, 156),
            ),
        )
        assertEquals(
            listOf("Teile-Nummer Bezeichnung Menge", "A001 990 26 07 KUGELBUNDSCHRAUBE 15,88", "A651 016 04 38 HALTER 87,92"),
            rows,
        )
    }

    @Test
    fun `Suche findet Woerter trotz OCR-Akzent, Umlaute bleiben eindeutig`() {
        val e = LedgerEntry(
            id = "e", vehicleId = "v", kind = EntryKind.COST, date = LocalDate.of(2026, 1, 7), odometerKm = null,
            title = "Autohaus", amountCents = 17199, attachmentText = "KUGELBUNDSČHRAUBE 4 3,97",
        )
        val other = e.copy(id = "f", attachmentText = "Volltankung")
        assertEquals(listOf("e"), Search.apply(listOf(e, other), SearchFilter(text = "Kugelbundschraube")).map { it.id })
        assertEquals(emptyList<String>(), Search.apply(listOf(e, other), SearchFilter(text = "öl")).map { it.id })
    }
}
