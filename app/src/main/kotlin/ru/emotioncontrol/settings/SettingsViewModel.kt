package ru.emotioncontrol.settings

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.emotioncontrol.R
import ru.emotioncontrol.core.backup.BackupException
import ru.emotioncontrol.core.backup.BackupManager
import ru.emotioncontrol.core.backup.ImportMode
import ru.emotioncontrol.core.backup.ParsedBackup
import ru.emotioncontrol.core.time.AppClock
import ru.emotioncontrol.core.ui.ThemeMode
import ru.emotioncontrol.reminders.ReminderScheduler
import java.io.IOException
import java.time.LocalTime
import javax.inject.Inject

data class SettingsState(
    val settings: Settings = Settings(),
    val busy: Boolean = false,
    /** Проверенный файл ждёт выбора режима. */
    val pendingImport: ParsedBackup? = null,
    @param:StringRes val message: Int? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val repository: SettingsRepository,
    private val reminders: ReminderScheduler,
    private val backup: BackupManager,
    private val clock: AppClock,
) : ViewModel() {
    private val resolver: ContentResolver = context.contentResolver

    private data class Transient(val busy: Boolean = false, val pendingImport: ParsedBackup? = null, @param:StringRes val message: Int? = null)

    private val transient = MutableStateFlow(Transient())

    val state: StateFlow<SettingsState> = combine(repository.settings, transient) { settings, now ->
        SettingsState(settings, now.busy, now.pendingImport, now.message)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsState())

    val exportFileName: String get() = "emotioncontrol-backup-${clock.now().toLocalDate()}.json"

    fun setTheme(value: ThemeMode) = launch { repository.setTheme(value) }
    fun setShowRegulation(value: Boolean) = launch { repository.setShowRegulation(value) }
    fun setShowEmpathy(value: Boolean) = launch { repository.setShowEmpathy(value) }

    fun setReminders(enabled: Boolean) = launch {
        repository.setRemindersEnabled(enabled)
        reminders.apply(repository.current())
    }

    fun notificationsDenied() = show(R.string.settings_reminders_denied)

    /** [old] = null добавляет время, [new] = null убирает. */
    fun changeReminder(old: LocalTime?, new: LocalTime?) = launch {
        repository.setReminderTimes(repository.current().reminderTimes - listOfNotNull(old).toSet() + listOfNotNull(new))
        reminders.apply(repository.current())
    }

    /** Звук читается в момент напоминания, перестраивать расписание не нужно. */
    fun setReminderSound(uri: Uri?) = launch { repository.setReminderSound(uri) }

    fun export(uri: Uri) = work(R.string.export_failed) {
        val text = backup.export()
        withContext(Dispatchers.IO) {
            (resolver.openOutputStream(uri, "wt") ?: throw IOException("Файл недоступен")).use { it.write(text.toByteArray()) }
        }
        repository.setLastExport(clock.now().toInstant().toEpochMilli())
        show(R.string.export_done)
    }

    /** Читает и полностью проверяет файл. Данные пока не меняются. */
    fun openImport(uri: Uri) = work(R.string.import_unreadable) {
        val text = withContext(Dispatchers.IO) {
            (resolver.openInputStream(uri) ?: throw IOException("Файл недоступен")).use { it.readBytes().decodeToString() }
        }
        val parsed = backup.parse(text)
        transient.update { it.copy(pendingImport = parsed) }
    }

    fun import(mode: ImportMode) {
        val parsed = transient.value.pendingImport ?: return
        cancelImport()
        work(R.string.import_failed) {
            backup.import(parsed, mode)
            show(R.string.import_done)
        }
    }

    fun cancelImport() = transient.update { it.copy(pendingImport = null) }

    fun messageShown() = transient.update { it.copy(message = null) }

    private fun show(@StringRes message: Int) = transient.update { it.copy(message = message) }

    private fun work(@StringRes failure: Int, block: suspend () -> Unit) {
        if (transient.value.busy) return
        transient.update { it.copy(busy = true) }
        launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                Log.w(TAG, "Файл отклонён", e)
                show(
                    when (e.reason) {
                        BackupException.Reason.NOT_A_BACKUP -> R.string.import_not_backup
                        BackupException.Reason.NEWER_VERSION -> R.string.import_newer
                        BackupException.Reason.DAMAGED -> R.string.import_damaged
                    },
                )
            } catch (e: Exception) {
                Log.w(TAG, "Экспорт или импорт не удался", e)
                show(failure)
            } finally {
                transient.update { it.copy(busy = false) }
            }
        }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    private companion object {
        const val TAG = "Settings"
    }
}
