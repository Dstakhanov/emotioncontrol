package ru.emotioncontrol.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context

/** Предложение добавить виджет на главный экран. Не каждый лаунчер это умеет. */
object WidgetPinner {
    fun isSupported(context: Context): Boolean = AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

    fun request(context: Context): Boolean =
        AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, EmotionWidgetReceiver::class.java), null, null)
}
