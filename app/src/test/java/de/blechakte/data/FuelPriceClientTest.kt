package de.blechakte.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.blechakte.data.fuelprice.TankerkoenigClient
import de.blechakte.data.settings.AppSettings
import de.blechakte.domain.fuelprice.FuelGrade
import de.blechakte.domain.fuelprice.StationLookup
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FuelPriceClientTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val settings = AppSettings(context).also { it.tankerkoenigApiKey = "" }
    private val key = "00000000-0000-4000-8000-000000000001"
    private val okJson = """{"ok":true,"stations":[]}"""
    private val errorJson = """{"ok":false,"message":"x"}"""

    private var time = 1_000_000L
    private var calls = 0
    private val urls = mutableListOf<String>()
    private var response: suspend (String) -> String = { okJson }

    private fun client() = TankerkoenigClient(settings, now = { time }, fetch = { url ->
        calls++
        urls += url
        response(url)
    })

    @Test
    fun `Schluessel wird getrimmt gespeichert`() {
        settings.tankerkoenigApiKey = "  $key \n"
        assertEquals(key, settings.tankerkoenigApiKey)
        settings.tankerkoenigApiKey = ""
        assertEquals("", settings.tankerkoenigApiKey)
    }

    @Test
    fun `Sorte wird je Fahrzeug gemerkt`() {
        assertNull(settings.fuelGrade("a"))
        settings.setFuelGrade("a", FuelGrade.E10)
        settings.setFuelGrade("b", FuelGrade.DIESEL)
        assertEquals(FuelGrade.E10, settings.fuelGrade("a"))
        assertEquals(FuelGrade.DIESEL, settings.fuelGrade("b"))
        context.getSharedPreferences("einstellungen", Context.MODE_PRIVATE).edit().putString("kraftstoffsorte_c", "KOHLE").commit()
        assertNull(settings.fuelGrade("c"))
    }

    @Test
    fun `isValidKey erkennt UUID Form`() {
        assertTrue(AppSettings.isValidKey(key))
        assertTrue(AppSettings.isValidKey("ABCDEF01-2345-6789-abcd-ef0123456789"))
        assertFalse(AppSettings.isValidKey(""))
        assertFalse(AppSettings.isValidKey("$key "))
        assertFalse(AppSettings.isValidKey("0000000-0000-4000-8000-000000000001"))
        assertFalse(AppSettings.isValidKey("g0000000-0000-4000-8000-000000000001"))
    }

    @Test
    fun `ohne Schluessel kein Netzabruf`() = runBlocking {
        val result = client().stationsNear(52.5, 13.4)
        assertEquals(StationLookup.Failed(StationLookup.Reason.NO_KEY), result)
        assertEquals(0, calls)
    }

    @Test
    fun `URL enthaelt Punkt Dezimalzahlen Sortierung Typ und Schluessel`() = runBlocking {
        settings.tankerkoenigApiKey = key
        val previous = Locale.getDefault()
        Locale.setDefault(Locale.GERMANY)
        try {
            client().stationsNear(52.520008, 13.404954, 99.0)
        } finally {
            Locale.setDefault(previous)
        }
        val url = urls.single()
        assertTrue(url, url.startsWith("https://creativecommons.tankerkoenig.de/json/list.php?"))
        assertTrue(url, "lat=52.52001" in url)
        assertTrue(url, "lng=13.40495" in url)
        assertTrue(url, "rad=25.0" in url)
        assertTrue(url, "sort=dist" in url)
        assertTrue(url, "type=all" in url)
        assertTrue(url, "apikey=$key" in url)
    }

    @Test
    fun `zweiter Aufruf kommt aus dem Speicher und nach fuenf Minuten neu`() = runBlocking {
        settings.tankerkoenigApiKey = key
        val client = client()
        assertTrue(client.stationsNear(52.5, 13.4) is StationLookup.Found)
        time += 4 * 60_000
        assertTrue(client.stationsNear(52.5, 13.4) is StationLookup.Found)
        assertEquals(1, calls)
        time += 61_000
        assertTrue(client.stationsNear(52.5, 13.4) is StationLookup.Found)
        assertEquals(2, calls)
    }

    @Test
    fun `IOException wird zu NO_NETWORK ohne Schluessel in der Meldung`() = runBlocking {
        settings.tankerkoenigApiKey = key
        response = { url -> throw IOException("fail $url") }
        val result = client().stationsNear(52.5, 13.4)
        assertTrue(result is StationLookup.Failed)
        result as StationLookup.Failed
        assertEquals(StationLookup.Reason.NO_NETWORK, result.reason)
        assertFalse(result.detail.orEmpty().contains(key))
    }

    @Test
    fun `Fehler werden nicht gespeichert`() = runBlocking {
        settings.tankerkoenigApiKey = key
        response = { errorJson }
        val client = client()
        assertTrue(client.stationsNear(52.5, 13.4) is StationLookup.Failed)
        assertTrue(client.stationsNear(52.5, 13.4) is StationLookup.Failed)
        assertEquals(2, calls)
        response = { okJson }
        assertTrue(client.stationsNear(52.5, 13.4) is StationLookup.Found)
        assertEquals(3, calls)
    }
}
