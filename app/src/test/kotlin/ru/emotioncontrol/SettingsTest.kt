package ru.emotioncontrol

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import ru.emotioncontrol.reminders.Notifications
import ru.emotioncontrol.reminders.ReminderReceiver
import ru.emotioncontrol.reminders.ReminderScheduler
import ru.emotioncontrol.reminders.ReminderTimeReceiver
import ru.emotioncontrol.settings.ReminderSound
import java.time.LocalTime
import java.time.ZonedDateTime

class SettingsTest : AppTestBase() {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun openSettings() {
        awaitText("Отметить")
        rule.onNodeWithContentDescription("Настройки").performClick()
        awaitText("Тема")
    }

    private val alarms = app.getSystemService(AlarmManager::class.java)
    private val manager = app.getSystemService(NotificationManager::class.java)

    /** Хранилище настроек живёт дольше одного теста. */
    @After
    fun reset() = runBlocking {
        access.settings().setRemindersEnabled(false)
        access.settings().setReminderSound(ReminderSound.Default.uri)
    }

    private fun reminderAlarms() = shadowOf(alarms).scheduledAlarms.filter {
        shadowOf(it.operation).savedIntent.component?.className == ReminderReceiver::class.java.name
    }

    private fun planned() = reminderAlarms().size
    private fun notifications() = shadowOf(manager).allNotifications

    @Test
    fun `скрытие обоих разделов убирает навигацию, данные остаются`() {
        demoEntries()
        val before = runBlocking { access.backup().export().substringAfter("sections") }
        openSettings()
        shot("settings")
        rule.onNodeWithText("Показывать «Управление»").performScrollTo().performClick()
        rule.onNodeWithText("Показывать «Эмпатию»").performScrollTo().performClick()
        await { runBlocking { access.settings().current().let { !it.showEmpathy && !it.showRegulation } } }
        rule.onNodeWithContentDescription("Назад").performClick()
        awaitText("Отметить")
        rule.onNodeWithText("Управление").assertDoesNotExist()
        rule.onNodeWithText("Эмоции").assertDoesNotExist()
        shot("month-only")
        assertEquals(before, runBlocking { access.backup().export().substringAfter("sections") })
    }

    @Test
    fun `будильник ставится, показывает уведомление с выбранным звуком и открывает панель записи`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        openSettings()
        assertEquals(0, planned())
        rule.onNodeWithText("Напоминать отметить эмоцию").performScrollTo().performClick()
        await { planned() == 1 }
        awaitText("Звук: Как у будильника")
        shot("settings-reminders")

        // Системный список звуков возвращает выбранный.
        val sound = Uri.parse("content://media/internal/audio/media/42")
        rule.onNodeWithText("Звук: Как у будильника").performScrollTo().performClick()
        val picker = shadowOf(rule.activity).nextStartedActivityForResult.intent
        assertEquals(RingtoneManager.ACTION_RINGTONE_PICKER, picker.action)
        rule.runOnUiThread {
            shadowOf(rule.activity).receiveResult(picker, Activity.RESULT_OK, Intent().putExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, sound))
        }
        await { runBlocking { access.settings().current().reminderSound == ReminderSound.Custom(sound) } }

        reminderAlarms().single().operation!!.send()
        await { notifications().isNotEmpty() }
        val notification = notifications().single()
        assertEquals("Как вы сейчас?", notification.extras.getString("android.title"))
        val channel = manager.getNotificationChannel(notification.channelId)
        assertEquals(sound, channel.sound)
        assertEquals(AudioAttributes.USAGE_ALARM, channel.audioAttributes.usage)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertEquals(1, planned())

        // Без звука: канал пересоздаётся, старый не остаётся.
        runBlocking { access.settings().setReminderSound(null) }
        Notifications.showReminder(app, runBlocking { access.settings().current().reminderSound })
        assertNull(manager.notificationChannels.single { it.id.startsWith("reminders") }.sound)

        val intent = shadowOf(notification.contentIntent).savedIntent
        rule.activityRule.scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, intent) }
        awaitText("Что вы чувствуете?")

        runBlocking { access.settings().setRemindersEnabled(false); access.reminders().apply(access.settings().current()) }
        assertEquals(0, planned())
    }

    @Test
    fun `после перезагрузки будильник ставится снова`() {
        awaitText("Отметить")
        runBlocking { access.settings().setRemindersEnabled(true) }
        assertEquals(0, planned())
        app.sendBroadcast(Intent(Intent.ACTION_BOOT_COMPLETED).setClass(app, ReminderTimeReceiver::class.java))
        await { planned() == 1 }
    }

    @Test
    fun `экран поддержки открывает набор номера, а не звонок`() {
        openSettings()
        rule.onNodeWithText("Если сейчас очень тяжело").performScrollTo().performClick()
        awaitText("Набрать 112")
        rule.onNodeWithText("Телефон").performTextInput("+7 900 000-00-00")
        shot("crisis")
        rule.onNodeWithText("Набрать 112").assertIsDisplayed().performClick()
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_DIAL, intent.action)
        assertEquals("tel:112", intent.dataString)
        await { runBlocking { access.settings().current().contactPhone == "+7 900 000-00-00" } }
    }

    @Test
    fun `следующее напоминание сегодня или завтра`() {
        val now = ZonedDateTime.parse("2026-12-24T20:00:00+03:00")
        assertEquals(now.plusHours(1), next(now, 21))
        assertEquals(now.plusDays(1), next(now, 20))
        assertEquals(now.plusHours(1), next(now, 8, 20, 21))
        assertEquals(now.plusHours(12), next(now, 8, 20))
    }

    private fun next(now: ZonedDateTime, vararg hours: Int) = ReminderScheduler.nextOccurrence(now, hours.map { LocalTime.of(it, 0) })
}
