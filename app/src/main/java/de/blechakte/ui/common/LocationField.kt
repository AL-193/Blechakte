package de.blechakte.ui.common

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.blechakte.data.location.LocationService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Zustand der Standortabfrage für ein Adressfeld (Tankstelle, Unfallort). Lebt im ViewModel. */
class AddressLocator(private val service: LocationService, private val scope: CoroutineScope) {
    var locating by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    fun hasPermission() = service.hasPermission()

    fun locate(onAddress: (String) -> Unit) {
        if (locating) return
        scope.launch {
            locating = true
            message = "Standort wird ermittelt …"
            message = when (val r = service.currentAddress()) {
                is LocationService.Result.Found -> {
                    onAddress(r.address)
                    if (r.approximate) "Nur ungefährer Standort freigegeben – bitte Adresse prüfen" else null
                }
                LocationService.Result.NoPermission -> NO_PERMISSION
                LocationService.Result.LocationOff -> "Standort ist am Gerät ausgeschaltet"
                LocationService.Result.NoFix -> "Kein Standort gefunden – bitte erneut versuchen"
                LocationService.Result.NoAddress -> "Zum Standort wurde keine Adresse gefunden"
            }
            locating = false
        }
    }

    companion object {
        const val NO_PERMISSION = "Ohne Standortfreigabe kann die Adresse nicht ermittelt werden"
    }
}

/** Adressfeld mit Standort-Knopf. Die Freigabe wird erst beim ersten Tippen erfragt. */
@Composable
fun LocationAddressField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    locator: AddressLocator,
    modifier: Modifier = Modifier,
) {
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) locator.locate(onValueChange) else locator.message = AddressLocator.NO_PERMISSION
    }
    TextInput(
        value, onValueChange, label,
        modifier = modifier,
        supporting = locator.message,
        trailing = {
            if (locator.locating) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            } else {
                IconButton(onClick = {
                    if (locator.hasPermission()) {
                        locator.locate(onValueChange)
                    } else {
                        permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }
                }) { Icon(Icons.Default.MyLocation, "Adresse vom aktuellen Standort") }
            }
        },
    )
}
