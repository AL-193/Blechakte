package de.blechakte.domain.backup

/** Hinweis auf der Startseite: Es gibt Daten, die seit [unsavedDays] Tagen in keinem Backup stehen. */
data class BackupNotice(
    /** null = der App ist kein Backup bekannt. */
    val lastBackupMillis: Long?,
    val unsavedDays: Int,
)

/**
 * Wann an ein Backup erinnert wird. Maßgeblich ist die älteste Änderung, die noch in keinem Backup steht, nicht das Alter
 * des Backups: Wer nichts einträgt, wird nicht erinnert, egal wie alt das letzte Backup ist.
 */
object BackupReminderLogic {
    const val DAY_MS = 24 * 60 * 60_000L

    /** So lange dürfen Änderungen ungesichert bleiben, wenn es schon ein Backup gibt. */
    const val AFTER_DAYS = 30

    /** Ohne bekanntes Backup früher: Dann stünde bei einem Verlust alles auf dem Spiel. */
    const val FIRST_AFTER_DAYS = 7

    /** „Später“ blendet den Hinweis so lange aus. */
    const val SNOOZE_DAYS = 7

    /**
     * @param lastBackupMillis 0 = der App ist keins bekannt
     * @param oldestUnsavedMillis älteste Änderung nach dem letzten Backup; null = alles gesichert oder keine Daten
     */
    fun notice(now: Long, lastBackupMillis: Long, oldestUnsavedMillis: Long?, snoozedUntilMillis: Long): BackupNotice? {
        if (oldestUnsavedMillis == null) return null
        // Ein Ende weiter weg als eine volle Pause kann nur von einer verstellten Uhr stammen und sperrt nicht.
        if (now < snoozedUntilMillis && snoozedUntilMillis - now <= SNOOZE_DAYS * DAY_MS) return null
        val days = ((now - oldestUnsavedMillis) / DAY_MS).toInt()
        val limit = if (lastBackupMillis > 0) AFTER_DAYS else FIRST_AFTER_DAYS
        return if (days >= limit) BackupNotice(lastBackupMillis.takeIf { it > 0 }, days) else null
    }
}
