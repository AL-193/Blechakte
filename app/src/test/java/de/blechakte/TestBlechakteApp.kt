package de.blechakte

import de.blechakte.data.update.ReleaseSource
import de.blechakte.domain.update.ReleaseInfo
import java.io.IOException

/** Wie [BlechakteApp], aber ohne Netz: Die Releases kommen aus [fakeReleases]. Eingetragen in robolectric.properties. */
class TestBlechakteApp : BlechakteApp() {
    val fakeReleases = FakeReleaseSource()

    override fun onCreate() {
        super.onCreate()
        container.releaseSource = fakeReleases
    }
}

class FakeReleaseSource : ReleaseSource {
    var releases: List<ReleaseInfo> = emptyList()
    var error: IOException? = null
    var calls = 0

    override suspend fun releases(): List<ReleaseInfo> {
        calls++
        error?.let { throw it }
        return releases
    }
}
