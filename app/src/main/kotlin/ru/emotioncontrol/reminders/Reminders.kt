package ru.emotioncontrol.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.launch
import ru.emotioncontrol.AppEntryPoint
import ru.emotioncontrol.MainActivity
import ru.emotioncontrol.R
import ru.emotioncontrol.core.time.AppClock
import ru.emotioncontrol.settings.Settings
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import javax.inject.Inject
import ru.emotioncontrol.core.R as CoreR

/** Планирует напоминания через WorkManager. Точных будильников нет, поэтому возможна задержка на несколько минут. */
class ReminderScheduler @Inject constructor(@param:ApplicationContext private val context: Context, private val clock: AppClock) {
    /** Пересоздаёт все напоминания по настройкам. */
    fun apply(settings: Settings) {
        WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
        if (settings.remindersEnabled) settings.reminderTimes.forEach(::scheduleNext)
    }

    fun scheduleNext(time: LocalTime) {
        val now = clock.now()
        val at = nextOccurrence(now, time)
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(Duration.between(now, at))
            .setInputData(workDataOf(ReminderWorker.TIME to time.toString()))
            .addTag(TAG)
            .build()
        // День в имени: задача может запланировать следующую, не отменив саму себя.
        WorkManager.getInstance(context).enqueueUniqueWork("$TAG-$time-${at.toLocalDate()}", ExistingWorkPolicy.KEEP, request)
    }

    companion object {
        const val TAG = "reminder"

        fun nextOccurrence(now: ZonedDateTime, time: LocalTime): ZonedDateTime {
            val today = now.toLocalDate().atTime(time).atZone(now.zone)
            return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
        }
    }
}

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val time = inputData.getString(TIME)?.let(LocalTime::parse) ?: return Result.success()
        val deps = AppEntryPoint.get(applicationContext)
        val settings = deps.settings().current()
        if (settings.remindersEnabled && time in settings.reminderTimes) {
            Notifications.showReminder(applicationContext)
            deps.reminders().scheduleNext(time)
        }
        return Result.success()
    }

    companion object {
        const val TIME = "time"
    }
}

object Notifications {
    private const val CHANNEL = "reminders"
    private const val ID = 1

    fun allowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Текст всегда один и тот же: содержание записей в уведомления не попадает. */
    @SuppressLint("MissingPermission")
    fun showReminder(context: Context) {
        if (!allowed(context)) return
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(
            context, 0, MainActivity.openEditorIntent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        manager.notify(
            ID,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(CoreR.drawable.ic_section_emotions)
                .setContentTitle(context.getString(R.string.reminder_title))
                .setContentText(context.getString(R.string.reminder_text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}

/** После перевода часов, смены пояса и обновления приложения время напоминаний считается заново. */
class ReminderTimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val deps = AppEntryPoint.get(context)
        deps.scope().launch {
            try {
                deps.reminders().apply(deps.settings().current())
            } finally {
                pending.finish()
            }
        }
    }
}
