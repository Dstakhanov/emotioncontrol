package ru.emotioncontrol.core

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import ru.emotioncontrol.core.backup.BackupManager
import ru.emotioncontrol.core.backup.SectionBackup
import ru.emotioncontrol.core.emotions.CustomEmotionFile
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.time.AppClock
import java.io.File
import java.time.ZonedDateTime
import javax.inject.Qualifier
import javax.inject.Singleton

/** Область корутин на всё время жизни процесса: для записей, которые нельзя терять при уходе с экрана. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppScope

@Module
@InstallIn(SingletonComponent::class)
abstract class CoreModule {
    @Multibinds
    abstract fun backups(): Set<SectionBackup>

    companion object {
        @Provides
        @Singleton
        fun catalog(@ApplicationContext context: Context): EmotionCatalog =
            EmotionCatalog.parse(
                context.resources.openRawResource(R.raw.emotions).bufferedReader().use { it.readText() },
                CustomEmotionFile(File(context.filesDir, "custom-emotions.json")),
            )

        @Provides
        @Singleton
        fun clock(): AppClock = AppClock { ZonedDateTime.now() }

        @Provides
        @Singleton
        @AppScope
        fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        @Provides
        @Singleton
        fun backupManager(@ApplicationContext context: Context, sections: Set<@JvmSuppressWildcards SectionBackup>, catalog: EmotionCatalog, clock: AppClock): BackupManager =
            BackupManager(sections, catalog, File(context.filesDir, "before-import.json"), clock)
    }
}
