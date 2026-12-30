package ru.emotioncontrol.widget

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.emotions.EmotionGroup
import ru.emotioncontrol.core.time.AppClock
import ru.emotioncontrol.emotions.data.EmotionsDatabase
import ru.emotioncontrol.emotions.data.EntryRepository
import ru.emotioncontrol.emotions.data.EntrySource
import java.time.ZonedDateTime
import ru.emotioncontrol.core.R as CoreR

@RunWith(RobolectricTestRunner::class)
class WidgetControllerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, EmotionsDatabase::class.java).build()
    private val catalog = EmotionCatalog.parse(context.resources.openRawResource(CoreR.raw.emotions).bufferedReader().readText())
    private var now = ZonedDateTime.parse("2026-12-24T15:30:00+03:00")
    private val clock = AppClock { now }
    private val controller = WidgetController(EntryRepository(db.entries(), clock, emptySet()), catalog, clock)

    @After
    fun close() = db.close()

    private suspend fun entries() = db.entries().all()

    private suspend fun run(vararg actions: WidgetAction, from: WidgetState = WidgetState()) = actions.fold(from) { state, action -> controller.handle(state, action) }

    @Test
    fun `два касания сохраняют эмоцию с силой 2`() = runTest {
        val state = run(WidgetAction.OpenGroup(EmotionGroup.JOY), WidgetAction.Pick("joy"))
        val entry = entries().single()
        assertEquals(EntrySource.WIDGET, entry.entry.source)
        assertEquals(listOf("joy" to 2), entry.emotions.map { it.code to it.intensity })
        assertEquals(WidgetScreen.SAVED, state.screen)
        assertEquals(SavedEntry(entry.entry.id, "joy", "15:30", 2), state.saved)
    }

    @Test
    fun `редкая эмоция доступна за четыре касания`() = runTest {
        run(WidgetAction.OpenGroup(EmotionGroup.TENSE), WidgetAction.ShowFamilies, WidgetAction.OpenFamily("shock"), WidgetAction.Pick("stunned"))
        assertEquals("stunned", entries().single().emotions.single().code)
    }

    @Test
    fun `смена силы меняет сохранённую запись`() = runTest {
        val saved = run(WidgetAction.OpenGroup(EmotionGroup.SAD), WidgetAction.Pick("sadness"))
        val state = run(WidgetAction.SetIntensity(saved.saved!!.entryId, 3), from = saved)
        assertEquals(3, entries().single().emotions.single().intensity)
        assertEquals(3, state.saved!!.intensity)
        assertEquals(WidgetScreen.SAVED, state.screen)
    }

    @Test
    fun `отмена удаляет запись и возвращает к группам`() = runTest {
        val saved = run(WidgetAction.OpenGroup(EmotionGroup.SAD), WidgetAction.Pick("sadness"))
        val state = run(WidgetAction.Undo(saved.saved!!.entryId), from = saved)
        assertTrue(entries().isEmpty())
        assertEquals(WidgetScreen.GROUPS, state.screen)
        assertNull(state.saved)
    }

    @Test
    fun `повтор той же эмоции за 2 секунды не создаёт запись`() = runTest {
        val saved = run(WidgetAction.OpenGroup(EmotionGroup.JOY), WidgetAction.Pick("joy"))
        now = now.plusNanos(1_900_000_000)
        assertEquals(saved, run(WidgetAction.Pick("joy"), from = saved))
        assertEquals(1, entries().size)
        // Другая эмоция и та же эмоция позже: это уже новые записи.
        val other = run(WidgetAction.Pick("delight"), from = saved)
        now = now.plusSeconds(3)
        run(WidgetAction.Pick("delight"), from = other)
        assertEquals(3, entries().size)
    }

    @Test
    fun `опоздавший возврат не закрывает новую запись`() = runTest {
        val first = run(WidgetAction.OpenGroup(EmotionGroup.JOY), WidgetAction.Pick("joy"))
        val second = run(WidgetAction.Done, WidgetAction.OpenGroup(EmotionGroup.CALM), WidgetAction.Pick("calm"), from = first)
        assertEquals(second, run(WidgetAction.Timeout(first.saved!!.entryId), from = second))
        assertEquals(WidgetScreen.GROUPS, run(WidgetAction.Timeout(second.saved!!.entryId), from = second).screen)
        assertEquals(2, entries().size)
    }

    @Test
    fun `назад проходит экраны по одному`() = runTest {
        var state = run(WidgetAction.OpenGroup(EmotionGroup.JOY), WidgetAction.ShowFamilies, WidgetAction.OpenFamily("love"))
        val screens = List(3) { state = run(WidgetAction.Back, from = state); state.screen }
        assertEquals(listOf(WidgetScreen.FAMILIES, WidgetScreen.EMOTIONS, WidgetScreen.GROUPS), screens)
    }

    @Test
    fun `низкий виджет листает все эмоции группы по кругу`() = runTest {
        EmotionGroup.entries.forEach { group ->
            var state = run(WidgetAction.OpenGroup(group))
            val seen = mutableListOf<String>()
            do {
                seen += WidgetController.page(catalog, group, mapOf("respect" to 3), state.page).map { it.code }
                state = run(WidgetAction.NextPage, from = state)
            } while (state.page != 0)
            assertEquals(catalog.ofGroup(group).map { it.code }.sorted(), seen.sorted())
        }
    }

    @Test
    fun `состояние переживает сохранение на диск`() = runTest {
        val state = run(WidgetAction.OpenGroup(EmotionGroup.JOY), WidgetAction.Pick("joy"))
        assertEquals(state, WidgetJson.decodeFromString(WidgetState.serializer(), WidgetJson.encodeToString(WidgetState.serializer(), state)))
    }

    @Test
    fun `подписи не теряют букв и помещаются в кнопку`() {
        // Грубая оценка ширины: 0,62 размера шрифта на букву.
        val fitter = LabelFitter({ text, sp -> text.length * sp * 0.62f }, { sp -> sp * 1.18f })
        val titles = catalog.active.map { it.title } + catalog.families.map { it.title }
        val result = fitter.fit(titles, width = 56f, height = 52f)
        assertEquals(LabelFitter.MIN_SIZE, result.size)
        result.labels.zip(titles).forEach { (label, title) ->
            assertEquals(title.replace(" ", ""), label.text.replace("-\n", "").replace("\n", "").replace(" ", ""))
            assertTrue(title, label.text.lines().all { it.length * 11 * 0.62f <= 56f })
            assertTrue(title, label.lines <= 4)
        }
        assertEquals(14, fitter.fit(listOf("Страх"), 56f, 40f).size)
    }

    @Test
    fun `страница сбрасывается при смене экрана`() = runTest {
        var state = run(WidgetAction.OpenGroup(EmotionGroup.TENSE), WidgetAction.ShowFamilies, WidgetAction.OpenPage(1))
        assertEquals(1, state.page)
        state = run(WidgetAction.OpenFamily("custom-TENSE"), from = state)
        assertEquals(0, state.page)
        state = run(WidgetAction.OpenPage(2), WidgetAction.Back, from = state)
        assertEquals(WidgetScreen.FAMILIES to 0, state.screen to state.page)
    }

    @Test
    fun `любое своё название помещается в кнопку`() {
        val fitter = LabelFitter({ text, sp -> text.length * sp * 0.62f }, { sp -> sp * 1.18f })
        listOf("Ы".repeat(30), "Щ".repeat(12) + " " + "а".repeat(17), "Очень длинное название эмоции!").forEach { title ->
            val label = fitter.fit(listOf(title), width = 56f, height = 40f).labels.single()
            assertTrue(label.text, label.lines <= 3 && label.text.lines().size == label.lines)
            assertTrue(label.text, label.text.lines().all { it.length * 11 * 0.62f <= 56f })
        }
    }
}
