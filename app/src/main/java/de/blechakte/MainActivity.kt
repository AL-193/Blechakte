package de.blechakte

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import de.blechakte.data.reminders.ReminderNotifier
import de.blechakte.ui.BlechakteNavHost
import de.blechakte.ui.entries.LocalAttachmentFiles
import de.blechakte.ui.theme.BlechakteTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** Aus einer Termin-Benachrichtigung: dieses Fahrzeug mit dem Tab „Termine“ öffnen. */
    private var openVehicleId by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(ReminderNotifier.EXTRA_VEHICLE_ID)?.let { openVehicleId = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as BlechakteApp).container
        val repository = container.repository
        // Nur beim ersten Start auswerten, nicht erneut nach Drehen des Geräts.
        if (savedInstanceState == null) openVehicleId = intent.getStringExtra(ReminderNotifier.EXTRA_VEHICLE_ID)
        // Beim Öffnen prüfen, ob Termine fällig geworden sind (zusätzlich zur Hintergrundprüfung).
        lifecycleScope.launch { container.reminderNotifier.check() }
        setContent {
            BlechakteTheme {
                CompositionLocalProvider(LocalAttachmentFiles provides repository::fileOf) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        BlechakteNavHost(openVehicleId = openVehicleId, onOpened = { openVehicleId = null })
                    }
                }
            }
        }
    }
}
