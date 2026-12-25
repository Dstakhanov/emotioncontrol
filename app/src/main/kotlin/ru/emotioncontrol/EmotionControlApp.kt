package ru.emotioncontrol

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.runBlocking
import ru.emotioncontrol.core.backup.BackupManager
import javax.inject.Inject

@HiltAndroidApp
class EmotionControlApp : Application() {
    @Inject
    lateinit var backup: BackupManager

    override fun onCreate() {
        super.onCreate()
        // Редкий случай: приложение закрылось посреди импорта. Ждём возврата данных, чтобы не показать и не дополнить половину.
        if (backup.needsRecovery) runBlocking { backup.recover() }
    }
}
