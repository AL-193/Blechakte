package de.blechakte.domain

import de.blechakte.domain.update.AppVersion
import de.blechakte.domain.update.GitHubReleaseParser
import de.blechakte.domain.update.ReleaseInfo
import de.blechakte.domain.update.UpdateLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateLogicTest {
    private fun v(text: String) = requireNotNull(AppVersion.parse(text)) { text }

    private fun release(tag: String, pre: Boolean = tag.contains('-')) =
        ReleaseInfo(tag, tag, "https://github.com/AL-193/Blechakte/releases/tag/$tag", pre)

    @Test
    fun `Versionen werden gelesen`() {
        assertEquals(AppVersion(listOf(0, 6, 0), null), v("0.6.0"))
        assertEquals(AppVersion(listOf(0, 7, 0), "alpha"), v("v0.7.0-alpha"))
        assertEquals(AppVersion(listOf(1, 0), "rc.1"), v("V1.0-RC.1"))
        assertEquals(AppVersion(listOf(1, 2, 3), null), v("1.2.3+build.5"))
        assertNull(AppVersion.parse(""))
        assertNull(AppVersion.parse("neueste"))
        assertNull(AppVersion.parse("v1..2"))
        assertNull(AppVersion.parse("1.2.3.4.5"))
    }

    @Test
    fun `Vergleich nach Semantic Versioning`() {
        assertTrue(v("0.7.0") > v("0.6.0"))
        assertTrue(v("0.10.0") > v("0.9.9"))
        assertEquals(0, v("1.0").compareTo(v("1.0.0")))
        // Vorabversion ist älter als dieselbe Nummer ohne Zusatz: v0.6.0-alpha meldet einer installierten 0.6.0 nichts.
        assertTrue(v("v0.6.0-alpha") < v("0.6.0"))
        assertTrue(v("v0.7.0-alpha") > v("0.6.0"))
        assertTrue(v("1.0.0-alpha") < v("1.0.0-beta"))
        assertTrue(v("1.0.0-beta") < v("1.0.0-rc.1"))
        assertTrue(v("1.0.0-rc.2") < v("1.0.0-rc.10"))
        assertTrue(v("1.0.0-alpha") < v("1.0.0-alpha.1"))
        assertTrue(v("1.0.0-1") < v("1.0.0-alpha"))
    }

    @Test
    fun `neuestes Release unabhaengig von der Reihenfolge`() {
        // So liefert GitHub die Liste heute: nach Anlagedatum, 0.1 vor 0.3.
        val list = listOf("v0.6.0-alpha", "v0.5.1-alpha", "v0.1.0-alpha", "v0.7.1-alpha", "v0.3.0-alpha", "v0.7.0-alpha").map { release(it) }
        assertEquals("v0.7.1-alpha", UpdateLogic.newerRelease(list, v("0.6.0"), includePreReleases = true)?.tag)
        assertNull(UpdateLogic.newerRelease(list, v("0.7.1"), includePreReleases = true))
        assertNull(UpdateLogic.newerRelease(list.take(1), v("0.6.0"), includePreReleases = true))
    }

    @Test
    fun `Release-Version meldet nur stabile Versionen`() {
        val list = listOf(release("v1.1.0-beta"), release("v1.0.1"), release("v0.9.0"))
        assertEquals("v1.0.1", UpdateLogic.newerRelease(list, v("1.0.0"), includePreReleases = false)?.tag)
        assertEquals("v1.1.0-beta", UpdateLogic.newerRelease(list, v("1.0.0"), includePreReleases = true)?.tag)
        assertNull(UpdateLogic.newerRelease(list.take(1), v("1.0.0"), includePreReleases = false))
    }

    @Test
    fun `Antwort von GitHub wird tolerant gelesen`() {
        val json = """
            [
              {"tag_name":"v0.7.0-alpha","name":"Alpha 0.7","html_url":"https://github.com/AL-193/Blechakte/releases/tag/v0.7.0-alpha","prerelease":true,"draft":false,"assets":[]},
              {"tag_name":"v0.8.0-alpha","name":"Entwurf","html_url":"https://github.com/AL-193/Blechakte/releases/tag/untagged-1","prerelease":true,"draft":true},
              {"tag_name":"v1.0.0","name":null,"html_url":"https://github.com/AL-193/Blechakte/releases/tag/v1.0.0","prerelease":false},
              {"tag_name":"nightly","name":"Nightly","html_url":"https://github.com/AL-193/Blechakte/releases/tag/nightly"},
              {"tag_name":"v2.0.0","name":"Fremder Link","html_url":"https://example.com/v2"},
              {"name":"Ohne Tag","html_url":"https://github.com/x"},
              "kein Objekt"
            ]
        """.trimIndent()
        val releases = requireNotNull(GitHubReleaseParser.parse(json))
        assertEquals(listOf("v0.7.0-alpha", "v1.0.0"), releases.map { it.tag })
        assertEquals("Alpha 0.7", releases[0].title)
        assertTrue(releases[0].preRelease)
        assertEquals("v1.0.0", releases[1].title)
        assertEquals(false, releases[1].preRelease)
    }

    @Test
    fun `unlesbare Antwort ergibt null, leere Liste bleibt leer`() {
        assertNull(GitHubReleaseParser.parse("""{"message":"Not Found"}"""))
        assertNull(GitHubReleaseParser.parse("<html>"))
        assertEquals(emptyList<ReleaseInfo>(), GitHubReleaseParser.parse("[]"))
    }
}
