package ru.emotioncontrol

import ru.emotioncontrol.core.emotions.EmotionGroup
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.emotioncontrol.core.backup.BackupException
import ru.emotioncontrol.core.backup.ImportMode
import ru.emotioncontrol.emotions.data.Entry
import ru.emotioncontrol.emotions.data.EntrySource
import java.time.LocalDate

/** Экспорт и импорт на настоящих базах всех разделов. */
@RunWith(RobolectricTestRunner::class)
class BackupTest {
    private val deps = AppEntryPoint.get(ApplicationProvider.getApplicationContext<Context>())
    private val backup = deps.backup()

    private fun sections(text: String): JsonElement = Json.parseToJsonElement(text).jsonObject.getValue("sections")

    private suspend fun entries(): List<Entry> = deps.entries().observe(LocalDate.MIN.withYear(2000), LocalDate.of(2100, 1, 1)).first()

    private suspend fun fill() {
        deps.entries().add(mapOf("joy" to 3, "fear" to 1), EntrySource.APP, "Заметка с «кавычками» и \n переносом")
        deps.entries().add(mapOf("calm" to 2), EntrySource.WIDGET)
        deps.regulation().activateValue("family", "Семья")
        deps.regulation().saveSituation(deps.regulation().newSituation("s").copy(facts = "Факт", valueId = "family"), listOf("fear"))
        deps.empathy().ensurePractice(LocalDate.now())
        deps.empathy().saveResult(deps.empathyContent().scenarios.first(), listOf("resentment"), 0, 0)
    }

    @Test
    fun `заменить всё возвращает те же данные`() = runBlocking {
        fill()
        val before = backup.export()
        entries().forEach { deps.entries().delete(it.entry.id) }
        deps.entries().add(mapOf("shame" to 1), EntrySource.APP)
        deps.regulation().deleteSituation("s")
        deps.empathy().setPracticeDone(LocalDate.now(), true)
        backup.import(backup.parse(before), ImportMode.REPLACE)
        assertEquals(sections(before), sections(backup.export()))
    }

    @Test
    fun `повторное добавление не создаёт дублей`() = runBlocking {
        fill()
        val before = backup.export()
        repeat(2) { backup.import(backup.parse(before), ImportMode.MERGE) }
        assertEquals(sections(before), sections(backup.export()))
    }

    @Test
    fun `при совпадении остаётся более новая запись`() = runBlocking {
        val id = deps.entries().add(mapOf("joy" to 1), EntrySource.APP, "старая").entry.id
        val old = backup.export()
        Thread.sleep(5)
        deps.entries().update(id, mapOf("calm" to 3), "новая")
        val new = backup.export()
        backup.import(backup.parse(old), ImportMode.MERGE)
        assertEquals("новая", deps.entries().get(id)!!.entry.note)
        backup.import(backup.parse(old), ImportMode.REPLACE)
        assertEquals("старая", deps.entries().get(id)!!.entry.note)
        backup.import(backup.parse(new), ImportMode.MERGE)
        assertEquals(listOf("calm"), deps.entries().get(id)!!.emotions.map { it.code })
    }

    @Test
    fun `повреждённый файл не меняет данные`() = runBlocking {
        fill()
        val good = backup.export()
        val broken = listOf(
            good.replace("\"intensity\":3", "\"intensity\":7"),
            good.replace("\"code\":\"calm\"", "\"code\":\"нет такой\""),
            good.replace(Regex("\"local_date\":\"\\d+"), "\"local_date\":\"1999"),
            good.replace("\"source\":\"WIDGET\"", "\"source\":\"OTHER\""),
            good.replaceFirst("\"occurred_at\":", "\"occurred\":"),
        )
        broken.forEach { text ->
            val error = runCatching { backup.parse(text) }.exceptionOrNull()
            assertTrue("$error", error is BackupException && error.reason == BackupException.Reason.DAMAGED)
        }
        assertEquals(sections(good), sections(backup.export()))
    }

    @Test
    fun `своя эмоция переезжает вместе с записями всех разделов`() = runBlocking {
        val code = deps.catalog().add("Лёгкий азарт", EmotionGroup.JOY).code
        deps.entries().add(mapOf(code to 3), EntrySource.APP)
        deps.regulation().saveSituation(deps.regulation().newSituation("s").copy(facts = "Факт"), listOf(code))
        val before = backup.export()
        // Новый телефон: эмоции ещё нет.
        entries().forEach { deps.entries().delete(it.entry.id) }
        deps.regulation().deleteSituation("s")
        deps.catalog().updateCustom { emptyList() }
        backup.import(backup.parse(before), ImportMode.MERGE)
        assertEquals("Лёгкий азарт", deps.catalog().find(code)?.title)
        assertEquals(sections(before), sections(backup.export()))
        // Без описания эмоции файл неполный.
        val broken = before.replace(Regex("\"custom_emotions\":\\[.*?]"), "\"custom_emotions\":[]")
        assertTrue(runCatching { backup.parse(broken) }.exceptionOrNull() is BackupException)
    }
}
