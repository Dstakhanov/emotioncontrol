package ru.emotioncontrol

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import ru.emotioncontrol.core.time.RuDates
import java.time.LocalDate

class EmotionsScreenTest : AppTestBase() {
    private fun todayEntries() = runBlocking { access.entries().observe(LocalDate.now(), LocalDate.now()).first() }

    @Test
    fun `запись, правка, удаление и отмена`() {
        rule.onNodeWithText("Отметить").performClick()
        awaitText("Найти эмоцию")
        shot("editor-start", root = 1)
        rule.onAllNodesWithText("Напряжение").onLast().performClick()
        rule.onAllNodesWithText("Тревога").onFirst().performClick()
        shot("editor-group", root = 1)
        rule.onNodeWithText("Найти эмоцию").performTextInput("увлечён")
        rule.onNodeWithText("Увлеченность").performClick()
        shot("editor-search", root = 1)
        rule.onNodeWithText("Подробнее").performClick()
        shot("editor-details", root = 1)
        rule.onNodeWithText("Сохранить").performClick()
        await { todayEntries().size == 1 }
        assertEquals(mapOf("anxiety" to 2, "absorption" to 2), todayEntries().single().emotions.associate { it.code to it.intensity })

        awaitText("Увлеченность")
        await { rule.onAllNodesWithContentDescription("${RuDates.day(LocalDate.now())}, преобладает напряжение, 1 запись").fetchSemanticsNodes().size == 1 }
        rule.onNodeWithText("Увлеченность").performClick()
        shot("editor-existing", root = 1)
        rule.onNodeWithText("Удалить запись").performScrollTo().performClick()
        await { todayEntries().isEmpty() }
        awaitText("Отменить")
        rule.onNodeWithText("Отменить").performClick()
        await { todayEntries().size == 1 }
    }

    @Test
    fun `главный экран с данными`() {
        demoEntries()
        awaitText("Созвон с заказчиком, потом прогулка")
        shot("month-light")
        rule.onNodeWithContentDescription("Предыдущий месяц").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(RuDates.month(java.time.YearMonth.now().minusMonths(1))).assertIsDisplayed()
        rule.onNodeWithContentDescription("Следующий месяц").performClick()
        rule.waitForIdle()
        shot("month-back")
    }

    @Test
    @org.robolectric.annotation.Config(qualifiers = "ru-w390dp-h844dp-night-xhdpi")
    fun `главный экран в тёмной теме`() {
        demoEntries()
        awaitText("Созвон с заказчиком, потом прогулка")
        shot("month-dark")
    }

    @Test
    fun `крупный шрифт 200 процентов`() {
        RuntimeEnvironment.setFontScale(2f)
        rule.activityRule.scenario.recreate()
        demoEntries()
        awaitText("Созвон с заказчиком, потом прогулка")
        shot("month-font200")
        rule.onAllNodesWithText("Созвон с заказчиком, потом прогулка").onFirst().performScrollTo()
        shot("month-font200-day")
        rule.onNodeWithText("Отметить").performClick()
        awaitText("Найти эмоцию")
        shot("editor-font200", root = 1)
    }

    @Test
    fun `разрешения INTERNET нет`() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val info = context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
        assertFalse(info.requestedPermissions.orEmpty().contains(android.Manifest.permission.INTERNET))
    }

    @Test
    fun `новая эмоция добавляется в словарь и выбирается снова`() {
        rule.onNodeWithText("Отметить").performClick()
        awaitText("Найти эмоцию")
        rule.onNodeWithText("Найти эмоцию").performTextInput("лёгкий азарт")
        awaitText("Ничего не нашлось")
        shot("custom-search", root = 1)
        rule.onNodeWithText("Новая эмоция").performClick()
        awaitText("Добавить")
        rule.onNodeWithText("Добавить").assertIsNotEnabled()
        rule.onAllNodesWithText("Радость").onLast().performClick()
        shot("custom-card", root = 2)
        rule.onNodeWithText("Добавить").performClick()
        awaitText("Свои")
        awaitText("Выбрано 1", substring = true)
        shot("custom-added", root = 1)
        rule.onNodeWithText("Сохранить").performClick()
        await { todayEntries().size == 1 }
        val code = todayEntries().single().emotions.single().code
        assertEquals("Лёгкий азарт", access.catalog().find(code)!!.title)
        await { rule.onAllNodesWithText("Сохранить").fetchSemanticsNodes().isEmpty() }
        awaitText("Лёгкий азарт")

        // В следующий раз эмоция уже в словаре, а повтор предлагает её же и не снимает отметку.
        rule.onNodeWithText("Отметить").performClick()
        awaitText("Найти эмоцию")
        repeat(2) {
            rule.onNodeWithText("Новая эмоция").performClick()
            awaitText("Название")
            rule.onNodeWithText("Название").performTextInput("легкий азарт")
            awaitText("уже есть в словаре", substring = true)
            shot("custom-exists", root = 2)
            rule.onNodeWithText("Выбрать").performClick()
            awaitText("Выбрано 1", substring = true)
        }
        assertEquals(1, access.catalog().custom.size)
    }

    @Test
    fun `карточка новой эмоции при шрифте 200 процентов`() {
        RuntimeEnvironment.setFontScale(2f)
        rule.activityRule.scenario.recreate()
        awaitText("Отметить")
        rule.onNodeWithText("Отметить").performClick()
        awaitText("Найти эмоцию")
        rule.onNodeWithText("Новая эмоция").performClick()
        awaitText("Название")
        rule.onNodeWithText("Название").performScrollTo().performTextInput("тревога")
        awaitText("уже есть в словаре", substring = true)
        shot("custom-card-big", root = 2)
    }
}
