package ru.emotioncontrol

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import ru.emotioncontrol.reminders.ReminderScheduler
import ru.emotioncontrol.reminders.ReminderWorker
import java.time.LocalTime
import java.time.ZonedDateTime

class SettingsTest : AppTestBase() {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun openSettings() {
        awaitText("Отметить")
        rule.onNodeWithContentDescription("Настройки").performClick()
        awaitText("Тема")
    }

    private fun planned() = WorkManager.getInstance(app).getWorkInfosByTag(ReminderScheduler.TAG).get().count { it.state == WorkInfo.State.ENQUEUED }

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
    fun `напоминания планируются и открывают панель записи`() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        openSettings()
        assertEquals(0, planned())
        rule.onNodeWithText("Напоминать отметить эмоцию").performScrollTo().performClick()
        await { planned() == 1 }

        val worker = TestListenableWorkerBuilder<ReminderWorker>(app, workDataOf(ReminderWorker.TIME to "20:00")).build()
        assertEquals(ListenableWorker.Result.success(), runBlocking { worker.doWork() })
        val notifications = shadowOf(app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).allNotifications
        assertEquals("Как вы сейчас?", notifications.single().extras.getString("android.title"))

        val intent = shadowOf(notifications.single().contentIntent).savedIntent
        rule.activityRule.scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, intent) }
        awaitText("Что вы чувствуете?")

        runBlocking { access.settings().setRemindersEnabled(false); access.reminders().apply(access.settings().current()) }
        await { planned() == 0 }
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
        assertEquals(now.plusHours(1), ReminderScheduler.nextOccurrence(now, LocalTime.of(21, 0)))
        assertEquals(now.plusDays(1), ReminderScheduler.nextOccurrence(now, LocalTime.of(20, 0)))
        assertTrue(ReminderScheduler.nextOccurrence(now, LocalTime.of(8, 0)).isAfter(now))
    }
}
