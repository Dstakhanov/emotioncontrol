package ru.emotioncontrol.empathy

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.emotioncontrol.core.backup.BackupException
import ru.emotioncontrol.core.backup.ImportMode
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.time.AppClock
import ru.emotioncontrol.empathy.data.EmpathyBackup
import ru.emotioncontrol.empathy.data.EmpathyDatabase
import ru.emotioncontrol.empathy.data.EmpathyRepository
import ru.emotioncontrol.empathy.data.Topic
import ru.emotioncontrol.empathy.data.loadContent
import ru.emotioncontrol.empathy.data.orderScenarios
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
class EmpathyTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val now = ZonedDateTime.parse("2026-12-24T10:00:00+03:00")
    private val today = now.toLocalDate()
    private val catalog = context.resources.openRawResource(ru.emotioncontrol.core.R.raw.emotions).use { EmotionCatalog.parse(it.readBytes().decodeToString()) }
    private val codes = catalog.all.map { it.code }.toSet()
    private val content = loadContent(context)
    private val db = Room.inMemoryDatabaseBuilder(context, EmpathyDatabase::class.java).build()
    private val repository = EmpathyRepository(db, content, AppClock { now })
    private val backup = EmpathyBackup(db, content)

    @After
    fun close() = db.close()

    @Test
    fun `ситуаций и заданий столько, сколько в ТЗ`() {
        assertEquals(mapOf(Topic.WORK to 10, Topic.FAMILY to 10, Topic.FRIENDS to 5, Topic.STRANGERS to 5), content.scenarios.groupingBy { it.topic }.eachCount())
        assertEquals(30, content.scenarios.map { it.id }.toSet().size)
        assertEquals(30, content.scenarios.map { it.scene }.toSet().size)
        assertEquals(30, content.practices.map { it.id }.toSet().size)
        assertEquals(30, content.practices.map { it.text }.toSet().size)
    }

    @Test
    fun `каждая ситуация заполнена полностью`() {
        val active = catalog.active.map { it.code }.toSet()
        content.scenarios.forEach { scenario ->
            val feelings = scenario.feelings.likely + scenario.feelings.other
            assertTrue(scenario.id, scenario.feelings.likely.size >= 2 && scenario.feelings.other.isNotEmpty())
            assertEquals(scenario.id, feelings.size, feelings.toSet().size)
            assertTrue(scenario.id, active.containsAll(feelings))
            assertTrue(scenario.id, scenario.needs.size in 3..4 && scenario.replies.size in 3..4)
            assertTrue(scenario.id, scenario.needs.any { it.likely } && scenario.needs.any { !it.likely })
            assertTrue(scenario.id, scenario.replies.any { it.fits } && scenario.replies.any { !it.fits })
            assertTrue(scenario.id, scenario.replies.all { it.text.isNotBlank() && it.effect.isNotBlank() })
        }
    }

    @Test
    fun `сначала непройденные, затем самые давние`() {
        val items = content.scenarios.take(4)
        val order = orderScenarios(items, mapOf(items[0].id to 200L, items[2].id to 100L))
        assertEquals(listOf(items[1], items[3], items[2], items[0]), order)
    }

    @Test
    fun `задание не меняется весь день и заменяется один раз`() = runBlocking {
        repository.ensurePractice(today)
        val first = repository.practice(today).first()!!
        repository.ensurePractice(today)
        assertEquals(first, repository.practice(today).first())
        repository.replacePractice(today)
        val second = repository.practice(today).first()!!
        assertNotEquals(first.practiceId, second.practiceId)
        repository.replacePractice(today)
        assertEquals(second, repository.practice(today).first())
    }

    @Test
    fun `за тридцать дней задания не повторяются`() = runBlocking {
        val ids = (0L until 30).map {
            repository.ensurePractice(today.plusDays(it))
            repository.practice(today.plusDays(it)).first()!!.practiceId
        }
        assertEquals(30, ids.toSet().size)
        repository.ensurePractice(today.plusDays(30))
        assertEquals(ids.first(), repository.practice(today.plusDays(30)).first()!!.practiceId)
    }

    @Test
    fun `экспорт и импорт возвращают те же данные`() = runBlocking {
        repository.saveResult(content.scenarios[0], listOf("resentment", "calm"), 0, 1)
        repository.saveResult(content.scenarios[1], emptyList(), 1, 0)
        repository.ensurePractice(today)
        repository.setPracticeDone(today, true)
        repository.setPracticeNote(today, "Получилось")
        repository.saveConversation(repository.newConversation("c1").copy(person = "А.", said = "«Ладно»", wasChecked = true))
        val data = backup.export()
        repeat(2) { backup.parse(data, codes).apply(ImportMode.MERGE) }
        assertEquals(data, backup.export())
        repository.deleteConversation("c1")
        repository.setPracticeNote(today, "другое")
        backup.parse(data, codes).apply(ImportMode.REPLACE)
        assertEquals(data, backup.export())

        val text = data.toString()
        listOf(
            text.replace("\"reply_index\":1", "\"reply_index\":9"),
            text.replace("\"scenario_id\":\"work_01\"", "\"scenario_id\":\"work_99\""),
            text.replace("\"calm\"", "\"нет\""),
            text.replace("\"practice_id\":\"practice_", "\"practice_id\":\"x"),
        ).forEach {
            assertFalse(it == text)
            assertTrue(runCatching { backup.parse(Json.parseToJsonElement(it), codes) }.exceptionOrNull() is BackupException)
        }
    }
}
