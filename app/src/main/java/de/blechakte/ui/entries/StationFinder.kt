package de.blechakte.ui.entries

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.blechakte.data.fuelprice.FuelPriceService
import de.blechakte.data.location.LocationService
import de.blechakte.domain.fuelprice.Station
import de.blechakte.domain.fuelprice.StationChoice
import de.blechakte.domain.fuelprice.StationLookup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Zustand der Tankstellensuche im Tankformular: Standort, Umkreissuche, Vorauswahl. Lebt im ViewModel. */
class StationFinder(
    private val position: suspend () -> LocationService.Position,
    private val prices: FuelPriceService,
    private val scope: CoroutineScope,
    private val hasKey: () -> Boolean,
) {
    var searching by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    var stations by mutableStateOf<List<Station>>(emptyList())
        private set
    var fetchedAtMillis by mutableStateOf<Long?>(null)
        private set
    var selected by mutableStateOf<Station?>(null)
        private set

    fun select(station: Station) {
        selected = station
        if (message == CHOOSE) message = null
    }

    /** Sucht Tankstellen im Umkreis; eine eindeutig nahe Station wird gewählt und über [onPreselected] gemeldet. */
    fun search(onPreselected: (Station) -> Unit) {
        if (searching) return
        if (!hasKey()) {
            message = NO_KEY
            return
        }
        searching = true
        message = "Tankstelle wird gesucht …"
        scope.launch {
            try {
                val pos = when (val p = position()) {
                    is LocationService.Position.Found -> p
                    LocationService.Position.NoPermission -> return@launch fail(NO_PERMISSION)
                    LocationService.Position.LocationOff -> return@launch fail("Standort ist am Gerät ausgeschaltet")
                    LocationService.Position.NoFix -> return@launch fail("Kein Standort gefunden – bitte erneut versuchen")
                }
                when (val r = prices.stationsNear(pos.latitude, pos.longitude, RADIUS_KM)) {
                    is StationLookup.Failed -> fail(r.reason.message + (r.detail?.let { " ($it)" }.orEmpty()))
                    is StationLookup.Found -> {
                        val list = r.stations.sortedBy { it.distanceKm }.take(MAX_STATIONS)
                        stations = list
                        fetchedAtMillis = r.fetchedAtMillis
                        selected = null
                        val pre = StationChoice.preselect(list)
                        message = when {
                            list.isEmpty() -> "Keine Tankstelle im Umkreis von 1 km gefunden"
                            pre == null -> CHOOSE
                            else -> null
                        }
                        if (pre != null) {
                            selected = pre
                            onPreselected(pre)
                        }
                    }
                }
            } finally {
                searching = false
            }
        }
    }

    private fun fail(text: String) {
        message = text
    }

    companion object {
        const val NO_KEY = "Für aktuelle Preise einen Tankerkönig-Schlüssel in den Einstellungen hinterlegen"
        const val NO_PERMISSION = "Ohne Standortfreigabe kann keine Tankstelle gesucht werden"
        const val CHOOSE = "Bitte Tankstelle wählen"
        private const val RADIUS_KM = 1.0
        private const val MAX_STATIONS = 6
    }
}
