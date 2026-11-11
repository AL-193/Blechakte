package de.blechakte.domain

import de.blechakte.domain.ocr.FuelReceiptParser
import de.blechakte.domain.ocr.InvoiceParser
import de.blechakte.domain.ocr.OcrElement
import de.blechakte.domain.ocr.OcrLayout
import de.blechakte.domain.ocr.OcrParse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Die Belegtexte sind echten Belegen nachempfunden (Aufbau und Wortlaut gängiger Kassen), aber selbst
 * geschrieben: Sie prüfen die Regeln, nicht die Qualität der Texterkennung auf dem Gerät.
 */
class OcrFuelInvoiceTest {
    private val today = LocalDate.of(2026, 11, 11)

    // --- Zeilen und Zahlen ---

    @Test
    fun `Textstuecke auf gleicher Hoehe werden eine Zeile`() {
        val rows = OcrLayout.rows(
            listOf(
                OcrElement("74,49 EUR", 400, 102, 520, 128),
                OcrElement("Gesamtbetrag", 10, 100, 200, 126),
                OcrElement("Aral Tankstelle", 10, 10, 250, 40),
                OcrElement("girocard", 10, 140, 120, 166),
                OcrElement("Seite 2", 10, 10, 100, 30, page = 1),
            ),
        )
        assertEquals(listOf("Aral Tankstelle", "Gesamtbetrag 74,49 EUR", "girocard", "Seite 2"), rows)
    }

    @Test
    fun `Zahlen mit Komma Punkt und Tausendertrenner`() {
        assertEquals(listOf(42.35, 1.759, 74.49), OcrParse.numbers("42,35 l x 1,759 EUR/l = 74.49").map { it.value })
        assertEquals(listOf(1234.56), OcrParse.amounts("Gesamt 1.234,56 EUR").map { it.value })
        assertEquals(emptyList<Double>(), OcrParse.amounts("MwSt 19,00 % auf").map { it.value })
        assertEquals(LocalDate.of(2026, 3, 12), OcrParse.firstDate(listOf("Beleg 4711 12.03.26 17:45")))
    }

    // --- Tankbelege ---

    @Test
    fun `Tankbeleg Aral mit girocard`() {
        val r = FuelReceiptParser.parse(
            listOf(
                "Aral Tankstelle",
                "Max Mustermann",
                "Hauptstr. 12",
                "30159 Hannover",
                "Beleg-Nr. 1234/005/00001 12.03.2026 17:45",
                "* Zapfsäule 4",
                "Super E10 42,35 l",
                "1,759 EUR/l",
                "74,49 EUR A",
                "Gesamtbetrag 74,49 EUR",
                "girocard 74,49 EUR",
                "A: 19,00% MwSt Netto 62,60 MwSt 11,89",
            ),
            today,
        )
        assertEquals("Aral", r.station)
        assertEquals("Hauptstr. 12, 30159 Hannover", r.address)
        assertEquals(LocalDate.of(2026, 3, 12), r.date)
        assertEquals(EnergyUnit.LITER, r.unit)
        assertEquals("Super E10", r.fuelLabel)
        assertEquals(42.35, r.quantity!!, 0.0001)
        assertEquals(1759L, r.unitPriceMilli)
        assertEquals(7449L, r.totalCents)
        assertEquals(PaymentMethod.DEBIT_CARD, r.payment)
        assertNull(r.fuelCard)
        assertTrue(r.unsure.isEmpty())
    }

    @Test
    fun `Tankbeleg Shell mit UTA und km-Stand in einer Zeile`() {
        val r = FuelReceiptParser.parse(
            listOf(
                "Shell Station",
                "Musterweg 3 - 38100 Braunschweig",
                "Datum 02.11.26 06:12 Bon 5521",
                "*000002 Diesel 61,02 EUR A",
                "35,91 L x 1,699 EUR/L",
                "Total 61,02 EUR",
                "UTA Full Service Card",
                "Karte ************1234",
                "KM-Stand: 148.320",
            ),
            today,
        )
        assertEquals("Shell", r.station)
        assertEquals("Musterweg 3, 38100 Braunschweig", r.address)
        assertEquals(LocalDate.of(2026, 11, 2), r.date)
        assertEquals("Diesel", r.fuelLabel)
        assertEquals(35.91, r.quantity!!, 0.0001)
        assertEquals(1699L, r.unitPriceMilli)
        assertEquals(6102L, r.totalCents)
        assertEquals(PaymentMethod.FUEL_CARD, r.payment)
        assertEquals("UTA", r.fuelCard)
        assertEquals(148320, r.odometerKm)
    }

