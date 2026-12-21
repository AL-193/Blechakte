package de.blechakte.domain.diagnostics

/** Angaben zu App und Gerät, die in jedem Bericht stehen. Bewusst ohne Kennung des Geräts. */
data class DeviceInfo(val appVersion: String, val debug: Boolean, val androidRelease: String, val apiLevel: Int, val model: String) {
    fun lines(): List<String> = listOf(
        "Blechakte $appVersion${if (debug) " (Testversion)" else ""}",
        "Android $androidRelease (API $apiLevel)",
        "Gerät: $model",
    )
}

/**
 * Baut den Text eines Absturzberichts. Fehlermeldungen von Ausnahmen bleiben weg: In ihnen können Eingaben, Dateinamen
 * oder Adressen stehen. Art des Fehlers und Programmstellen genügen, um ihn zu finden.
 *
 * Die Zeilen folgen dem üblichen Java-Format („at …“, „Caused by: …“), damit `retrace` mit der Zuordnungsdatei des
 * Releases die echten Zeilennummern einsetzen kann.
 */
object ErrorReport {
    private const val MAX_FRAMES = 40
    private const val MAX_CAUSES = 5

    /** In der Release-Version steht statt des Dateinamens eine lange Kennung der Zuordnungsdatei. */
    private val R8_SOURCE = Regex("r8-map-id-[0-9a-f]+")

    fun crash(error: Throwable, time: String): String = buildString {
        appendLine("Absturz: $time")
        var current: Throwable? = error
        val seen = mutableListOf<Throwable>()
        while (current != null && seen.size < MAX_CAUSES && seen.none { it === current }) {
            seen += current
            appendLine((if (seen.size == 1) "" else "Caused by: ") + current.javaClass.name)
            val frames = current.stackTrace
            frames.take(MAX_FRAMES).forEach { appendLine("  at ${it.toString().replace(R8_SOURCE, "SourceFile")}") }
            if (frames.size > MAX_FRAMES) appendLine("  ... ${frames.size - MAX_FRAMES} more")
            current = current.cause
        }
    }.trimEnd()

    fun full(device: DeviceInfo, crash: String?): String =
        (device.lines() + listOf("", crash ?: "Kein Absturz aufgezeichnet.")).joinToString("\n")
}
