package de.blechakte.domain.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** Ein veröffentlichtes Release auf GitHub. [url] ist die Release-Seite, nie eine Datei zum Herunterladen. */
data class ReleaseInfo(
    val tag: String,
    val title: String,
    val url: String,
    val preRelease: Boolean,
) {
    val version: AppVersion? get() = AppVersion.parse(tag)
}

/** Liest die Antwort von `GET /repos/{owner}/{repo}/releases` tolerant als JSON-Baum. */
object GitHubReleaseParser {
    /** Nur Links auf GitHub werden übernommen; die App öffnet nichts anderes. */
    const val URL_PREFIX = "https://github.com/"

    /** null, wenn die Antwort keine Liste ist; Entwürfe und unvollständige Einträge werden übersprungen. */
    fun parse(json: String): List<ReleaseInfo>? {
        val root = runCatching { Json.parseToJsonElement(json) }.getOrNull() as? JsonArray ?: return null
        return root.mapNotNull { (it as? JsonObject)?.let(::release) }
    }

    private fun release(o: JsonObject): ReleaseInfo? {
        if (o.bool("draft") == true) return null
        val tag = o.text("tag_name") ?: return null
        if (AppVersion.parse(tag) == null) return null
        val url = o.text("html_url")?.takeIf { it.startsWith(URL_PREFIX) } ?: return null
        return ReleaseInfo(tag = tag, title = o.text("name") ?: tag, url = url, preRelease = o.bool("prerelease") ?: false)
    }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
}

object UpdateLogic {
    /**
     * Das neueste Release, das neuer ist als [installed]; sonst null. Die Reihenfolge der Liste spielt keine Rolle
     * (GitHub sortiert nach Anlagedatum, nicht nach Version). Vorabversionen nur mit [includePreReleases].
     */
    fun newerRelease(releases: List<ReleaseInfo>, installed: AppVersion, includePreReleases: Boolean): ReleaseInfo? =
        releases
            .filter { includePreReleases || !it.preRelease }
            .mapNotNull { r -> r.version?.let { r to it } }
            .filter { (_, version) -> version > installed }
            .maxByOrNull { (_, version) -> version }
            ?.first
}
