package de.blechakte.domain.fuelprice

import de.blechakte.domain.AddressFormat
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

/** Liest die Antwort der Tankerkönig-Umkreissuche (list.php) tolerant als JSON-Baum. */
object TankerkoenigParser {
    /** Marken mit fester Schreibweise; Schlüssel in GROSSBUCHSTABEN. */
    private val brandSpelling = mapOf(
        "JET" to "JET", "HEM" to "HEM", "OMV" to "OMV", "AVIA" to "AVIA", "BFT" to "bft",
        "ESSO" to "Esso", "TOTALENERGIES" to "TotalEnergies", "STAR" to "star", "Q1" to "Q1", "OIL!" to "OIL!",
    )

    /** Kleinwörter in Straßen- und Ortsnamen (kleingeschrieben, außer am Anfang). */
    private val smallWords = setOf("am", "an", "der", "im", "in", "bei", "ob", "vor", "v.d.", "a.d.", "auf", "und", "de", "den", "dem", "zu")

    fun parse(json: String, fetchedAtMillis: Long): StationLookup {
        val root = runCatching { Json.parseToJsonElement(json) }.getOrNull() as? JsonObject
            ?: return StationLookup.Failed(StationLookup.Reason.INVALID_RESPONSE)
        if (root.bool("ok") == false) {
            return StationLookup.Failed(StationLookup.Reason.REJECTED, root.text("message"))
        }
        val array = root["stations"] as? JsonArray
            ?: return StationLookup.Failed(StationLookup.Reason.INVALID_RESPONSE)
        val stations = array.mapNotNull { (it as? JsonObject)?.let(::station) }.sortedBy { it.distanceKm }
        return StationLookup.Found(stations, fetchedAtMillis)
    }

    /** Eine Station; null bei fehlender id, fehlendem Namen oder fehlender Entfernung. */
    private fun station(o: JsonObject): Station? {
        val id = o.text("id") ?: return null
        val brand = o.text("brand")
        val name = o.text("name")
        val title = brand ?: name ?: return null
        val distance = (o["dist"] as? JsonPrimitive)?.doubleOrNull ?: return null
        val address = AddressFormat.format(
            street = o.text("street")?.let(::readable),
            houseNumber = o.text("houseNumber"),
            postalCode = o.text("postCode")?.let { if (it.length < 5 && it.all(Char::isDigit)) it.padStart(5, '0') else it },
            city = o.text("place")?.let(::readable),
        ).orEmpty()
        val prices = buildMap {
            milli(o["diesel"])?.let { put(FuelGrade.DIESEL, it) }
            milli(o["e5"])?.let { put(FuelGrade.E5, it) }
            milli(o["e10"])?.let { put(FuelGrade.E10, it) }
        }
        return Station(id, brandName(title), address, distance, o.bool("isOpen") ?: true, prices)
    }

    /** Zahl → Tausendstel Euro (kaufmännisch gerundet); null/false/fehlend/≤ 0 → null. */
    private fun milli(e: JsonElement?): Long? {
        val p = e as? JsonPrimitive ?: return null
        val value = p.content.toBigDecimalOrNull() ?: return null
        val milli = value.multiply(BigDecimal(1000)).setScale(0, RoundingMode.HALF_UP).toLong()
        return milli.takeIf { it > 0 }
    }

    private fun brandName(raw: String): String {
        if (!isAllCaps(raw)) return raw
        brandSpelling[raw.uppercase()]?.let { return it }
        return readable(raw)
    }

    /** GROSSBUCHSTABEN → normale Schreibweise; gemischte Werte bleiben unverändert. */
    private fun readable(raw: String): String {
        if (!isAllCaps(raw)) return raw
        return raw.split(' ').filter { it.isNotEmpty() }.mapIndexed { i, word ->
            val lower = word.lowercase()
            if (i > 0 && lower in smallWords) lower else lower.split('-').joinToString("-") { it.replaceFirstChar(Char::uppercase) }
        }.joinToString(" ")
    }

    private fun isAllCaps(s: String) = s.any { it.isLetter() } && s.none { it.isLowerCase() && it != 'ß' }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.content != "null" || it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
}
