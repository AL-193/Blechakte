package de.blechakte.domain.update

/**
 * Versionsnummer wie `0.6.0` (versionName der App) oder `v0.7.0-alpha` (Tag auf GitHub).
 * Verglichen wird nach Semantic Versioning: erst die Zahlen, dann gilt eine Vorabversion (`-alpha`, `-rc.1`)
 * als älter als dieselbe Nummer ohne Zusatz. Damit meldet `v0.6.0-alpha` einer installierten `0.6.0` nichts Neues.
 */
data class AppVersion(val numbers: List<Int>, val preRelease: String?) : Comparable<AppVersion> {
    override fun compareTo(other: AppVersion): Int {
        for (i in 0 until maxOf(numbers.size, other.numbers.size)) {
            val diff = numbers.getOrElse(i) { 0 }.compareTo(other.numbers.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return when {
            preRelease == other.preRelease -> 0
            preRelease == null -> 1
            other.preRelease == null -> -1
            else -> comparePreRelease(preRelease, other.preRelease)
        }
    }

    override fun toString(): String = numbers.joinToString(".") + (preRelease?.let { "-$it" } ?: "")

    companion object {
        private val FORM = Regex("""[vV]?(\d{1,6}(?:\.\d{1,6}){0,3})(?:-([0-9A-Za-z.-]+))?(?:\+[0-9A-Za-z.-]+)?""")

        /** null, wenn der Text keine Versionsnummer ist. */
        fun parse(text: String): AppVersion? {
            val match = FORM.matchEntire(text.trim()) ?: return null
            val numbers = match.groupValues[1].split('.').map { it.toInt() }
            return AppVersion(numbers, match.groupValues[2].takeIf { it.isNotEmpty() }?.lowercase())
        }

        /** Teile mit Punkt getrennt; Zahlen numerisch und vor Wörtern, Wörter alphabetisch (alpha < beta < rc). */
        private fun comparePreRelease(a: String, b: String): Int {
            val pa = a.split('.')
            val pb = b.split('.')
            for (i in 0 until minOf(pa.size, pb.size)) {
                val na = pa[i].toIntOrNull()
                val nb = pb[i].toIntOrNull()
                val diff = when {
                    na != null && nb != null -> na.compareTo(nb)
                    na != null -> -1
                    nb != null -> 1
                    else -> pa[i].compareTo(pb[i])
                }
                if (diff != 0) return diff
            }
            return pa.size.compareTo(pb.size)
        }
    }
}
