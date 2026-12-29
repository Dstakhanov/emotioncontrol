package ru.emotioncontrol.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.launch
import ru.emotioncontrol.AppEntryPoint
import ru.emotioncontrol.MainActivity
import ru.emotioncontrol.R
import ru.emotioncontrol.core.time.AppClock
import ru.emotioncontrol.settings.ReminderSound
import ru.emotioncontrol.settings.Settings
import java.time.LocalTime
import java.time.ZonedDateTime
import javax.inject.Inject
import ru.emotioncontrol.core.R as CoreR

/** Точный будильник. В системе всегда стоит только ближайший, после срабатывания ставится следующий. */
class ReminderScheduler @Inject constructor(@param:ApplicationContext private val context: Context, private val clock: AppClock) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    /** Ставит ближайший будильник по настройкам или убирает его. */
    fun apply(settings: Settings) {
        val alarm = PendingIntent.getBroadcast(
            context, 0, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (!settings.remindersEnabled) return alarms.cancel(alarm)
        val at = nextOccurrence(clock.now(), settings.reminderTimes).toInstant().toEpochMilli()
        // На Android 12 разрешение можно отозвать, тогда напоминание придёт с задержкой.
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        }
    }

    companion object {
        fun nextOccurrence(now: ZonedDateTime, times: List<LocalTime>): ZonedDateTime = times.minOf { time ->
            val today = now.toLocalDate().atTime(time).atZone(now.zone)
            if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
        }
    }
}

object Notifications {
    private const val CHANNEL = "reminders"
    private const val ID = 1
    private const val TAG = "Notifications"

    fun allowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun showReminder(context: Context, sound: ReminderSound) {
        if (!allowed(context)) return
        try {
            show(context, sound)
        } catch (e: SecurityException) {
            // Выбранный файл стал недоступен: лучше напомнить обычным звуком, чем промолчать.
            Log.w(TAG, "Звук напоминания недоступен", e)
            show(context, ReminderSound.Default)
        }
    }

    /** Текст всегда один и тот же: содержание записей в уведомления не попадает, поэтому его можно показать на заблокированном экране. */
    @SuppressLint("MissingPermission")
    private fun show(context: Context, sound: ReminderSound) {
        val open = PendingIntent.getActivity(
            context, 0, MainActivity.openEditorIntent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        NotificationManagerCompat.from(context).notify(
            ID,
            NotificationCompat.Builder(context, channel(context, sound.uri))
                .setSmallIcon(CoreR.drawable.ic_section_emotions)
                .setContentTitle(context.getString(R.string.reminder_title))
                .setContentText(context.getString(R.string.reminder_text))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }

    /** Android не даёт менять звук созданного канала, поэтому у каждого звука свой канал, а прежний удаляется. */
    private fun channel(context: Context, sound: Uri?): String {
        val id = "$CHANNEL-${sound.toString().hashCode().toUInt().toString(16)}"
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.notificationChannels.filter { it.id.startsWith(CHANNEL) && it.id != id }.forEach { manager.deleteNotificationChannel(it.id) }
        manager.createNotificationChannel(
            // Высокая важность: уведомление всплывает поверх экрана.
            NotificationChannel(id, context.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(sound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                enableVibration(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            },
        )
        return id
    }
}

/** Срабатывает по будильнику: показывает уведомление и ставит следующий. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = withSettings(context) { settings, scheduler ->
        scheduler.apply(settings)
        if (settings.remindersEnabled) Notifications.showReminder(context, settings.reminderSound)
    }
}

/** Будильник пропадает при перезагрузке и сбивается при переводе часов и смене пояса, поэтому ставится заново. */
class ReminderTimeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Напоминания прежней версии приложения работали через WorkManager.
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) WorkManager.getInstance(context).cancelAllWorkByTag("reminder")
        withSettings(context) { settings, scheduler -> scheduler.apply(settings) }
    }
}

private fun BroadcastReceiver.withSettings(context: Context, block: (Settings, ReminderScheduler) -> Unit) {
    val pending = goAsync()
    val deps = AppEntryPoint.get(context)
    deps.scope().launch {
        try {
            block(deps.settings().current(), deps.reminders())
        } finally {
            pending.finish()
        }
    }
}
