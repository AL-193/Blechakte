package de.blechakte.domain

import de.blechakte.domain.backup.BackupNotice
import de.blechakte.domain.backup.BackupReminderLogic
import de.blechakte.domain.backup.BackupReminderLogic.DAY_MS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BackupReminderLogicTest {
    private val now = 1_000 * DAY_MS

    private fun notice(lastDaysAgo: Int?, unsavedDaysAgo: Int?, snoozedUntil: Long = 0) = BackupReminderLogic.notice(
        now, lastDaysAgo?.let { now - it * DAY_MS } ?: 0L, unsavedDaysAgo?.let { now - it * DAY_MS }, snoozedUntil,
    )

    @Test
    fun `ohne ungesicherte Aenderungen nie, auch bei altem Backup`() {
        assertNull(notice(lastDaysAgo = 400, unsavedDaysAgo = null))
        assertNull(notice(lastDaysAgo = null, unsavedDaysAgo = null))
    }

    @Test
    fun `altes Backup, aber frische Aenderung wartet`() {
        assertNull(notice(lastDaysAgo = 400, unsavedDaysAgo = 1))
        assertNull(notice(lastDaysAgo = 40, unsavedDaysAgo = 29))
        assertEquals(BackupNotice(now - 40 * DAY_MS, 30), notice(lastDaysAgo = 40, unsavedDaysAgo = 30))
    }

    @Test
    fun `ohne bekanntes Backup nach einer Woche`() {
        assertNull(notice(lastDaysAgo = null, unsavedDaysAgo = 6))
        assertEquals(BackupNotice(null, 7), notice(lastDaysAgo = null, unsavedDaysAgo = 7))
    }

    @Test
    fun `Spaeter blendet aus, eine verstellte Uhr sperrt nicht`() {
        assertNull(notice(40, 35, snoozedUntil = now + 1))
        assertNotNull(notice(40, 35, snoozedUntil = now))
        assertNotNull(notice(40, 35, snoozedUntil = now + 300 * DAY_MS))
    }
}