    @Test
    fun `Tankbeleg mit Punkt als Dezimalzeichen und Shopartikel`() {
        val r = FuelReceiptParser.parse(
            listOf(
                "JET Tankstelle",
                "Bahnhofstraße 7",
                "31134 Hildesheim",
                "05.10.2026 18:03",
                "Kaffee 2.49 B",
                "Diesel",
                "50.01 Liter 1.649 EUR/Liter 82.47 A",
                "Summe EUR 84.96",
                "VISA 84.96",
            ),
            today,
        )
        assertEquals("JET", r.station)
        assertEquals(50.01, r.quantity!!, 0.0001)
        assertEquals(1649L, r.unitPriceMilli)
        // Der Betrag der Tankung, nicht die Bonsumme mit Kaffee.
        assertEquals(8247L, r.totalCents)
        assertEquals(PaymentMethod.CREDIT_CARD, r.payment)
    }

    @Test
    fun `Ohne Rechenprobe sind die Werte unsicher`() {
        val r = FuelReceiptParser.parse(
            listOf("Freie Tankstelle Meier", "12.03.2026", "Diesel 40,00 l", "Summe 71,80 EUR", "BAR 80,00", "Rückgeld 8,20"),
            today,
        )
        assertEquals("Freie Tankstelle Meier", r.station)
        assertTrue("station" in r.unsure)
        assertEquals(40.0, r.quantity!!, 0.0001)
        assertNull(r.unitPriceMilli)
        assertEquals(7180L, r.totalCents)
        assertTrue("quantity" in r.unsure && "totalCents" in r.unsure)
        assertEquals(PaymentMethod.CASH, r.payment)
    }

    @Test
    fun `Ladebeleg in kWh`() {
        val r = FuelReceiptParser.parse(
            listOf("EnBW mobility+", "Ladevorgang 03.09.2026", "Geladene Energie 38,42 kWh", "Preis 0,59 EUR/kWh", "Gesamtbetrag 22,67 EUR", "Mastercard"),
            today,
        )
        assertEquals("EnBW", r.station)
        assertEquals(EnergyUnit.KWH, r.unit)
        assertEquals(38.42, r.quantity!!, 0.0001)
        assertEquals(590L, r.unitPriceMilli)
        assertEquals(2267L, r.totalCents)
        assertNull(r.fuelLabel)
    }

    @Test
    fun `Kein Tankbeleg ergibt nichts`() {
        assertTrue(FuelReceiptParser.parse(listOf("Hallo Welt", "nur Text"), today).copy(station = null).isEmpty)
        assertTrue(FuelReceiptParser.parse(emptyList(), today).isEmpty)
    }

    // --- Rechnungen ---

    private val workshop = listOf(
        "Autohaus Müller GmbH",
        "Industriestr. 5 · 30179 Hannover",
        "Rechnung Nr. 2026-00123",
        "Rechnungsdatum: 14.02.2026 Kunden-Nr. 4711",
        "Kennzeichen: H-AB 1234 km-Stand: 123.456",
        "Pos Bezeichnung Menge Einzelpreis Gesamt",
        "1 Ölwechsel Arbeitslohn 1,00 89,00 89,00",
        "2 Motoröl 5W30 5,00 l 14,90 74,50",
        "3 0986452041 Ölfilter 1 Stk 12,50 12,50",
        "Nettobetrag 176,00",
        "MwSt 19,00 % 33,44",
        "Gesamtbetrag 209,44 EUR",
        "Zahlbar ohne Abzug bis 28.02.2026",
    )

