package de.blechakte.domain

import de.blechakte.domain.ocr.InsuranceParser
import de.blechakte.domain.ocr.TaxNoticeParser
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrInsuranceTaxTest {

    @Test
    fun `Auswahl beim Uebernehmen gilt fuer alle Belegarten`() {
        val start = LocalDate.of(2026, 1, 1)
        val end = LocalDate.of(2026, 12, 31)
        val insurance = de.blechakte.domain.ocr.InsuranceDocument(
            insurer = "HUK", contractNumber = "123", periodStart = start, periodEnd = end, premiumCents = 50_000,
        )
        val tax = de.blechakte.domain.ocr.TaxNotice(periodStart = start, periodEnd = end, amountCents = 12_000, reference = "K-1")
        val invoice = de.blechakte.domain.ocr.Invoice(
            vendor = "ATU", grossCents = 20_000, vatCents = 3_193,
            items = listOf(de.blechakte.domain.ocr.InvoiceItem("Ölwechsel", totalCents = 20_000)),
        )
        val fuel = de.blechakte.domain.ocr.FuelReceipt(station = "Aral", quantity = 40.0, unit = EnergyUnit.LITER, totalCents = 7_000)
        // Jeder Wert der Karte hat einen eigenen Schlüssel; mit allen Haken bleibt alles erhalten.
        listOf(insurance.fields(), tax.fields(), invoice.fields(), fuel.fields()).forEach { fields ->
            assertEquals(fields.size, fields.map { it.key }.toSet().size)
        }
        assertEquals(insurance, insurance.only(insurance.fields().map { it.key }.toSet()))
        assertEquals(tax, tax.only(tax.fields().map { it.key }.toSet()))
        assertEquals(invoice, invoice.only(invoice.fields().map { it.key }.toSet()))
        assertEquals(fuel, fuel.only(fuel.fields().map { it.key }.toSet()))

        // Abgehakte Werte gelten als nicht erkannt; der Zeitraum geht nur als Ganzes.
        val i = insurance.only(setOf("insurer", "premiumCents"))
        assertEquals("HUK", i.insurer)
        assertNull(i.contractNumber)
        assertNull(i.periodStart)
        assertNull(i.periodEnd)
        assertEquals(12_000L, tax.only(setOf("amountCents")).amountCents)
        assertNull(tax.only(setOf("amountCents")).periodStart)
        assertTrue(invoice.only(setOf("vendor")).items.isEmpty())
        assertNull(fuel.only(setOf("station")).unit)
        assertEquals(EnergyUnit.LITER, fuel.only(setOf("quantity")).unit)
    }
    private fun ins(vararg rows: String) = InsuranceParser.parse(rows.toList())
    private fun tax(vararg rows: String) = TaxNoticeParser.parse(rows.toList())

    // ---- Policen und Beitragsrechnungen ----

    @Test
    fun `police huk mit vollkasko jaehrlich`() {
        val d = ins(
            "HUK-COBURG Versicherungsgruppe",
            "Versicherungsschein-Nr.: 123/456789-A",
            "Kfz-Haftpflicht- und Vollkaskoversicherung",
            "Versicherungsbeginn 01.01.2026",
            "Ablauf 01.01.2027",
            "Kfz-Haftpflicht SF 12",
            "Vollkasko SF 10",
            "Selbstbeteiligung Vollkasko 500 EUR, Teilkasko 150 EUR",
            "Zahlweise: jährlich",
            "Jahresbeitrag 456,78 EUR",
        )
        assertEquals("HUK-COBURG", d.insurer)
        assertEquals("123/456789-A", d.contractNumber)
        assertEquals(Coverage.COMPREHENSIVE, d.coverage)
        assertEquals("SF 12", d.sfLiability)
        assertEquals("SF 10", d.sfComprehensive)
        assertEquals(15000L, d.deductiblePartialCents)
        assertEquals(50000L, d.deductibleFullCents)
        assertEquals(LocalDate.of(2026, 1, 1), d.periodStart)
        assertEquals(LocalDate.of(2026, 12, 31), d.periodEnd)
        assertEquals(PaymentInterval.YEARLY, d.interval)
        assertEquals(45678L, d.premiumCents)
        assertTrue(d.unsure.isEmpty())
        assertFalse(d.isEmpty)
    }

    @Test
    fun `beitragsrechnung allianz teilkasko halbjaehrlich`() {
        val d = ins(
            "Allianz Versicherungs-AG",
            "Beitragsrechnung",
            "Vertragsnummer KR 123456789",
            "Kfz-Versicherung Teilkasko",
            "Vollkasko: nicht versichert",
            "Beitragszeitraum 01.07.2026 – 01.01.2027",
            "Zahlungsweise: halbjährlich",
            "SB Teilkasko: 150,00 €",
            "Beitrag für den Zeitraum 245,30 EUR",
        )
        assertEquals("Allianz", d.insurer)
        assertEquals("KR 123456789", d.contractNumber)
        assertEquals(Coverage.PARTIAL, d.coverage)
        assertEquals(15000L, d.deductiblePartialCents)
        assertNull(d.deductibleFullCents)
        assertEquals(LocalDate.of(2026, 7, 1), d.periodStart)
        assertEquals(LocalDate.of(2026, 12, 31), d.periodEnd)
        assertEquals(PaymentInterval.HALF_YEARLY, d.interval)
        assertEquals(24530L, d.premiumCents)
        assertNull(d.sfLiability)
    }

    @Test
    fun `online police verti monatlich mit sf bruch`() {
        val d = ins(
            "Verti Versicherung AG",
            "Ihre Versicherungsscheinnummer: VS 4711 0815",
            "Versicherungsumfang: Vollkasko mit 300 EUR Selbstbeteiligung, Teilkasko mit 150 EUR",
            "SF-Klasse Haftpflicht: ½",
            "SF-Klasse Vollkasko: 3",
            "Versicherungszeitraum vom 15.03.2026 bis 14.03.2027",
            "Zahlweise: monatlich",
            "Monatsbeitrag inkl. Versicherungsteuer",
            "Beitrag 38,90 EUR",
        )
        assertEquals("Verti", d.insurer)
        assertEquals("VS 4711 0815", d.contractNumber)
        assertEquals(Coverage.COMPREHENSIVE, d.coverage)
        assertEquals("SF ½", d.sfLiability)
        assertEquals("SF 3", d.sfComprehensive)
        assertEquals(30000L, d.deductibleFullCents)
        assertEquals(15000L, d.deductiblePartialCents)
        assertEquals(LocalDate.of(2026, 3, 15), d.periodStart)
        assertEquals(LocalDate.of(2027, 3, 14), d.periodEnd)
        assertEquals(PaymentInterval.MONTHLY, d.interval)
        assertEquals(3890L, d.premiumCents)
    }

    @Test
    fun `police ergo vierteljaehrlich nur beginn und sf ohne zuordnung`() {
        val d = ins(
            "ERGO Direkt – Ihre Kfz-Versicherung",
            "VSNR 98 765 432 1",
            "SF 5",
            "SB VK 500 / TK 150",
            "Beginn 01.04.2026",
            "vierteljährlich",
            "Zu zahlender Beitrag 112,45 EUR",
        )
        assertEquals("ERGO", d.insurer)
        assertEquals("98 765 432 1", d.contractNumber)
        assertEquals("SF 5", d.sfLiability)
        assertTrue("sfLiability" in d.unsure)
        assertEquals(50000L, d.deductibleFullCents)
        assertEquals(15000L, d.deductiblePartialCents)
        assertEquals(LocalDate.of(2026, 4, 1), d.periodStart)
        assertEquals(LocalDate.of(2027, 3, 31), d.periodEnd)
        assertTrue("periodEnd" in d.unsure)
        assertEquals(PaymentInterval.QUARTERLY, d.interval)
        assertEquals(11245L, d.premiumCents)
    }

    @Test
    fun `nichts erkannt ist leer`() {
        val d = ins("Lorem ipsum", "Rechnung Nr. 5", "Summe 12,00 EUR")
        assertTrue(d.isEmpty)
        assertTrue(d.fields().isEmpty())
        assertTrue(ins().isEmpty)
    }

    // ---- Versicherer ----

    @Test
    fun `versicherer wortgrenzen und kanonische schreibweise`() {
        assertNull(ins("Taxameter Axalto").insurer)
        assertEquals("AXA", ins("Ihre AXA-Versicherung").insurer)
        assertEquals("HUK24", ins("HUK24 Autoversicherung").insurer)
        assertEquals("HUK-COBURG", ins("huk-coburg Allgemeine").insurer)
        assertEquals("R+V", ins("R+V Allgemeine Versicherung").insurer)
        assertEquals("Signal Iduna", ins("SIGNAL IDUNA Gruppe").insurer)
        assertEquals("CosmosDirekt", ins("cosmosdirekt Kfz").insurer)
        assertEquals("DA Direkt", ins("DA Direkt Versicherung").insurer)
        assertEquals("Sparkassen DirektVersicherung", ins("Sparkassen DirektVersicherung AG").insurer)
        assertEquals("Württembergische", ins("Württembergische Versicherung").insurer)
    }

    // ---- Vertragsnummer ----

    @Test
    fun `vertragsnummer varianten`() {
        assertEquals("99887766", ins("Versicherungsscheinnummer 99887766").contractNumber)
        assertEquals("12345", ins("Vertrags-Nr.: 12345").contractNumber)
        assertEquals("5/55", ins("VS-Nr. 5/55").contractNumber)
        assertEquals("0815 4711", ins("VSNR: 0815 4711 Seite 2").contractNumber)
        assertEquals("KR 123456789", ins("Versicherungsnummer: KR 123456789 vom 01.01.2026").contractNumber)
        assertEquals("777", ins("Vertragsnummer:", "777").contractNumber)
    }

    @Test
    fun `vertragsnummer ohne ziffer wird verworfen`() {
        assertNull(ins("Vertragsnummer: Kfz-Haftpflicht").contractNumber)
    }

    // ---- Deckung ----

    @Test
    fun `deckung vollkasko nicht versichert zaehlt nicht`() {
        assertEquals(Coverage.PARTIAL, ins("Teilkasko", "Vollkasko: nicht versichert").coverage)
        assertEquals(Coverage.PARTIAL, ins("Teilkasko", "Vollkasko entfällt").coverage)
        assertEquals(Coverage.LIABILITY, ins("Kfz-Haftpflicht", "Teilkasko nicht vereinbart", "Vollkasko: nein").coverage)
        assertEquals(Coverage.COMPREHENSIVE, ins("Vollkasko ohne Selbstbeteiligung").coverage)
        assertEquals(Coverage.LIABILITY, ins("Kfz-Haftpflichtversicherung").coverage)
    }

    // ---- SF-Klassen ----

    @Test
    fun `sf klassen schreibweisen`() {
        assertEquals("SF 12", ins("Haftpflicht SF 12").sfLiability)
        assertEquals("SF 12", ins("Haftpflicht SF12").sfLiability)
        assertEquals("SF 12", ins("Haftpflicht SF-Klasse 12").sfLiability)
        assertEquals("SF ½", ins("Haftpflicht SF ½").sfLiability)
        assertEquals("SF ½", ins("Haftpflicht SF 1/2").sfLiability)
        assertEquals("SF M", ins("Kfz-Haftpflicht SF M").sfLiability)
        assertEquals("SF S", ins("Kfz-Haftpflicht SF S").sfLiability)
        assertEquals("SF 0", ins("Kfz-Haftpflicht SF 0").sfLiability)
    }

    @Test
    fun `sf zuordnung ueber zeile und vorzeile`() {
        val one = ins("Haftpflicht SF 12 / Vollkasko SF 10")
        assertEquals("SF 12", one.sfLiability)
        assertEquals("SF 10", one.sfComprehensive)
        assertTrue(one.unsure.isEmpty())

        val two = ins("Vollkasko", "SF-Klasse 7")
        assertEquals("SF 7", two.sfComprehensive)
        assertNull(two.sfLiability)

        val kh = ins("KH: SF 20", "VK: SF 15")
        assertEquals("SF 20", kh.sfLiability)
        assertEquals("SF 15", kh.sfComprehensive)
    }

    @Test
    fun `sf ohne zuordnung ist haftpflicht und unsicher`() {
        val d = ins("SF 4")
        assertEquals("SF 4", d.sfLiability)
        assertTrue("sfLiability" in d.unsure)
    }

    @Test
    fun `sf nicht in anderen woertern`() {
        assertNull(ins("SF Sonderrabatt").sfLiability)
        assertTrue(ins("Beitragssatz 12").isEmpty)
    }

    // ---- Selbstbeteiligung ----

    @Test
    fun `selbstbeteiligung betragsformate`() {
        val a = ins("Selbstbeteiligung: Teilkasko 150,- EUR / Vollkasko 500,-")
        assertEquals(15000L, a.deductiblePartialCents)
        assertEquals(50000L, a.deductibleFullCents)

        val b = ins("SB Vollkasko 1.000,00 €")
        assertEquals(100000L, b.deductibleFullCents)
        assertNull(b.deductiblePartialCents)

        val c = ins("SB 150 EUR TK")
        assertEquals(15000L, c.deductiblePartialCents)
    }

    @Test
    fun `selbstbeteiligung aus vorzeile zugeordnet`() {
        val d = ins("Teilkasko", "Selbstbeteiligung 150 EUR")
        assertEquals(15000L, d.deductiblePartialCents)
        val e = ins("Selbstbeteiligung", "Vollkasko 300 EUR", "Teilkasko 150 EUR")
        assertEquals(30000L, e.deductibleFullCents)
        assertEquals(15000L, e.deductiblePartialCents)
    }

    @Test
    fun `selbstbeteiligung ohne zuordnung bleibt leer`() {
        val d = ins("Selbstbeteiligung 300 EUR")
        assertNull(d.deductibleFullCents)
        assertNull(d.deductiblePartialCents)
    }

    @Test
    fun `selbstbeteiligung kuerzel hinter dem betrag`() {
        val a = ins("SB 150 EUR TK, 500 EUR VK")
        assertEquals(15000L, a.deductiblePartialCents)
        assertEquals(50000L, a.deductibleFullCents)
        assertTrue(a.unsure.isEmpty())

        val b = ins("Selbstbeteiligung: 150 € Teilkasko / 500 € Vollkasko")
        assertEquals(15000L, b.deductiblePartialCents)
        assertEquals(50000L, b.deductibleFullCents)

        val c = ins("SB 500 EUR VK / 150 EUR TK")
        assertEquals(15000L, c.deductiblePartialCents)
        assertEquals(50000L, c.deductibleFullCents)
    }

    @Test
    fun `selbstbeteiligung kuerzel vor dem betrag bleibt`() {
        val a = ins("SB VK 500 / TK 150")
        assertEquals(15000L, a.deductiblePartialCents)
        assertEquals(50000L, a.deductibleFullCents)
        val b = ins("Vollkasko mit 500 EUR Selbstbeteiligung, Teilkasko mit 150 EUR")
        assertEquals(15000L, b.deductiblePartialCents)
        assertEquals(50000L, b.deductibleFullCents)
    }

    @Test
    fun `selbstbeteiligung ohne hinweis folgt der deckung unsicher`() {
        val t = ins("Kfz-Teilkasko", "Selbstbeteiligung 300 EUR")
        assertEquals(30000L, t.deductiblePartialCents)
        assertNull(t.deductibleFullCents)
        assertTrue("deductiblePartialCents" in t.unsure)
        assertFalse(t.fields().first { it.label == "SB Teilkasko" }.sure)

        val v = ins("Kfz-Vollkasko", "Selbstbeteiligung 300 EUR")
        assertEquals(30000L, v.deductibleFullCents)
        assertNull(v.deductiblePartialCents)
        assertTrue("deductibleFullCents" in v.unsure)

        val h = ins("Kfz-Haftpflicht", "Selbstbeteiligung 300 EUR")
        assertNull(h.deductibleFullCents)
        assertNull(h.deductiblePartialCents)
        assertTrue(h.unsure.isEmpty())
    }

    // ---- Zeitraum ----

    @Test
    fun `zeitraum vom bis unveraendert`() {
        val d = ins("Versicherung vom 01.01.2026 bis 31.12.2026")
        assertEquals(LocalDate.of(2026, 1, 1), d.periodStart)
        assertEquals(LocalDate.of(2026, 12, 31), d.periodEnd)
        assertTrue("periodEnd" !in d.unsure)
    }

    @Test
    fun `zeitraum ende am 01 01 wird auf 31 12 gekuerzt`() {
        val d = ins("Beitragszeitraum", "01.01.2026 – 01.01.2027")
        assertEquals(LocalDate.of(2026, 1, 1), d.periodStart)
        assertEquals(LocalDate.of(2026, 12, 31), d.periodEnd)
        val e = ins("Zeitraum 15.03.2026 - 15.03.2027")
        assertEquals(LocalDate.of(2027, 3, 14), e.periodEnd)
    }

    @Test
    fun `zeitraum nur beginn ergibt unsicheres ende`() {
        val d = ins("Versicherungsbeginn: 01.02.2026")
        assertEquals(LocalDate.of(2026, 2, 1), d.periodStart)
        assertEquals(LocalDate.of(2027, 1, 31), d.periodEnd)
        assertTrue("periodEnd" in d.unsure)
        assertFalse(d.fields().first { it.label == "Zeitraum" }.sure)
    }

    @Test
    fun `zeitraum nur ende leitet beginn ab`() {
        val a = ins("Ablauf 01.01.2027")
        assertEquals(LocalDate.of(2026, 1, 1), a.periodStart)
        assertEquals(LocalDate.of(2026, 12, 31), a.periodEnd)
        assertTrue("periodStart" in a.unsure)
        assertTrue("periodEnd" in a.unsure)

        val b = ins("Versicherungsschutz bis 31.12.2026")
        assertEquals(LocalDate.of(2026, 1, 1), b.periodStart)
        assertEquals(LocalDate.of(2026, 12, 31), b.periodEnd)
        assertFalse(b.fields().first { it.label == "Zeitraum" }.sure)
    }

    @Test
    fun `zeitraum ende aus kuendigungszeile zaehlt nicht`() {
        assertNull(ins("Kündigung bis 30.09.2026 möglich").periodEnd)
        assertNull(ins("Beitrag fällig bis 15.01.2026").periodStart)
    }

    // ---- Zahlweise ----

    @Test
    fun `zahlweise halbjaehrlich ist nicht jaehrlich`() {
        assertEquals(PaymentInterval.HALF_YEARLY, ins("Zahlweise halbjährlich").interval)
        assertEquals(PaymentInterval.HALF_YEARLY, ins("Beitrag 1/2-jährlich 100,00 EUR").interval)
        assertEquals(PaymentInterval.QUARTERLY, ins("Zahlweise 1/4-jährlich").interval)
        assertEquals(PaymentInterval.YEARLY, ins("jährliche Zahlweise").interval)
        assertEquals(PaymentInterval.MONTHLY, ins("Zahlungsweise: monatlich").interval)
    }

    @Test
    fun `zahlweise kuendigungszeile bestimmt nie`() {
        val a = ins("Zahlweise: monatlich", "Kündigungsfrist jährlich zum Ablauf")
        assertEquals(PaymentInterval.MONTHLY, a.interval)
        assertNull(ins("Kündigungsfrist: jährlich", "Zahlweise").interval)
        assertNull(ins("Kündigung jährlich zum 30.11.").interval)
        // Auch die Folgezeile einer Zahlweise-Zeile darf keine Kündigungszeile sein.
        assertNull(ins("Zahlweise", "Kündigung jährlich möglich").interval)
    }

    @Test
    fun `zahlweise ohne schluesselwort ist unsicher`() {
        val a = ins("Beitrag vierteljährlich 100,00 EUR")
        assertEquals(PaymentInterval.QUARTERLY, a.interval)
        assertTrue("interval" in a.unsure)
        assertFalse(a.fields().first { it.label == "Zahlweise" }.sure)
        val b = ins("Zahlweise: jährlich")
        assertEquals(PaymentInterval.YEARLY, b.interval)
        assertTrue("interval" !in b.unsure)
    }

    @Test
    fun `zahlweise ohne kuendigungshinweis`() {
        assertNull(ins("Der Vertrag ist jährlich kündbar").interval)
        assertNull(ins("Jahresbeitrag 100,00 EUR").interval)
    }

    // ---- Beitrag ----

    @Test
    fun `beitrag rangfolge der schluesselwoerter`() {
        assertEquals(13000L, ins("Beitrag 100,00 EUR", "Gesamtbeitrag 120,00 EUR", "Jahresbeitrag 130,00 EUR").premiumCents)
        assertEquals(9999L, ins("Beitrag 10,00 EUR", "Gesamtbetrag 99,99 EUR").premiumCents)
        assertEquals(10199L, ins("Beitrag inkl. 19 % Versicherungsteuer 101,99 EUR").premiumCents)
        assertEquals(20000L, ins("Zu zahlen", "200,00 EUR").premiumCents)
    }

    @Test
    fun `beitrag ohne nachkommastellen mit waehrung`() {
        assertEquals(45600L, ins("Jahresbeitrag 456 EUR").premiumCents)
        assertEquals(45600L, ins("Beitrag: 456,- €").premiumCents)
        assertEquals(45600L, ins("Beitrag 456,-- Euro").premiumCents)
        assertEquals(123400L, ins("Gesamtbeitrag EUR 1.234").premiumCents)
        assertEquals(123400L, ins("Jahresbeitrag 1.234,- EUR").premiumCents)
        assertEquals(45600L, ins("Zu zahlen", "456 EUR").premiumCents)
    }

    @Test
    fun `beitrag ganze zahl ohne waehrung ist kein betrag`() {
        assertNull(ins("Beitrag 2026").premiumCents)
        assertNull(ins("Beitragssatz 30 %").premiumCents)
        assertNull(ins("Beitrag 30 %").premiumCents)
        assertNull(ins("Beitrag SF 12 Vertrag 4711").premiumCents)
        assertNull(ins("Beitrag für 2026").premiumCents)
    }

    @Test
    fun `beitrag mit nachkommastellen hat vorrang`() {
        assertEquals(12345L, ins("Beitrag 2026 EUR 123,45").premiumCents)
        assertEquals(12345L, ins("Jahresbeitrag 456 EUR, davon 123,45 EUR Steuer").premiumCents)
    }

    @Test
    fun `beitrag ohne schluesselwort wird nicht geraten`() {
        assertNull(ins("Summe 12,00 EUR", "Rechnungsbetrag 50,00 EUR").premiumCents)
    }

    // ---- Vorschlagsfelder ----

    @Test
    fun `felder tragen deutsche beschriftung`() {
        val d = ins(
            "Allianz",
            "Vollkasko SF 10",
            "Versicherungsbeginn 01.01.2026",
            "Ablauf 01.01.2027",
            "Jahresbeitrag 456,78 EUR",
        )
        val f = d.fields().associate { it.label to it.value }
        assertEquals("Allianz", f["Versicherer"])
        assertEquals("Vollkasko", f["Deckung"])
        assertEquals("SF 10", f["SF Vollkasko"])
        assertEquals("01.01.2026 – 31.12.2026", f["Zeitraum"])
        assertEquals("456,78 €", f["Beitrag"])
        assertNull(f["Vertragsnummer"])
    }

    // ---- Kfz-Steuerbescheide ----

    @Test
    fun `steuerbescheid mit zeit ab und kassenzeichen`() {
        val t = tax(
            "Hauptzollamt Hannover",
            "Dienstsitz Garbsen",
            "Bescheid über Kraftfahrzeugsteuer",
            "Datum: 12.02.2026",
            "Kassenzeichen: K 1234.5678.9012",
            "Amtliches Kennzeichen: H-AB 1234",
            "Die Steuer wird für die Zeit ab dem 01.03.2026 festgesetzt auf 284,00 EUR jährlich.",
        )
        assertEquals(LocalDate.of(2026, 3, 1), t.periodStart)
        assertEquals(LocalDate.of(2027, 2, 28), t.periodEnd)
        assertEquals(28400L, t.amountCents)
        assertEquals(LocalDate.of(2026, 2, 12), t.noticeDate)
        assertEquals("K 1234.5678.9012", t.reference)
        assertEquals("H-AB 1234", t.licensePlate)
        assertTrue(t.unsure.isEmpty())
        assertFalse(t.isEmpty)
    }

    @Test
    fun `steuerbescheid mit zeitraum und jahressteuer`() {
        val t = tax(
            "Kraftfahrzeugsteuerbescheid",
            "Hauptzollamt Stuttgart",
            "Bescheid vom 05.01.2026",
            "Kassenzeichen K123456789012",
            "Kennzeichen S AB 12E",
            "Steuerpflicht für die Zeit vom 01.01.2026 bis 31.12.2026",
            "Jahressteuer: 1.234,56 EUR",
        )
        assertEquals(LocalDate.of(2026, 1, 1), t.periodStart)
        assertEquals(LocalDate.of(2026, 12, 31), t.periodEnd)
        assertEquals(123456L, t.amountCents)
        assertEquals(LocalDate.of(2026, 1, 5), t.noticeDate)
        assertEquals("K123456789012", t.reference)
        assertEquals("S-AB 12E", t.licensePlate)
        assertTrue(t.unsure.isEmpty())
    }

    @Test
    fun `steuerbescheid ohne schluesselwoerter ist teils unsicher`() {
        val t = tax(
            "Hauptzollamt Itzehoe",
            "12.02.2026",
            "Kfz-Steuer",
            "Kennzeichen HH-XY 99",
            "ab 01.03.2026",
            "Steuer 284 EUR jährlich",
        )
        assertEquals(LocalDate.of(2026, 3, 1), t.periodStart)
        assertEquals(LocalDate.of(2027, 2, 28), t.periodEnd)
        assertEquals(28400L, t.amountCents)
        assertTrue("amountCents" in t.unsure)
        assertEquals(LocalDate.of(2026, 2, 12), t.noticeDate)
        assertTrue("noticeDate" in t.unsure)
        assertEquals("HH-XY 99", t.licensePlate)
    }

    @Test
    fun `steuerbescheid betrag ohne nachkommastellen und beginn als erstes datum`() {
        val t = tax("Bescheid", "01.03.2026", "Die Steuer beträgt 284 EUR", "für die Zeit ab 01.03.2026")
        assertEquals(28400L, t.amountCents)
        assertEquals(LocalDate.of(2026, 3, 1), t.periodStart)
        // Erstes Datum ist der Zeitraumbeginn und daher kein Datum des Bescheids.
        assertNull(t.noticeDate)
    }

    @Test
    fun `steuerbescheid kurzes kassenzeichen`() {
        assertEquals("1234", tax("Kassenzeichen: 1234").reference)
        assertEquals("K 5678", tax("Kassenzeichen K 5678").reference)
        assertEquals("98765", tax("Kassenzeichen", "98765").reference)
        assertNull(tax("Kassenzeichen: 123").reference)
    }

    @Test
    fun `steuerbescheid kassenzeichen nie datum oder betrag`() {
        assertNull(tax("Kassenzeichen: 12.02.2026").reference)
        assertNull(tax("Kassenzeichen", "12.02.2026").reference)
        assertNull(tax("Kassenzeichen 284,00 EUR").reference)
        assertNull(tax("Kassenzeichen 1234 EUR").reference)
        assertNull(tax("Kassenzeichen: 1.234,56").reference)
        assertNull(tax("Kassenzeichen 1234,- €").reference)
        assertNull(tax("Kassenzeichen", "284,00 €").reference)
    }

    @Test
    fun `steuerbescheid betragsformate hinter schluesselwort`() {
        for (v in listOf("284 EUR", "284,00 €", "EUR 284,00", "284,- Euro", "EUR 284", "€ 284", "284,-- €")) {
            assertEquals("Jahressteuer $v", 28400L, tax("Jahressteuer $v").amountCents)
            assertEquals("Steuer betraegt $v", 28400L, tax("Die Steuer beträgt $v").amountCents)
            assertEquals("festgesetzt auf $v", 28400L, tax("Die Steuer wird festgesetzt auf $v").amountCents)
        }
        assertEquals(28400L, tax("Steuer", "EUR 284,00 jährlich").amountCents)
        assertEquals(123400L, tax("Jahressteuer 1.234 EUR").amountCents)
        assertNull(tax("Die Steuer beträgt 284").amountCents)
    }

    @Test
    fun `steuerbescheid kennzeichen mit bindestrich und h`() {
        assertEquals("M-X 7H", tax("Kennzeichen: M-X 7 H").licensePlate)
        assertEquals("B-CD 12", tax("Kennzeichen", "B CD 12").licensePlate)
    }

    @Test
    fun `steuerbescheid nichts erkannt ist leer`() {
        val t = tax("Hauptzollamt", "Vielen Dank für Ihr Vertrauen")
        assertTrue(t.isEmpty)
        assertTrue(t.fields().isEmpty())
    }

    @Test
    fun `steuerbescheid felder`() {
        val f = tax(
            "Kassenzeichen K 1234.5678.9012",
            "Kennzeichen H-AB 1234",
            "Die Steuer beträgt 284,00 EUR",
            "ab dem 01.03.2026",
        ).fields().associate { it.label to it.value }
        assertEquals("01.03.2026 – 28.02.2027", f["Zeitraum"])
        assertEquals("284,00 €", f["Betrag"])
        assertEquals("K 1234.5678.9012", f["Kassenzeichen"])
        assertEquals("H-AB 1234", f["Kennzeichen"])
        assertNull(f["Datum des Bescheids"])
    }
}
