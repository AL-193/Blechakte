package de.blechakte.data.update

import de.blechakte.data.settings.AppSettings
import de.blechakte.domain.update.AppVersion
import de.blechakte.domain.update.ReleaseInfo
import de.blechakte.domain.update.UpdateLogic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

sealed interface UpdateCheckResult {
    data class Available(val release: ReleaseInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Failed(val message: String) : UpdateCheckResult
}

/**
 * Hinweis auf neue Versionen: höchstens einmal am Tag beim Start bei GitHub fragen, eine neuere Version merken und als
 * wegklickbare Karte anbieten. Heruntergeladen wird nichts; die Karte verlinkt die Release-Seite.
 *
 * @param source wird bei jeder Abfrage neu geholt, damit Tests die Quelle im [de.blechakte.AppContainer] tauschen können
 * @param includePreReleases Testversion: immer auch Vorabversionen melden. Die Release-Version meldet sie nur, wenn sie
 *   selbst eine ist (versionName mit Zusatz, z. B. `0.8.0-beta`); eine stabile Version erfährt nur von stabilen.
 */
class UpdateChecker(
    private val settings: AppSettings,
    private val source: () -> ReleaseSource,
    val installedVersion: String,
    includePreReleases: Boolean,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val installed = AppVersion.parse(installedVersion)
    private val reportPreReleases = includePreReleases || installed?.preRelease != null
    private val mutex = Mutex()
    private val _card = MutableStateFlow(currentCard())

    /** Release für die Karte auf der Startseite; null = keine Karte. */
    val card: StateFlow<ReleaseInfo?> = _card.asStateFlow()

    var enabled: Boolean
        get() = settings.updateCheckEnabled
        set(value) {
            settings.updateCheckEnabled = value
            refresh()
        }

    /** Beim Start: nur wenn eingeschaltet und die letzte Abfrage mindestens 24 Stunden her ist. */
    suspend fun checkIfDue() {
        if (!settings.updateCheckEnabled) return
        val last = settings.updateLastCheckMillis
        val time = now()
        // Eine Zeit in der Zukunft (Uhr verstellt) sperrt nicht.
        if (last in (time - INTERVAL_MS + 1)..time) return
        checkNow()
    }

    /** Sofort abfragen, auch wenn der Schalter aus ist (Knopf in den Einstellungen). */
    suspend fun checkNow(): UpdateCheckResult = mutex.withLock {
        val own = installed ?: return@withLock UpdateCheckResult.Failed("eigene Versionsnummer unbekannt")
        // Auch ein Fehlschlag zählt als Abfrage: höchstens einmal am Tag, auch ohne Netz.
        settings.updateLastCheckMillis = now()
        val releases = try {
            source().releases()
        } catch (e: IOException) {
            return@withLock UpdateCheckResult.Failed(message(e))
        }
        val newer = UpdateLogic.newerRelease(releases, own, reportPreReleases)
        settings.availableUpdate = newer
        refresh()
        if (newer != null) UpdateCheckResult.Available(newer) else UpdateCheckResult.UpToDate
    }

    /** Karte wegklicken; sie erscheint erst für eine noch neuere Version wieder. */
    fun dismiss() {
        settings.dismissedUpdateTag = _card.value?.tag ?: return
        refresh()
    }

    private fun refresh() {
        _card.value = currentCard()
    }

    private fun currentCard(): ReleaseInfo? {
        val own = installed ?: return null
        if (!settings.updateCheckEnabled) return null
        val release = settings.availableUpdate ?: return null
        val version = release.version ?: return null
        return release.takeIf {
            // Nach einem Update ist die gemerkte Version womöglich schon installiert.
            version > own && (reportPreReleases || !release.preRelease) && release.tag != settings.dismissedUpdateTag
        }
    }

    private fun message(e: IOException): String = when (e) {
        is UnknownHostException, is ConnectException, is SocketTimeoutException -> "keine Verbindung zu GitHub"
        else -> e.message?.takeIf { it.isNotBlank() } ?: "keine Verbindung zu GitHub"
    }

    companion object {
        const val INTERVAL_MS = 24 * 60 * 60_000L
    }
}
