package de.blechakte.domain.ocr

import de.blechakte.domain.EnergyUnit
import de.blechakte.domain.Formats
import de.blechakte.domain.PaymentMethod
import java.time.LocalDate
import kotlin.math.abs

/** Aus einem Tankbeleg gelesene Werte. Nicht erkannte Felder sind null. */
data class FuelReceipt(
    val station: String? = null,
    val address: String? = null,
    val date: LocalDate? = null,
    val unit: EnergyUnit? = null,
    /** Sorte laut Beleg, z. B. „Super E10“. */
    val fuelLabel: String? = null,
    val quantity: Double? = null,
    val unitPriceMilli: Long? = null,
    val totalCents: Long? = null,
    val payment: PaymentMethod? = null,
    val fuelCard: String? = null,
    val odometerKm: Int? = null,
    /** Namen der Felder, bei denen die Erkennung unsicher ist. */
    val unsure: Set<String> = emptySet(),
) {
    val isEmpty: Boolean get() = copy(unsure = emptySet()) == FuelReceipt()

    fun fields(): List<OcrField> = listOfNotNull(
        station?.let { OcrField("Tankstelle", it, "station" !in unsure, "station") },
        address?.let { OcrField("Adresse", it, "address" !in unsure, "address") },
        date?.let { OcrField("Datum", Formats.date(it), "date" !in unsure, "date") },
        fuelLabel?.let { OcrField("Sorte", it, key = "fuelLabel") },
        quantity?.let { OcrField("Menge", "${Formats.decimal(it, 2)} ${(unit ?: EnergyUnit.LITER).label}", "quantity" !in unsure, "quantity") },
        unitPriceMilli?.let { OcrField("Preis", "${Formats.milliPlain(it)} €/${(unit ?: EnergyUnit.LITER).label}", "unitPriceMilli" !in unsure, "unitPriceMilli") },
        totalCents?.let { OcrField("Gesamt", Formats.euro(it), "totalCents" !in unsure, "totalCents") },
        payment?.let { OcrField("Zahlart", if (fuelCard != null) "${it.label} $fuelCard" else it.label, key = "payment") },
        odometerKm?.let { OcrField("km-Stand", Formats.km(it), key = "odometerKm") },
    )

    /** Nur die angehakten Werte ([OcrField.key]); alle anderen gelten als nicht erkannt. */
    fun only(keys: Set<String>): FuelReceipt = FuelReceipt(
        station = station.takeIf { "station" in keys },
        address = address.takeIf { "address" in keys },
        date = date.takeIf { "date" in keys },
        // Die Einheit gehört zu Menge und Preis: ohne beide wird sie nicht übernommen.
        unit = unit.takeIf { "quantity" in keys || "unitPriceMilli" in keys },
        fuelLabel = fuelLabel.takeIf { "fuelLabel" in keys },
        quantity = quantity.takeIf { "quantity" in keys },
        unitPriceMilli = unitPriceMilli.takeIf { "unitPriceMilli" in keys },
        totalCents = totalCents.takeIf { "totalCents" in keys },
        payment = payment.takeIf { "payment" in keys },
        fuelCard = fuelCard.takeIf { "payment" in keys },
        odometerKm = odometerKm.takeIf { "odometerKm" in keys },
        unsure = unsure,
    )
}

/**
 * Liest Tankbelege regelbasiert. Kern ist die Rechenprobe Menge × Preis = Betrag: Passen drei Zahlen
 * des Belegs so zusammen, sind sie sicher erkannt, egal wie die Kette den Beleg aufbaut.
 */
object FuelReceiptParser {
    private val brands = listOf(
        "TotalEnergies" to Regex("""(?i)\btotal\s?energies\b"""),
        "Aral" to Regex("""(?i)\baral\b"""),
        "Shell" to Regex("""(?i)\bshell\b"""),
        "Esso" to Regex("""(?i)\besso\b"""),
        "Total" to Regex("""(?i)\btotal\s+(tankstelle|station|deutschland)"""),
        "JET" to Regex("""\bJET\b|(?i)\bjet[- ]tankstelle"""),
        "star" to Regex("""(?i)\bstar[- ]tankstelle|\borlen\b"""),
        "AVIA" to Regex("""(?i)\bavia\b"""),
        "Agip" to Regex("""(?i)\bagip\b|\beni\s+(station|tankstelle)"""),
        "HEM" to Regex("""\bHEM\b"""),
        "OMV" to Regex("""\bOMV\b"""),
        "Westfalen" to Regex("""(?i)\bwestfalen\s?(tankstelle|ag)\b"""),
        "bft" to Regex("""\bbft\b|\bBFT\b"""),
        "Raiffeisen" to Regex("""(?i)\braiffeisen"""),
        "Tamoil" to Regex("""(?i)\btamoil\b"""),
        "Q1" to Regex("""\bQ1\b"""),
        "CLASSIC" to Regex("""(?i)\bclassic\s?tankstelle"""),
        "Hoyer" to Regex("""(?i)\bhoyer\b"""),
        "SB-Tank" to Regex("""(?i)\bsb[- ]tank\b"""),
        "OIL!" to Regex("""\bOIL!"""),
        "Sprint" to Regex("""(?i)\bsprint\s?tank"""),
        "team" to Regex("""(?i)\bteam\s?(tankstelle|energie)"""),
        "Globus" to Regex("""(?i)\bglobus\b"""),
        "EnBW" to Regex("""\bEnBW\b"""),
        "IONITY" to Regex("""(?i)\bionity\b"""),
        "Tesla Supercharger" to Regex("""(?i)\bsupercharger\b"""),
    )