    @Test
    fun `Werkstattrechnung mit Nettopositionen`() {
        val r = InvoiceParser.parse(workshop, today)
        assertEquals("Autohaus Müller GmbH", r.vendor)
        assertEquals("2026-00123", r.invoiceNumber)
        assertEquals(LocalDate.of(2026, 2, 14), r.date)
        assertEquals(123456, r.odometerKm)
        assertEquals(17600L, r.netCents)
        assertEquals(3344L, r.vatCents)
        assertEquals(20944L, r.grossCents)
        assertEquals(Execution.WORKSHOP, r.execution)
        assertEquals(CostCategory.SERVICE, r.category)
        assertEquals(listOf("Ölwechsel Arbeitslohn", "Motoröl 5W30", "Ölfilter"), r.items.map { it.description })
        assertEquals("0986452041", r.items[2].partNumber)
        assertEquals(listOf(1.0, 5.0, 1.0), r.items.map { it.quantity })
        // Positionen stehen netto auf der Rechnung und werden auf den Bruttobetrag umgerechnet.
        assertTrue(r.itemsConvertedToGross)
        assertEquals(20944L, r.items.sumOf { it.totalCents })
        assertEquals(8866L, r.items[1].totalCents)
        assertFalse("items" in r.unsure)
    }

    @Test
    fun `Teilerechnung brutto vom Versandhandel`() {
        val r = InvoiceParser.parse(
            listOf(
                "kfzteile24 GmbH",
                "Rechnung",
                "Rechnungsnummer: RE12345678",
                "Datum: 03.05.2026",
                "Artikel Menge Preis Summe",
                "Bremsscheibe vorne ATE 24.0125-0158.1 2 39,95 79,90",
                "Bremsbeläge vorne 1 34,90 34,90",
                "Versandkosten 5,95",
                "Summe 120,75 EUR",
                "enthaltene MwSt. 19 % 19,28 EUR",
            ),
            today,
        )
        assertEquals("kfzteile24 GmbH", r.vendor)
        assertEquals("RE12345678", r.invoiceNumber)
        assertEquals(LocalDate.of(2026, 5, 3), r.date)
        assertEquals(12075L, r.grossCents)
        assertEquals(1928L, r.vatCents)
        assertEquals(Execution.DIY, r.execution)
        assertEquals(3, r.items.size)
        assertEquals(2.0, r.items[0].quantity, 0.0001)
        assertEquals(7990L, r.items[0].totalCents)
        assertFalse(r.itemsConvertedToGross)
        assertFalse("items" in r.unsure)
    }

    @Test
    fun `Kassenbon ohne Tabellenkopf`() {
        val r = InvoiceParser.parse(
            listOf(
                "Reifen Schmidt",
                "Am Markt 2",
                "38440 Wolfsburg",
                "Tel. 05361 123456",
                "21.10.2026 09:14",
                "Radwechsel 4 x 10,00 40,00",
                "Einlagerung Sommerreifen 49,00",
                "SUMME EUR 89,00",
                "A 19% Netto 74,79 MwSt 14,21 Brutto 89,00",
                "girocard",
            ),
            today,
        )
        assertEquals("Reifen Schmidt", r.vendor)
        assertEquals(LocalDate.of(2026, 10, 21), r.date)
        assertEquals(8900L, r.grossCents)
        assertEquals(1421L, r.vatCents)
        assertEquals(CostCategory.TIRES, r.category)
        assertEquals(listOf("Radwechsel", "Einlagerung Sommerreifen"), r.items.map { it.description })
        assertEquals(4.0, r.items[0].quantity, 0.0001)
    }

    @Test
    fun `Positionen die nicht aufgehen sind unsicher`() {
        val r = InvoiceParser.parse(listOf("Werkstatt Meier", "12.01.2026", "Bremsen erneuert 250,00", "Gesamtbetrag 399,00"), today)
        assertEquals(39900L, r.grossCents)
        assertTrue("items" in r.unsure)
        assertEquals(CostCategory.REPAIR, r.category)
    }

    @Test
    fun `Leerer Text ergibt leere Rechnung`() {
        assertTrue(InvoiceParser.parse(emptyList(), today).isEmpty)
    }
}
