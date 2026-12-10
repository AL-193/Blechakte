package de.blechakte.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FormatsAndCsvTest {

    @Test
    fun `Zahlen eingeben`() {
        assertEquals(1.789, Formats.parseDecimal("1,789")!!, 1e-9)
        assertEquals(1.789, Formats.parseDecimal("1.789")!!, 1e-9)
        assertEquals(1234.56, Formats.parseDecimal("1.234,56")!!, 1e-9)
        assertEquals(64.5, Formats.parseDecimal(" 64,50 € ")!!, 1e-9)
        assertNull(Formats.parseDecimal(""))
        assertNull(Formats.parseDecimal("1.2.3"))
        assertEquals(6450L, Formats.parseCents("64,50"))
        assertEquals(1789L, Formats.parseMilli("1,789"))
        assertEquals(123456, Formats.parseInt("123.456"))
        assertEquals(LocalDate.of(2026, 11, 10), Formats.parseDate("10.11.2026"))
    }

    @Test
    fun `Zahlen ausgeben`() {
        assertEquals("64,50", Formats.centsPlain(6450))
        assertEquals("-0,05", Formats.centsPlain(-5))
        assertEquals("1.234,56 €", Formats.euro(123456))
        assertEquals("1,789", Formats.milliPlain(1789))
        assertEquals("123.456 km", Formats.km(123456))
        assertEquals("45,50", Formats.decimal(45.5, 2))
    }

    @Test
    fun `CSV für deutsches Excel`() {
        val entries = listOf(
            LedgerEntry(
                id = "1", vehicleId = "v", kind = EntryKind.FUEL, date = LocalDate.of(2026, 11, 10),
                odometerKm = 123456, title = "Aral; Hauptstraße", amountCents = 6450, quantity = 36.05,
                unit = EnergyUnit.LITER, unitPriceMilli = 1789, paymentMethod = PaymentMethod.FUEL_CARD,
                fuelCard = "UTA", excludeFromCosts = true, note = "Sagte \"voll\"", trailer = TrailerUse.PARTLY,
            ),
        )
        val csv = CsvExport.write(entries, mapOf("v" to CsvExport.VehicleInfo("Bulli", "B-AB 123")))
        assertTrue(csv.startsWith(CsvExport.BOM))
        val lines = csv.removePrefix(CsvExport.BOM).split("\r\n")
        assertEquals(CsvExport.header.joinToString(";"), lines[0])
        assertEquals(
            "10.11.2026;Bulli;B-AB 123;Tankung;Tankung;\"Aral; Hauptstraße\";123456;36,05;l;1,789;64,50;ja;" +
                "Tankkarte;UTA;ja;;;\"Sagte \"\"voll\"\"\";;;teilweise",
            lines[1],
        )
    }

    @Test
    fun `CSV entschärft Formeln, lässt negative Zahlen`() {
        assertEquals("'=HYPERLINK(\"x\")", CsvExport.escape("=HYPERLINK(\"x\")").removeSurrounding("\"").replace("\"\"", "\""))
        assertEquals("-12,50", CsvExport.escape("-12,50"))
        assertEquals("'-rm", CsvExport.escape("-rm"))
        assertEquals("'@foo", CsvExport.escape("@foo"))
    }

    @Test
    fun `Tankkarten-Auswahl enthält Voreinstellungen und eigene Karten`() {
        assertEquals(listOf("UTA", "DKV", "Firmenkreditkarte", "Sonstiges"), FuelCards.options(emptyList()))
        assertEquals(
            listOf("UTA", "DKV", "Firmenkreditkarte", "Aral Card", "Shell Card", "Sonstiges"),
            FuelCards.options(listOf("uta", "Shell Card", " shell card", "Aral Card", "")),
        )
    }

    @Test
    fun `Suche über Text und Filter`() {
        val a = LedgerEntry(
            id = "a", vehicleId = "v1", kind = EntryKind.COST, date = LocalDate.of(2026, 3, 1), odometerKm = 1,
            title = "ATU", amountCents = 12_000, category = CostCategory.TIRES, execution = Execution.WORKSHOP,
            lineItemsText = "Winterreifen Michelin", attachmentNames = listOf("rechnung.pdf"),
        )
        val b = LedgerEntry(
            id = "b", vehicleId = "v2", kind = EntryKind.FUEL, date = LocalDate.of(2026, 4, 1), odometerKm = 2,
            title = "Shell", amountCents = 5_000, paymentMethod = PaymentMethod.FUEL_CARD, fuelCard = "UTA",
        )
        val all = listOf(a, b)
        assertEquals(listOf("b", "a"), Search.apply(all, SearchFilter()).map { it.id })
        assertEquals(listOf("a"), Search.apply(all, SearchFilter(text = "michelin")).map { it.id })
        assertEquals(listOf("b"), Search.apply(all, SearchFilter(fuelCard = "uta")).map { it.id })
        assertEquals(listOf("a"), Search.apply(all, SearchFilter(onlyWithAttachment = true)).map { it.id })
        assertEquals(listOf("a"), Search.apply(all, SearchFilter(minCents = 10_000)).map { it.id })
        assertEquals(listOf("b"), Search.apply(all, SearchFilter(vehicleIds = setOf("v2"))).map { it.id })
        assertEquals(emptyList<String>(), Search.apply(all, SearchFilter(text = "michelin shell")).map { it.id })
    }
}