    private val fuelLabels = listOf(
        "Super Plus" to Regex("""(?i)\bsuper\s?plus\b"""),
        "Super E10" to Regex("""(?i)\b(super\s?)?e\s?10\b"""),
        "Super E5" to Regex("""(?i)\bsuper\s?(e\s?5|95)\b"""),
        "Ultimate Diesel" to Regex("""(?i)\bultimate\s+diesel\b"""),
        "V-Power Diesel" to Regex("""(?i)\bv[- ]?power\s+diesel\b"""),
        "V-Power" to Regex("""(?i)\bv[- ]?power\b"""),
        "Ultimate" to Regex("""(?i)\bultimate\b"""),
        "Diesel" to Regex("""(?i)\bdiesel\b"""),
        "Autogas (LPG)" to Regex("""(?i)\bautogas\b|\bLPG\b"""),
        "Erdgas (CNG)" to Regex("""(?i)\berdgas\b|\bCNG\b"""),
        "Super" to Regex("""(?i)\bsuper\b"""),
    )

    private val fuelCards = listOf(
        "UTA" to Regex("""\bUTA\b"""),
        "DKV" to Regex("""\bDKV\b"""),
        "Shell Card" to Regex("""(?i)\b(euro)?shell\s?card\b"""),
        "Aral Card" to Regex("""(?i)\baral\s?(plus\s?|fuel\s?&?\s?charge\s?)?card\b"""),
        "Routex" to Regex("""(?i)\broutex\b"""),
        "Novofleet" to Regex("""(?i)\bnovofleet\b"""),
        "LogPay" to Regex("""(?i)\blogpay\b"""),
        "TotalEnergies Card" to Regex("""(?i)\btotal(energies)?\s?(fleet\s?)?card\b"""),
        "Esso Card" to Regex("""(?i)\besso\s?card\b"""),
        "Westfalen Service Card" to Regex("""(?i)\bwestfalen\s?service\s?card\b"""),
        "Hoyer Card" to Regex("""(?i)\bhoyer\s?card\b"""),
        "Eurowag" to Regex("""(?i)\beurowag\b"""),
        "E100" to Regex("""\bE100\b"""),
        "AS24" to Regex("""\bAS\s?24\b"""),
    )

    private val debit = Regex("""(?i)\bgirocard\b|\bec[- ]?(karte|cash|zahlung)\b|\bmaestro\b|\bv\s?pay\b|\bdebit\b|\blastschrift\b|\bELV\b""")
    private val credit = Regex("""(?i)\bvisa\b|\bmaster\s?card\b|\bamerican express\b|\bamex\b|\bkreditkarte\b""")
    private val cash = Regex("""(?i)\bbar(zahlung|geld)?\b|\bgegeben\b|\brückgeld\b""")

    private val literMark = Regex("""^\s?(l|L|Ltr\.?|Liter|LITER|ltr\.?)(?![A-Za-z/])""")
    private val kwhMark = Regex("""(?i)^\s?kwh(?!/)""")
    private val priceMark = Regex("""(?i)^\s?(eur|€|euro)?\s?/\s?(l|ltr\.?|liter|kwh)\b""")
    private val totalWords = Regex("""(?i)\b(gesamtbetrag|gesamt|summe|total|betrag|zu zahlen|endbetrag|zahlbetrag)\b""")
    private val odometer = Regex("""(?i)\bkm[- ]?stand\D{0,6}(\d{1,3}(?:\.\d{3})+|\d{3,7})|\bkilometerstand\D{0,6}(\d{1,3}(?:\.\d{3})+|\d{3,7})""")

    private data class Located(val row: Int, val n: OcrNumber, val text: String) {
        val after: String get() = text.substring(n.end)
    }

