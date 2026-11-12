package de.blechakte.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * Merkt sich den geladenen Stand eines Formulars, um ungespeicherte Änderungen zu erkennen.
 * [normalize] blendet Felder aus, die keine Eingabe sind (z. B. `showErrors`).
 * Solange noch nichts geladen ist, gilt das Formular als unverändert.
 */
class FormBaseline<T>(private val normalize: (T) -> T = { it }) {
    private var loaded by mutableStateOf<T?>(null)

    fun set(form: T) {
        loaded = normalize(form)
    }

    fun differs(form: T): Boolean = loaded.let { it != null && normalize(form) != it }
}

/**
 * Fragt vor dem Verlassen eines geänderten Formulars nach, ob die Eingaben verworfen werden sollen.
 * Fängt Zurück-Taste und -Geste ab; die zurückgegebene Aktion gehört an den Zurück-Pfeil oben links.
 */
@Composable
fun rememberLeaveGuard(hasChanges: Boolean, onBack: () -> Unit): () -> Unit {
    var ask by rememberSaveable { mutableStateOf(false) }
    val leave by rememberUpdatedState(onBack)
    BackHandler(enabled = hasChanges) { ask = true }
    if (ask) {
        ConfirmDialog(
            title = "Änderungen verwerfen?",
            text = "Die Eingaben und neu angehängten Belege werden nicht gespeichert.",
            confirmLabel = "Verwerfen",
            onConfirm = { leave() },
            onDismiss = { ask = false },
        )
    }
    return { if (hasChanges) ask = true else leave() }
}
