package de.blechakte.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.blechakte.FakeReleaseSource
import de.blechakte.data.settings.AppSettings
import de.blechakte.data.update.GitHubReleaseSource
import de.blechakte.data.update.UpdateCheckResult
import de.blechakte.data.update.UpdateChecker
import de.blechakte.domain.update.ReleaseInfo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdateCheckerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val settings = AppSettings(context).apply {
        updateCheckEnabled = true
        updateLastCheckMillis = 0L
        availableUpdate = null
        dismissedUpdateTag = null
    }
    private val source = FakeReleaseSource()
    private var time = 10 * UpdateChecker.INTERVAL_MS
    private val hour = 60 * 60_000L

    private fun release(tag: String, pre: Boolean = tag.contains('-')) =
        ReleaseInfo(tag, "Titel $tag", "https://github.com/AL-193/Blechakte/releases/tag/$tag", pre)

    private fun checker(installed: String = "0.7.0", pre: Boolean = true) =
        UpdateChecker(settings, { source }, installed, includePreReleases = pre, now = { time })

    @Test
    fun `hoechstens einmal am Tag beim Start`() = runBlocking {
        val c = checker()
        c.checkIfDue()
        assertEquals(1, source.calls)
        time += 23 * hour
        c.checkIfDue()
        assertEquals(1, source.calls)
        time += 1 * hour
        c.checkIfDue()
        assertEquals(2, source.calls)
    }

    @Test
    fun `auch ein Fehlschlag zaehlt als Abfrage`() = runBlocking {
        source.error = UnknownHostException("api.github.com")
        val c = checker()
        assertEquals(UpdateCheckResult.Failed("keine Verbindung zu GitHub"), c.checkNow())
        c.checkIfDue()
        assertEquals(1, source.calls)
    }

    @Test
    fun `Meldung von GitHub wird durchgereicht`() = runBlocking {
        source.error = IOException("GitHub antwortet mit HTTP 403")
        assertEquals(UpdateCheckResult.Failed("GitHub antwortet mit HTTP 403"), checker().checkNow())
    }

    @Test
    fun `Uhrzeit in der Zukunft sperrt nicht`() = runBlocking {
        settings.updateLastCheckMillis = time + 5 * hour
        checker().checkIfDue()
        assertEquals(1, source.calls)
    }

    @Test
    fun `ausgeschaltet fragt der Start nicht, der Knopf schon`() = runBlocking {
        settings.updateCheckEnabled = false
        source.releases = listOf(release("v0.8.0-alpha"))
        val c = checker()
        c.checkIfDue()
        assertEquals(0, source.calls)
        assertTrue(c.checkNow() is UpdateCheckResult.Available)
        // Ausgeschaltet gibt es trotzdem keine Karte.
        assertNull(c.card.value)
        c.enabled = true
        assertEquals("v0.8.0-alpha", c.card.value?.tag)
    }

    @Test
    fun `neuere Version erscheint als Karte und bleibt gemerkt`() = runBlocking {
        source.releases = listOf(release("v0.7.0-alpha"), release("v0.8.0-alpha"))
        val c = checker()
        assertNull(c.card.value)
        assertEquals(UpdateCheckResult.Available(release("v0.8.0-alpha")), c.checkNow())
        assertEquals("v0.8.0-alpha", c.card.value?.tag)
        // Nach einem Neustart ohne Netz ist die Karte noch da.
        assertEquals("v0.8.0-alpha", checker().card.value?.tag)
    }

    @Test
    fun `nichts Neues entfernt die Karte`() = runBlocking {
        source.releases = listOf(release("v0.8.0-alpha"))
        val c = checker()
        c.checkNow()
        source.releases = listOf(release("v0.7.0-alpha"))
        assertEquals(UpdateCheckResult.UpToDate, c.checkNow())
        assertNull(c.card.value)
    }

    @Test
    fun `nach dem Update ist die gemerkte Version keine Karte mehr`() = runBlocking {
        source.releases = listOf(release("v0.8.0-alpha"))
        checker(installed = "0.7.0").checkNow()
        assertNull(checker(installed = "0.8.0").card.value)
    }

    @Test
    fun `weggeklickt bis zur naechsten Version`() = runBlocking {
        source.releases = listOf(release("v0.8.0-alpha"))
        val c = checker()
        c.checkNow()
        c.dismiss()
        assertNull(c.card.value)
        c.checkNow()
        assertNull(c.card.value)
        source.releases = listOf(release("v0.8.0-alpha"), release("v0.8.1-alpha"))
        c.checkNow()
        assertEquals("v0.8.1-alpha", c.card.value?.tag)
    }

    @Test
    fun `Release-Version ignoriert Vorabversionen`() = runBlocking {
        source.releases = listOf(release("v1.1.0-beta"))
        val c = checker(installed = "1.0.0", pre = false)
        assertEquals(UpdateCheckResult.UpToDate, c.checkNow())
        assertNull(c.card.value)
    }

    @Test
    fun `signierte Beta meldet neue Betas und die stabile Version`() = runBlocking {
        source.releases = listOf(release("v0.8.0-beta"), release("v0.9.0-beta"))
        val c = checker(installed = "0.8.0-beta", pre = false)
        assertEquals(UpdateCheckResult.Available(release("v0.9.0-beta")), c.checkNow())
        assertEquals("v0.9.0-beta", c.card.value?.tag)
        // Auch nach einem Neustart, wenn die Karte aus den Einstellungen kommt.
        assertEquals("v0.9.0-beta", checker(installed = "0.8.0-beta", pre = false).card.value?.tag)
        source.releases = listOf(release("v0.8.0-beta"), release("v0.8.0"))
        assertEquals(UpdateCheckResult.Available(release("v0.8.0")), c.checkNow())
    }

    @Test
    fun `Quelle fragt die Release-Liste ab und meldet unlesbare Antworten`() = runBlocking {
        val urls = mutableListOf<String>()
        val ok = GitHubReleaseSource { url ->
            urls += url
            """[{"tag_name":"v0.8.0-alpha","name":"Alpha 0.8","html_url":"https://github.com/AL-193/Blechakte/releases/tag/v0.8.0-alpha","prerelease":true}]"""
        }
        assertEquals(listOf("v0.8.0-alpha"), ok.releases().map { it.tag })
        assertEquals(listOf("https://api.github.com/repos/AL-193/Blechakte/releases?per_page=30"), urls)
        val broken = GitHubReleaseSource { """{"message":"Not Found"}""" }
        val error = runCatching { broken.releases() }.exceptionOrNull()
        assertTrue(error is IOException)
    }
}
