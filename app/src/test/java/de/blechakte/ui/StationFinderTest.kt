package de.blechakte.ui

import de.blechakte.data.fuelprice.FuelPriceService
import de.blechakte.data.location.LocationService.Position
import de.blechakte.domain.fuelprice.FuelGrade
import de.blechakte.domain.fuelprice.Station
import de.blechakte.domain.fuelprice.StationLookup
import de.blechakte.ui.entries.StationFinder
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StationFinderTest {
    private fun station(id: String, km: Double) =
        Station(id, "Station $id", "Weg $id, 10115 Berlin", km, true, mapOf(FuelGrade.DIESEL to 1_599L))

    private class FakePrices(var lookup: StationLookup) : FuelPriceService {
        var calls = 0
        override suspend fun stationsNear(latitude: Double, longitude: Double, radiusKm: Double): StationLookup {
            calls++
            return lookup
        }
    }

    private val found = Position.Found(52.5, 13.4, false)

    private fun TestScope.finder(prices: FakePrices, pos: Position = found, key: Boolean = true, onPos: () -> Unit = {}) =
        StationFinder({ onPos(); pos }, prices, this) { key }

    @Test
    fun `ohne Schluessel keine Standortabfrage`() = runTest {
        var asked = false
        val f = finder(FakePrices(StationLookup.Found(emptyList(), 0)), key = false) { asked = true }
        f.search {}
        advanceUntilIdle()
        assertEquals(StationFinder.NO_KEY, f.message)
        assertFalse(asked)
        assertFalse(f.searching)
    }

    @Test
    fun `ohne Freigabe oder Standort gibt es Meldungen`() = runTest {
        val p = FakePrices(StationLookup.Found(emptyList(), 0))
        val expected = mapOf(
            Position.NoPermission to "Ohne Standortfreigabe kann keine Tankstelle gesucht werden",
            Position.LocationOff to "Standort ist am Gerät ausgeschaltet",
            Position.NoFix to "Kein Standort gefunden – bitte erneut versuchen",
        )
        for ((pos, text) in expected) {
            val f = finder(p, pos)
            f.search {}
            advanceUntilIdle()
            assertEquals(text, f.message)
            assertFalse(f.searching)
        }
        assertEquals(0, p.calls)
    }

    @Test
    fun `eine nahe Station wird vorausgewaehlt und gemeldet`() = runTest {
        val s = station("a", 0.08)
        val f = finder(FakePrices(StationLookup.Found(listOf(s), 1_000L)))
        var reported: Station? = null
        f.search { reported = it }
        advanceUntilIdle()
        assertEquals(s, reported)
        assertEquals(s, f.selected)
        assertEquals(1_000L, f.fetchedAtMillis)
        assertNull(f.message)
    }

    @Test
    fun `mehrere Stationen ohne Vorauswahl`() = runTest {
        val f = finder(FakePrices(StationLookup.Found(listOf(station("a", 0.5), station("b", 0.2)), 5L)))
        var reported = false
        f.search { reported = true }
        advanceUntilIdle()
        assertFalse(reported)
        assertNull(f.selected)
        assertEquals("Bitte Tankstelle wählen", f.message)
        assertEquals(listOf("b", "a"), f.stations.map { it.id })
        f.select(f.stations[0])
        assertEquals("b", f.selected?.id)
        assertNull(f.message)
    }

    @Test
    fun `leere Liste`() = runTest {
        val f = finder(FakePrices(StationLookup.Found(emptyList(), 5L)))
        f.search {}
        advanceUntilIdle()
        assertEquals("Keine Tankstelle im Umkreis von 1 km gefunden", f.message)
        assertTrue(f.stations.isEmpty())
    }

    @Test
    fun `Fehler mit Detail`() = runTest {
        val f = finder(FakePrices(StationLookup.Failed(StationLookup.Reason.REJECTED, "apikey ungueltig")))
        f.search {}
        advanceUntilIdle()
        assertEquals("Tankerkönig hat die Anfrage abgelehnt (apikey ungueltig)", f.message)
        val g = finder(FakePrices(StationLookup.Failed(StationLookup.Reason.NO_NETWORK)))
        g.search {}
        advanceUntilIdle()
        assertEquals("Keine Verbindung zu Tankerkönig", g.message)
    }

    @Test
    fun `hoechstens sechs Stationen und keine doppelte Suche`() = runTest {
        val many = (1..9).map { station("s$it", 1.0 - it * 0.05) }
        val p = FakePrices(StationLookup.Found(many, 5L))
        val f = finder(p)
        f.search {}
        f.search {}
        assertTrue(f.searching)
        advanceUntilIdle()
        assertEquals(1, p.calls)
        assertEquals(6, f.stations.size)
        assertEquals("s9", f.stations.first().id)
        assertFalse(f.searching)
    }
}
