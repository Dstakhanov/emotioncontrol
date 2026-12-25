package ru.emotioncontrol.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.Binds
import dagger.Module
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.emotioncontrol.core.AppScope
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.time.AppClock
import ru.emotioncontrol.emotions.data.EntriesChangedListener
import ru.emotioncontrol.emotions.data.EntryRepository
import java.time.Duration
import java.time.LocalDate
import javax.inject.Inject

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun controller(): WidgetController
    fun entries(): EntryRepository
    fun catalog(): EmotionCatalog
    fun clock(): AppClock

    @AppScope
    fun scope(): CoroutineScope

    companion object {
        fun get(context: Context): WidgetEntryPoint = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
    }
}

/** Записи изменились в приложении, виджете или при импорте: перерисовать все виджеты. */
class WidgetRefresher @Inject constructor(@param:ApplicationContext private val context: Context) : EntriesChangedListener {
    override suspend fun onEntriesChanged() {
        val widget = EmotionWidget()
        GlanceAppWidgetManager(context).getGlanceIds(EmotionWidget::class.java).forEach { id ->
            updateAppWidgetState(context, id) { it[REFRESH_KEY] = System.nanoTime() }
            widget.update(context, id)
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class WidgetModule {
    @Binds
    @IntoSet
    abstract fun refresher(impl: WidgetRefresher): EntriesChangedListener
}

/** Применяет действие к состоянию экземпляра виджета. Действия идут строго по очереди: на этом держится защита от двойного нажатия. */
internal object WidgetActions {
    private val mutex = Mutex()

    suspend fun apply(context: Context, id: GlanceId, action: WidgetAction) = mutex.withLock {
        val old = getAppWidgetState(context, PreferencesGlanceStateDefinition, id).widgetState()
        val new = WidgetEntryPoint.get(context).controller().handle(old, action)
        if (new != old) updateAppWidgetState(context, id) { it[STATE_KEY] = WidgetJson.encodeToString(WidgetState.serializer(), new) }
        EmotionWidget().update(context, id)
        val saved = new.saved
        if (saved != null && saved != old.saved) ResetWorker.schedule(context, GlanceAppWidgetManager(context).getAppWidgetId(id), saved.entryId)
    }
}

class WidgetActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val action = parameters[ACTION] ?: return
        WidgetActions.apply(context, glanceId, WidgetJson.decodeFromString(WidgetAction.serializer(), action))
    }

    companion object {
        val ACTION = ActionParameters.Key<String>("action")
    }
}

class EmotionWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = EmotionWidget()

    override fun onUpdate(context: Context, appWidgetManager: android.appwidget.AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        DayChangeWorker.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WorkManager.getInstance(context).cancelAllWorkByTag(DayChangeWorker.TAG)
    }
}

class TimeChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        WidgetEntryPoint.get(context).scope().launch {
            try {
                if (hasWidgets(context)) {
                    WorkManager.getInstance(context).cancelAllWorkByTag(DayChangeWorker.TAG)
                    DayChangeWorker.schedule(context)
                    WidgetRefresher(context).onEntriesChanged()
                }
            } finally {
                pending.finish()
            }
        }
    }
}

private suspend fun hasWidgets(context: Context) = GlanceAppWidgetManager(context).getGlanceIds(EmotionWidget::class.java).isNotEmpty()

/** Возвращает виджет к выбору группы примерно через минуту после сохранения. */
class ResetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val manager = GlanceAppWidgetManager(applicationContext)
        val appWidgetId = inputData.getInt(WIDGET_ID, -1)
        val entryId = inputData.getString(ENTRY_ID) ?: return Result.success()
        val id = manager.getGlanceIds(EmotionWidget::class.java).find { manager.getAppWidgetId(it) == appWidgetId } ?: return Result.success()
        WidgetActions.apply(applicationContext, id, WidgetAction.Timeout(entryId))
        return Result.success()
    }

    companion object {
        private const val WIDGET_ID = "widget"
        private const val ENTRY_ID = "entry"

        fun schedule(context: Context, appWidgetId: Int, entryId: String) {
            val request = OneTimeWorkRequestBuilder<ResetWorker>()
                .setInitialDelay(Duration.ofMinutes(1))
                .setInputData(workDataOf(WIDGET_ID to appWidgetId, ENTRY_ID to entryId))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("widget-reset-$appWidgetId", ExistingWorkPolicy.REPLACE, request)
        }
    }
}

/** Сдвигает мини-график после полуночи и планирует следующую полночь. */
class DayChangeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (hasWidgets(applicationContext)) {
            WidgetRefresher(applicationContext).onEntriesChanged()
            schedule(applicationContext)
        }
        return Result.success()
    }

    companion object {
        const val TAG = "widget-day"

        fun schedule(context: Context) {
            val now = WidgetEntryPoint.get(context).clock().now()
            val day: LocalDate = now.toLocalDate().plusDays(1)
            val request = OneTimeWorkRequestBuilder<DayChangeWorker>()
                .setInitialDelay(Duration.between(now, day.atStartOfDay(now.zone)).plusSeconds(5))
                .addTag(TAG)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("$TAG-$day", ExistingWorkPolicy.KEEP, request)
        }
    }
}
