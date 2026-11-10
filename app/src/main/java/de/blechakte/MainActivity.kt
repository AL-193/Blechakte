package de.blechakte

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import de.blechakte.ui.BlechakteNavHost
import de.blechakte.ui.entries.LocalAttachmentFiles
import de.blechakte.ui.theme.BlechakteTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = (application as BlechakteApp).container.repository
        setContent {
            BlechakteTheme {
                CompositionLocalProvider(LocalAttachmentFiles provides repository::fileOf) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        BlechakteNavHost()
                    }
                }
            }
        }
    }
}
