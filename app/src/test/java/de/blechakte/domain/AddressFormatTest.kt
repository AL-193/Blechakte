package de.blechakte.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AddressFormatTest {
    @Test
    fun `Anschrift aus Einzelteilen`() {
        assertEquals("Hauptstraße 5, 10115 Berlin", AddressFormat.format("Hauptstraße", "5", "10115", "Berlin"))
        assertEquals("Hauptstraße, 10115 Berlin", AddressFormat.format("Hauptstraße", null, "10115", "Berlin"))
        assertEquals("10115 Berlin", AddressFormat.format(" ", null, "10115", "Berlin"))
    }

    @Test
    fun `ohne Einzelteile die Adresszeile ohne Land`() {
        assertEquals("A2, Raststätte Lehrter See", AddressFormat.format(null, null, null, null, "A2, Raststätte Lehrter See, Deutschland"))
        assertNull(AddressFormat.format(null, null, null, null, null))
    }
}