    fun parse(rows: List<String>, today: LocalDate = LocalDate.now()): FuelReceipt {
        val text = rows.joinToString("\n")
        val unsure = mutableSetOf<String>()
        val unit = if (Regex("""(?i)\bkwh\b""").containsMatchIn(text)) EnergyUnit.KWH else EnergyUnit.LITER

        // --- Menge, Preis, Betrag ---
        val all = rows.flatMapIndexed { i, row -> OcrParse.numbers(row).map { Located(i, it, row) } }
            .filterNot { OcrParse.followedByPercent(it.text, it.n) }
        val priceRange = if (unit == EnergyUnit.KWH) 0.10..1.50 else 0.50..4.50
        val prices = all.filter { it.n.value in priceRange && (it.n.decimals == 3 || (it.n.decimals == 2 && unit == EnergyUnit.KWH)) }
        val quantities = all.filter { it.n.decimals in 2..3 && it.n.value in 1.0..500.0 }
        val totals = all.filter { it.n.decimals == 2 && it.n.value in 1.0..2000.0 }

        var quantity: Double? = null
        var price: Long? = null
        var total: Long? = null

        val triple = prices.flatMap { p ->
            quantities.filter { it !== p }.flatMap { q ->
                totals.filter { it !== p && it !== q && abs(q.n.value * p.n.value - it.n.value) <= 0.0101 }.map { t -> Triple(q, p, t) }
            }
        }.maxByOrNull { (q, p, _) ->
            // Bei mehreren passenden Kombinationen gewinnt die mit Einheit an der Menge bzw. am Preis.
            (if (hasQuantityMark(q, unit)) 2 else 0) + (if (priceMark.containsMatchIn(p.after)) 2 else 0) + (if (q.n.value > p.n.value) 1 else 0)
        }
        if (triple != null) {
            quantity = triple.first.n.value
            price = triple.second.n.milli
            total = triple.third.n.cents
        } else {
            val p = prices.firstOrNull { priceMark.containsMatchIn(it.after) } ?: prices.firstOrNull()
            val q = quantities.firstOrNull { it !== p && hasQuantityMark(it, unit) }
            val t = totals.filter { it !== p && it !== q && totalWords.containsMatchIn(it.text) }.maxByOrNull { it.n.value }
                ?: totals.filter { it !== p && it !== q && Regex("""(?i)^\s?(eur|€)""").containsMatchIn(it.after) }.maxByOrNull { it.n.value }
            quantity = q?.n?.value
            price = p?.n?.milli
            total = t?.n?.cents
            // Zwei von drei Werten: der dritte ergibt sich im Formular; alles gilt als unsicher.
            if (quantity != null) unsure += "quantity"
            if (price != null) unsure += "unitPriceMilli"
            if (total != null) unsure += "totalCents"
            if (quantity == null && price != null && total != null) {
                quantity = Math.round(total * 10.0 / price * 100) / 100.0
                unsure += "quantity"
            }
        }

        // --- Tankstelle ---
        val head = rows.take(8).joinToString("\n")
        var station = brands.firstOrNull { it.second.containsMatchIn(head) }?.first
            ?: brands.firstOrNull { it.second.containsMatchIn(text) }?.first
        if (station == null) {
            station = rows.take(4).map { it.trim() }.firstOrNull { r -> r.count { it.isLetter() } >= 4 && r.none { it.isDigit() } }
            if (station != null) unsure += "station"
        }

        // --- Datum: das erste, das nicht in der Zukunft liegt ---
        val dates = rows.flatMap { r -> OcrParse.dates(r).map { it.second } }
        val date = dates.firstOrNull { !it.isAfter(today.plusDays(1)) && it.isAfter(today.minusYears(15)) }

        // --- Zahlart ---
        val card = fuelCards.firstOrNull { it.second.containsMatchIn(text) }?.first
        val payment = when {
            card != null -> PaymentMethod.FUEL_CARD
            debit.containsMatchIn(text) -> PaymentMethod.DEBIT_CARD
            credit.containsMatchIn(text) -> PaymentMethod.CREDIT_CARD
            cash.containsMatchIn(text) -> PaymentMethod.CASH
            else -> null
        }

        val km = odometer.find(text)?.let { m -> (m.groupValues[1].ifEmpty { m.groupValues[2] }).replace(".", "").toIntOrNull() }

        return FuelReceipt(
            station = station,
            address = OcrParse.address(rows),
            date = date,
            unit = if (quantity != null || price != null) unit else null,
            fuelLabel = if (unit == EnergyUnit.LITER) fuelLabels.firstOrNull { it.second.containsMatchIn(text) }?.first else null,
            quantity = quantity,
            unitPriceMilli = price,
            totalCents = total,
            payment = payment,
            fuelCard = card,
            odometerKm = km,
            unsure = unsure,
        )
    }

    private fun hasQuantityMark(q: Located, unit: EnergyUnit): Boolean =
        if (unit == EnergyUnit.KWH) kwhMark.containsMatchIn(q.after) else literMark.containsMatchIn(q.after)
}
