package ru.emotioncontrol

import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Снимки остальных экранов в тёмной теме и с шрифтом 200 %: всё открывается, нажимается и попадает в build/screens. */
class AppearanceTest : AppTestBase() {
    private fun scrollClick(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()
    private fun back() = rule.onNodeWithContentDescription("Назад").performClick()

    private fun walk(suffix: String) {
        awaitText("Отметить")
        rule.onNodeWithContentDescription("Настройки").performClick()
        awaitText("Тема")
        shot("settings-$suffix")
        scrollClick("Экспорт в файл")
        shot("export-$suffix", root = 1)
        rule.onNodeWithText("Отмена").performClick()
        scrollClick("Если сейчас очень тяжело")
        awaitText("Набрать 112")
        shot("crisis-$suffix")
        back()
        awaitText("Тема")
        back()

        runBlocking {
            access.regulation().activateValue("family", "Семья")
            access.regulation().saveReview("family", 9, 6)
        }
        rule.onNodeWithText("Управление").performClick()
        awaitText("Помочь себе сейчас")
        shot("regulation-$suffix")
        scrollClick("Мои ценности")
        awaitText("Семья")
        scrollClick("Семья")
        awaitText("Оценка недели")
        shot("value-$suffix")
        back()
        awaitText("Выбрать")
        back()
        scrollClick("Помочь себе сейчас")
        rule.onNodeWithText("Пропустить").performClick()
        shot("help-before-$suffix")
        rule.onNodeWithText("Далее").performClick()
        scrollClick("Дыхание")
        shot("breathing-$suffix")
        repeat(4) { back() }

        rule.onNodeWithText("Эмпатия").performClick()
        awaitText("Практика дня")
        shot("empathy-$suffix")
        scrollClick("Ситуации")
        awaitText("Коллега три дня", substring = true)
        rule.onNodeWithText("Коллега три дня", substring = true).performClick()
        scrollClick("Обида")
        rule.onNodeWithText("Проверить догадку").performClick()
        shot("scenario-$suffix")
    }

    @Test
    @Config(qualifiers = "ru-w390dp-h844dp-night-xhdpi")
    fun `тёмная тема`() = walk("dark")

    @Test
    fun `шрифт 200 процентов`() {
        RuntimeEnvironment.setFontScale(2f)
        rule.activityRule.scenario.recreate()
        walk("font200")
    }
}
