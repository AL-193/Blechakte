package de.blechakte.domain

/** Macht aus den Teilen einer Geocoder-Adresse eine kurze deutsche Anschrift: „Hauptstraße 5, 10115 Berlin“. */
object AddressFormat {
    fun format(
        street: String?,
        houseNumber: String?,
        postalCode: String?,
        city: String?,
        fallbackLine: String? = null,
    ): String? {
        val streetPart = listOfNotNull(street.clean(), houseNumber.clean()).joinToString(" ")
        val cityPart = listOfNotNull(postalCode.clean(), city.clean()).joinToString(" ")
        val joined = listOf(streetPart, cityPart).filter { it.isNotEmpty() }.joinToString(", ")
        return joined.ifEmpty { fallbackLine.clean()?.removeSuffix(", Deutschland")?.removeSuffix(", Germany") }
    }

    private fun String?.clean(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
}
