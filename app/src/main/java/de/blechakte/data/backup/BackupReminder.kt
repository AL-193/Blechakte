package de.blechakte.data.backup

import de.blechakte.data.db.BackupStateDao
import de.blechakte.data.settings.AppSettings
import de.blechakte.domain.backup.BackupNotice
import de.blechakte.domain.backup.BackupReminderLogic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Merkt sich, wann zuletzt gesichert wurde, und erinnert an ein Backup. Der Stand gehört zum Gerät, nicht ins Backup. */
class BackupReminder(
    private val settings: AppSettings,
    private val dao: BackupStateDao,
    private val now: () -> Long = System::currentTimeMillis,
) {
    data class State(val lastBackupMillis: Long, val snoozedUntilMillis: Long, val enabled: Boolean)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Hinweis für die Startseite; null = keine Karte. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val notice: Flow<BackupNotice?> = state.flatMapLatest { s ->
        if (!s.enabled) flowOf(null)
        else dao.oldestChangeAfter(s.lastBackupMillis).map { oldest ->
            BackupReminderLogic.notice(now(), s.lastBackupMillis, oldest, s.snoozedUntilMillis)
        }
    }

    var enabled: Boolean
        get() = settings.backupReminderEnabled
        set(value) {
            settings.backupReminderEnabled = value
            _state.value = read()
        }

    /** Nach einem geschriebenen Backup mit dem Stand von [createdAtMillis]. */
    fun saved(createdAtMillis: Long) {
        restored(createdAtMillis)
        _state.value = read()
    }

    /**
     * Nach einer Wiederherstellung: Der Stand der App steht in dem Backup von [createdAtMillis]. Meldet bewusst nichts an
     * [notice], weil die Datenbank bis zum Neustart der App geschlossen ist.
     */
    fun restored(createdAtMillis: Long) {
        // Eine Zeit in der Zukunft (Uhr verstellt) würde sonst alle Änderungen bis dahin als gesichert ansehen.
        settings.storeBackupTime(createdAtMillis.coerceAtMost(now()))
    }

    /** „Später“: für eine Woche ausblenden. */
    fun snooze() {
        settings.backupSnoozedUntilMillis = now() + BackupReminderLogic.SNOOZE_DAYS * BackupReminderLogic.DAY_MS
        _state.value = read()
    }

    private fun read() = State(settings.lastBackupMillis, settings.backupSnoozedUntilMillis, settings.backupReminderEnabled)
}
