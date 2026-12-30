package ru.emotioncontrol.settings

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import ru.emotioncontrol.core.ui.ThemeMode
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton
import android.provider.Settings as AndroidSettings

/** Звук напоминания. Хранится строкой: нет значения, пустая строка или адрес звука. */
sealed interface ReminderSound {
    val uri: Uri?

    /** Звук будильника, выбранный в настройках телефона. */
    data object Default : ReminderSound {
        override val uri: Uri = AndroidSettings.System.DEFAULT_ALARM_ALERT_URI
    }

    data object Silent : ReminderSound {
        override val uri: Uri? = null
    }

    data class Custom(override val uri: Uri) : ReminderSound
}

data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val showRegulation: Boolean = true,
    val showEmpathy: Boolean = true,
    val remindersEnabled: Boolean = false,
    /** От одного до трёх разных значений по возрастанию. */
    val reminderTimes: List<LocalTime> = listOf(LocalTime.of(20, 0)),
    val reminderSound: ReminderSound = ReminderSound.Default,
    /** Время последнего экспорта, мс. */
    val lastExport: Long? = null,
    val contactPhone: String = "",
) {
    companion object {
        const val MAX_REMINDERS = 3
    }
}

private val Context.store by preferencesDataStore("settings")

@Singleton
class SettingsRepository @Inject constructor(@param:ApplicationContext private val context: Context) {
    val settings: Flow<Settings> = context.store.data.map { it.toSettings() }

    suspend fun current(): Settings = settings.first()

    suspend fun setTheme(value: ThemeMode) = edit(THEME, value.name)
    suspend fun setShowRegulation(value: Boolean) = edit(SHOW_REGULATION, value)
    suspend fun setShowEmpathy(value: Boolean) = edit(SHOW_EMPATHY, value)
    suspend fun setRemindersEnabled(value: Boolean) = edit(REMINDERS, value)
    suspend fun setLastExport(value: Long) = edit(LAST_EXPORT, value)
    suspend fun setContactPhone(value: String) = edit(CONTACT, value)

    /** [uri] = null: без звука. */
    suspend fun setReminderSound(uri: Uri?) = edit(REMINDER_SOUND, uri?.toString().orEmpty())

    suspend fun setReminderTimes(times: List<LocalTime>) {
        val clean = times.distinct().sorted().take(Settings.MAX_REMINDERS)
        if (clean.isNotEmpty()) edit(REMINDER_TIMES, clean.joinToString(","))
    }

    private suspend fun <T> edit(key: Preferences.Key<T>, value: T) {
        context.store.edit { it[key] = value }
    }

    private fun Preferences.toSettings(): Settings {
        val default = Settings()
        return Settings(
            theme = ThemeMode.entries.find { it.name == this[THEME] } ?: default.theme,
            showRegulation = this[SHOW_REGULATION] ?: default.showRegulation,
            showEmpathy = this[SHOW_EMPATHY] ?: default.showEmpathy,
            remindersEnabled = this[REMINDERS] ?: default.remindersEnabled,
            reminderTimes = this[REMINDER_TIMES]?.split(",")?.map(LocalTime::parse) ?: default.reminderTimes,
            reminderSound = when (val sound = this[REMINDER_SOUND]) {
                null, ReminderSound.Default.uri.toString() -> ReminderSound.Default
                "" -> ReminderSound.Silent
                else -> ReminderSound.Custom(sound.toUri())
            },
            lastExport = this[LAST_EXPORT],
            contactPhone = this[CONTACT].orEmpty(),
        )
    }

    private companion object {
        val THEME = stringPreferencesKey("theme")
        val SHOW_REGULATION = booleanPreferencesKey("show_regulation")
        val SHOW_EMPATHY = booleanPreferencesKey("show_empathy")
        val REMINDERS = booleanPreferencesKey("reminders")
        val REMINDER_TIMES = stringPreferencesKey("reminder_times")
        val REMINDER_SOUND = stringPreferencesKey("reminder_sound")
        val LAST_EXPORT = longPreferencesKey("last_export")
        val CONTACT = stringPreferencesKey("contact_phone")
    }
}
