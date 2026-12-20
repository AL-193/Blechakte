package de.blechakte.data.update

import de.blechakte.domain.update.GitHubReleaseParser
import de.blechakte.domain.update.ReleaseInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Liefert die veröffentlichten Releases. Austauschbar, damit Tests ohne Netz laufen. */
interface ReleaseSource {
    /** @throws IOException ohne Netz, bei einer Ablehnung durch GitHub oder einer unlesbaren Antwort */
    suspend fun releases(): List<ReleaseInfo>
}

/**
 * Fragt die öffentlichen Releases auf GitHub ab, ohne Anmeldung und ohne Schlüssel. GitHub sieht dabei nur die IP-Adresse
 * und die Kennung „Blechakte-Android“; weitere Daten gehen nicht mit. Ohne Anmeldung erlaubt GitHub 60 Abfragen je Stunde.
 */
class GitHubReleaseSource(
    private val fetch: suspend (url: String) -> String = ::githubGet,
) : ReleaseSource {
    override suspend fun releases(): List<ReleaseInfo> =
        GitHubReleaseParser.parse(fetch(API_URL)) ?: throw IOException("unerwartete Antwort von GitHub")

    companion object {
        const val REPOSITORY = "AL-193/Blechakte"
        /** Liste statt `/releases/latest`: Letzteres kennt keine Vorabversionen und antwortet ohne stabiles Release mit 404. */
        const val API_URL = "https://api.github.com/repos/$REPOSITORY/releases?per_page=30"
    }
}

private suspend fun githubGet(url: String): String = withContext(Dispatchers.IO) {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        connection.setRequestProperty("User-Agent", "Blechakte-Android")
        val code = connection.responseCode
        if (code !in 200..299) throw IOException("GitHub antwortet mit HTTP $code")
        connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally {
        connection.disconnect()
    }
}
