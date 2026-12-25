package ru.emotioncontrol.emotions.data

import android.content.Context
import androidx.room.Room
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import dagger.multibindings.Multibinds
import ru.emotioncontrol.core.backup.SectionBackup
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class EmotionsModule {
    @Multibinds
    abstract fun listeners(): Set<EntriesChangedListener>

    @Binds
    @IntoSet
    abstract fun backup(impl: EmotionsBackup): SectionBackup

    companion object {
        @Provides
        @Singleton
        fun database(@ApplicationContext context: Context): EmotionsDatabase =
            Room.databaseBuilder(context, EmotionsDatabase::class.java, "emotions.db").build()

        @Provides
        fun dao(db: EmotionsDatabase): EntryDao = db.entries()
    }
}
