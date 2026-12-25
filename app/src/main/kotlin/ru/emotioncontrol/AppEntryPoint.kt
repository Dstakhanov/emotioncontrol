package ru.emotioncontrol

import android.content.Context
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import ru.emotioncontrol.core.AppScope
import ru.emotioncontrol.core.backup.BackupManager
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.emotions.data.EntryRepository
import ru.emotioncontrol.empathy.data.EmpathyContent
import ru.emotioncontrol.empathy.data.EmpathyRepository
import ru.emotioncontrol.regulation.data.RegulationRepository
import ru.emotioncontrol.reminders.ReminderScheduler
import ru.emotioncontrol.settings.SettingsRepository

/** Доступ к зависимостям там, где Hilt не может внедрить их сам: фоновые задачи, приёмники, тесты. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppEntryPoint {
    fun entries(): EntryRepository
    fun catalog(): EmotionCatalog
    fun settings(): SettingsRepository
    fun reminders(): ReminderScheduler
    fun backup(): BackupManager
    fun regulation(): RegulationRepository
    fun empathy(): EmpathyRepository
    fun empathyContent(): EmpathyContent

    @AppScope
    fun scope(): CoroutineScope

    companion object {
        fun get(context: Context): AppEntryPoint = EntryPointAccessors.fromApplication(context.applicationContext, AppEntryPoint::class.java)
    }
}
