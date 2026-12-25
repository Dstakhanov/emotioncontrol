package ru.emotioncontrol

import android.content.Context
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.emotions.data.EntryRepository

/** Доступ к зависимостям там, где Hilt не может внедрить их сам: фоновые задачи, приёмники, тесты. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppEntryPoint {
    fun entries(): EntryRepository
    fun catalog(): EmotionCatalog

    companion object {
        fun get(context: Context): AppEntryPoint = EntryPointAccessors.fromApplication(context.applicationContext, AppEntryPoint::class.java)
    }
}
