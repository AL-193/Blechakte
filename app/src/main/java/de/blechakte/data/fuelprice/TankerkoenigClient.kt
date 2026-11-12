package de.blechakte.data.fuelprice

import de.blechakte.data.settings.AppSettings
import de.blechakte.domain.fuelprice.StationLookup
import de.blechakte.domain.fuelprice.TankerkoenigParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Tankerkönig-Umkreissuche. Erfolgreiche Ergebnisse werden 5 Minuten gemerkt; Fehler nie.
 * Der API-Schlüssel wird weder geloggt noch in Fehlermeldungen übernommen.
 */
class TankerkoenigClient(
    private val settings: AppSettings,
    private val now: () -> Long = System::currentTimeMillis,
    private val fetch: suspend (url: String) -> String = ::httpGet,
) : FuelPriceService {
    private data class CacheKey(val lat: String, val lng: String, val radius: String, val apiKey: String)
    private class CacheEntry(val storedAt: Long, val result: StationLookup.Found)

    private val mutex = Mutex()
    private val cache = HashMap<CacheKey, CacheEntry>()

    override suspend fun stationsNear(latitude: Double, longitude: Double, radiusKm: Double): StationLookup {
        val apiKey = settings.tankerkoenigApiKey
        if (apiKey.isEmpty()) return StationLookup.Failed(StationLookup.Reason.NO_KEY)
        val radius = radiusKm.coerceIn(0.1, MAX_RADIUS_KM)
        val key = CacheKey(num(latitude, 3), num(longitude, 3), num(radius, 1), apiKey)
        return mutex.withLock {
            val cached = cache[key]
            if (cached != null && now() - cached.storedAt in 0 until CACHE_MS) return@withLock cached.result
            val url = "https://creativecommons.tankerkoenig.de/json/list.php?lat=${num(latitude, 5)}&lng=${num(longitude, 5)}" +
                "&rad=${num(radius, 1)}&sort=dist&type=all&apikey=$apiKey"
            val body = try {
                fetch(url)
            } catch (e: IOException) {
                return@withLock StationLookup.Failed(StationLookup.Reason.NO_NETWORK, e.message?.replace(apiKey, "***"))
            }
            val fetchedAt = now()
            val result = TankerkoenigParser.parse(body, fetchedAt)
            if (result is StationLookup.Found) cache[key] = CacheEntry(fetchedAt, result)
            result
        }
    }

    private fun num(value: Double, digits: Int) = String.format(Locale.US, "%.${digits}f", value)

    private companion object {
        const val MAX_RADIUS_KM = 25.0
        const val CACHE_MS = 5 * 60_000L
    }
}

private suspend fun httpGet(url: String): String = withContext(Dispatchers.IO) {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        connection.setRequestProperty("Accept", "application/json")
        val code = connection.responseCode
        if (code in 200..299) {
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } else {
            val text = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (text.trimStart().startsWith("{")) text else throw IOException("HTTP $code")
        }
    } finally {
        connection.disconnect()
    }
}
