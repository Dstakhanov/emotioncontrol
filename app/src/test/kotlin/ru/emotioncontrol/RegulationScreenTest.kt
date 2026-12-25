package ru.emotioncontrol

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import ru.emotioncontrol.regulation.data.Technique

class RegulationScreenTest : AppTestBase() {
    private val repository get() = access.regulation()

    private fun open(card: String) {
        awaitText("Отметить")
        click("Управление")
        awaitText("Помочь себе сейчас")
        click(card)
    }

    private fun click(text: String) = rule.onNodeWithText(text).performClick()
    private fun scrollClick(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()

    @Test
    fun `техника проходится целиком и попадает в статистику`() {
        runBlocking { repeat(2) { repository.saveSession(Technique.PAUSE, null, 7, 5, it.toLong(), 30) } }
        awaitText("Отметить")
        click("Управление")
        awaitText("Помочь себе сейчас")
        shot("regulation")
        click("Помочь себе сейчас")
        awaitText("Что вы сейчас чувствуете?")
        click("Пропустить")
        awaitText("Какое сейчас напряжение?")
        rule.onNodeWithContentDescription("Напряжение").performSemanticsAction(SemanticsActions.SetProgress) { it(8f) }
        shot("help-before")
        click("Далее")
        awaitText("Выберите технику")
        rule.onNodeWithText("Применялась", substring = true).assertDoesNotExist()
        shot("help-choose")
        scrollClick("Пауза")
        repeat(3) { click("Дальше") }
        shot("pause")
        click("Завершить")
        awaitText("Какое напряжение теперь?")
        rule.onNodeWithContentDescription("Напряжение").performSemanticsAction(SemanticsActions.SetProgress) { it(3f) }
        click("Сохранить")
        awaitText("Помочь себе сейчас")
        val stats = runBlocking { repository.stats.first() }.single()
        assertEquals(3, stats.rated)
        assertEquals(-3.0, stats.averageChange!!, 0.001)

        click("Помочь себе сейчас")
        awaitText("Что вы сейчас чувствуете?")
        click("Пропустить")
        click("Далее")
        awaitText("Применялась 3 раза, напряжение в среднем −3,0")
        for ((title, name) in listOf("Дыхание" to "breathing", "Расслабление мышц" to "muscles", "Другой взгляд" to "reframe", "Отделить мысль" to "defusion")) {
            scrollClick(title)
            shot(name)
            rule.onNodeWithContentDescription("Назад").performClick()
        }
    }

    @Test
    fun `разбор ситуации сохраняется черновиком и завершается`() {
        runBlocking { repository.activateValue("honesty", "Честность") }
        open("Разобрать ситуацию")
        awaitText("Здесь появятся ваши разборы.")
        click("Новый разбор")
        awaitText("Что произошло?")
        rule.onNode(hasSetTextAction()).performTextInput("Коллега перебил меня на встрече")
        await { runBlocking { repository.situations.first().singleOrNull()?.situation?.facts == "Коллега перебил меня на встрече" } }
        shot("situation-1")
        rule.onNodeWithContentDescription("Назад").performClick()
        awaitText("Черновик", substring = true)
        click("Коллега перебил меня на встрече")
        awaitText("Что произошло?")
        click("Далее")
        awaitText("Что я подумал?")
        click("Пропустить")
        awaitText("Что я почувствовал?")
        shot("situation-3")
        click("Пропустить")
        awaitText("Где это было в теле?")
        click("Пропустить")
        awaitText("Что я сделал?")
        click("Пропустить")
        awaitText("Какая моя ценность была задета?")
        click("Честность")
        click("Далее")
        awaitText("Как я хочу поступить в следующий раз?")
        rule.onNode(hasSetTextAction()).performTextInput("Попросить договорить")
        click("Готово")
        awaitText("Новый разбор")
        val saved = runBlocking { repository.situations.first() }.single().situation
        assertFalse(saved.isDraft)
        assertEquals("honesty", saved.valueId)
        assertEquals("Попросить договорить", saved.nextTime)
        click("Коллега перебил меня на встрече")
        awaitText("Честность")
        shot("situation-view")
        rule.onNodeWithContentDescription("Удалить").performClick()
        click("Удалить")
        awaitText("Здесь появятся ваши разборы.")
    }

    @Test
    fun `ценность выбирается, оценивается и получает шаг`() {
        open("Мои ценности")
        awaitText("Выбрать")
        scrollClick("Здоровье")
        scrollClick("Семья")
        await { runBlocking { repository.values.first().size == 2 } }
        shot("values")
        scrollClick("Здоровье")
        awaitText("Оценка недели")
        rule.onNodeWithText("Что это значит для меня?").performTextInput("Высыпаться")
        scrollClick("Сохранить оценку")
        awaitText("Последняя оценка", substring = true)
        rule.onNodeWithText("Новый шаг").performScrollTo().performTextInput("Лечь до полуночи")
        shot("value")
        scrollClick("Добавить")
        await { runBlocking { repository.steps("health").first().singleOrNull()?.title == "Лечь до полуночи" } }
        scrollClick("Лечь до полуночи")
        await { runBlocking { repository.steps("health").first().single().doneAt != null } }
        scrollClick("Убрать из списка")
        rule.onNodeWithText("Убрать «Здоровье»?").assertExists()
        shot("value-remove")
    }
}
