package ru.emotioncontrol

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class EmpathyScreenTest : AppTestBase() {
    private val repository get() = access.empathy()

    private fun click(text: String) = rule.onNodeWithText(text).performClick()
    private fun scrollClick(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()

    private fun openEmpathy() {
        awaitText("Отметить")
        click("Эмпатия")
        awaitText("Практика дня")
    }

    @Test
    fun `ситуация проходится за три шага`() {
        openEmpathy()
        shot("empathy")
        click("Ситуации")
        awaitText("Коллега три дня", substring = true)
        shot("scenarios")
        rule.onNodeWithText("Коллега три дня", substring = true).performClick()
        awaitText("Что человек может чувствовать?")
        scrollClick("Обида")
        shot("scenario-feelings")
        click("Проверить догадку")
        awaitText("Далее")
        shot("scenario-feelings-checked")
        click("Далее")
        awaitText("Что ему может быть нужно?")
        scrollClick("Чтобы его оставили в покое")
        click("Далее")
        awaitText("Как ответить?")
        scrollClick("Забей, он всегда так")
        awaitText("Это только догадка", substring = true)
        // Последствия показаны у каждого варианта, а не только у выбранного.
        access.empathyContent().scenario("work_01")!!.replies.forEach { rule.onNodeWithText(it.effect, substring = true).assertExists() }
        shot("scenario-replies")
        await { runBlocking { repository.results.first().size == 1 } }
        click("Готово")
        awaitText("Заказчик в третий раз", substring = true)
        rule.onNodeWithText("Коллега три дня", substring = true).assertDoesNotExist()
        val result = runBlocking { repository.results.first() }.single()
        assertEquals("work_01" to listOf("resentment"), result.scenarioId to result.feelings)
    }

    @Test
    fun `практика заменяется один раз, отмечается и хранит заметку`() {
        openEmpathy()
        val today = LocalDate.now()
        val first = runBlocking { repository.practice(today).first() }!!.practiceId
        click("Заменить")
        await { runBlocking { repository.practice(today).first()!!.practiceId != first } }
        await { rule.onAllNodes(hasText("Заменить")).fetchSemanticsNodes().isEmpty() }
        click("Сделал")
        rule.onNode(hasSetTextAction()).performTextInput("Вышло со второго раза")
        await { runBlocking { repository.practice(today).first()!!.let { it.doneAt != null && it.note == "Вышло со второго раза" } } }
        shot("practice-done")
    }

    @Test
    fun `разговор разбирается, правится и удаляется`() {
        openEmpathy()
        click("Разобрать разговор")
        awaitText("Здесь появятся разобранные разговоры.")
        click("Новый разбор")
        awaitText("С кем был разговор?")
        rule.onNode(hasSetTextAction()).performTextInput("М.")
        shot("conversation-1")
        click("Далее")
        awaitText("Что сказал этот человек?")
        rule.onNode(hasSetTextAction()).performTextInput("Делай как знаешь")
        click("Далее")
        repeat(4) { click("Пропустить") }
        awaitText("Проверил ли я догадку?")
        click("Да, проверил")
        click("Готово")
        awaitText("Делай как знаешь")
        val saved = runBlocking { repository.conversations.first() }.single()
        assertTrue(saved.wasChecked)
        click("Делай как знаешь")
        awaitText("Что сказал этот человек?")
        shot("conversation-view")
        rule.onNodeWithContentDescription("Удалить").performClick()
        click("Удалить")
        awaitText("Здесь появятся разобранные разговоры.")
    }
}
