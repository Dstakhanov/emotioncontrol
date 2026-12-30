package ru.emotioncontrol.regulation

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.emotioncontrol.core.backup.BackupException
import ru.emotioncontrol.core.backup.ImportMode
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.time.AppClock
import ru.emotioncontrol.regulation.data.RegulationBackup
import ru.emotioncontrol.regulation.data.RegulationDatabase
import ru.emotioncontrol.regulation.data.RegulationRepository
import ru.emotioncontrol.regulation.data.Technique
import ru.emotioncontrol.regulation.ui.breathSize
import ru.emotioncontrol.regulation.ui.isInhale
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
class RegulationRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var now = ZonedDateTime.parse("2026-12-21T10:00:00+03:00") // понедельник
    private val catalog = context.resources.openRawResource(ru.emotioncontrol.core.R.raw.emotions).use { EmotionCatalog.parse(it.readBytes().decodeToString()) }
    private val codes = catalog.all.map { it.code }.toSet()
    private val databases = mutableListOf<RegulationDatabase>()
    private val db = newDb()
    private val repository = RegulationRepository(db, AppClock { now })
    private val backup = RegulationBackup(db)

    private fun newDb() = Room.inMemoryDatabaseBuilder(context, RegulationDatabase::class.java).build().also { databases += it }

    @After
    fun close() = databases.forEach { it.close() }

    private suspend fun fill() {
        repository.activateValue("family", "Семья")
        repository.activateValue(null, "Своя")
        repository.saveReview("family", 9, 4)
        repository.addStep("family", "Позвонить маме", now.toLocalDate())
        repository.saveSession(Technique.BREATHING, "anxiety", 7, 4, 1, 60)
        repository.saveSituation(repository.newSituation("s1").copy(facts = "Факт", valueId = "family", isDraft = false), listOf("anger", "fear"))
    }

    @Test
    fun `среднее изменение считается только по полным парам`() = runBlocking {
        repository.saveSession(Technique.PAUSE, null, 8, 4, 1, 10)
        repository.saveSession(Technique.PAUSE, null, 6, 5, 2, 10)
        repository.saveSession(Technique.PAUSE, null, 9, null, 3, 10)
        val stats = repository.stats.first().single()
        assertEquals(3, stats.total)
        assertEquals(2, stats.rated)
        assertEquals(-2.5, stats.averageChange!!, 0.001)
    }

    @Test
    fun `активных ценностей не больше пяти`() = runBlocking {
        repeat(5) { assertTrue(repository.activateValue("v$it", "$it")) }
        assertFalse(repository.activateValue("v5", "лишняя"))
        repository.removeValue("v0")
        assertTrue(repository.activateValue("v5", "теперь можно"))
        assertEquals(5, repository.values.first().size)
    }

    @Test
    fun `удаление ценности с историей делает её неактивной`() = runBlocking {
        fill()
        repository.removeValue("family")
        val family = repository.values.first().single { it.id == "family" }
        assertFalse(family.isActive)
        assertEquals(1, repository.reviews("family").first().size)
        repository.activateValue("family", "Семья")
        assertTrue(repository.values.first().single { it.id == "family" }.isActive)
        assertEquals(2, repository.values.first().size)
    }

    @Test
    fun `повторная оценка на той же неделе заменяет прежнюю`() = runBlocking {
        fill()
        now = now.plusDays(6) // воскресенье
        repository.saveReview("family", 8, 6)
        assertEquals(listOf(6), repository.reviews("family").first().map { it.lived })
        now = now.plusDays(1)
        repository.saveReview("family", 8, 7)
        assertEquals(listOf(6, 7), repository.reviews("family").first().map { it.lived })
    }

    @Test
    fun `удаление ситуации убирает её эмоции`() = runBlocking {
        fill()
        assertEquals(setOf("anger", "fear"), repository.situation("s1")!!.emotions.map { it.code }.toSet())
        repository.deleteSituation("s1")
        assertNull(repository.situation("s1"))
        assertTrue(db.dao().allSituationEmotions().isEmpty())
    }

    @Test
    fun `экспорт и импорт возвращают те же данные, объединение не создаёт дублей`() = runBlocking {
        fill()
        val data = backup.export()
        backup.parse(data, codes).apply(ImportMode.MERGE)
        assertEquals(data, backup.export())
        val other = RegulationBackup(newDb())
        other.parse(data, codes).apply(ImportMode.MERGE)
        assertEquals(data, other.export())
        repository.deleteSituation("s1")
        repository.activateValue("love", "Любовь")
        backup.parse(data, codes).apply(ImportMode.REPLACE)
        assertEquals(data, backup.export())
    }

    @Test
    fun `объединение сохраняет предел в пять активных ценностей`() = runBlocking {
        fill()
        val data = backup.export()
        val otherDb = newDb()
        val other = RegulationRepository(otherDb, AppClock { now })
        repeat(4) { other.activateValue("v$it", "$it") }
        RegulationBackup(otherDb).parse(data, codes).apply(ImportMode.MERGE)
        val values = other.values.first()
        assertEquals(6, values.size)
        assertEquals(5, values.count { it.isActive })
    }

    @Test
    fun `неверные данные отклоняются`() = runBlocking {
        fill()
        val good = backup.export().toString()
        val broken = listOf(
            good.replace("\"emotion_code\":\"fear\"", "\"emotion_code\":\"нет\""),
            good.replace("\"before\":7", "\"before\":70"),
            good.replace("\"lived\":4", "\"lived\":0"),
            good.replace("\"technique_code\":\"breathing\"", "\"technique_code\":\"dance\""),
            good.replace("\"value_id\":\"family\"", "\"value_id\":\"чужая\""),
            good.replace("\"local_date\":\"2026-12-21\"", "\"local_date\":\"2026-13-41\""),
        )
        broken.forEach {
            assertFalse(it == good)
            val error = runCatching { backup.parse(Json.parseToJsonElement(it), codes) }.exceptionOrNull()
            assertTrue("$error", error is BackupException || error is IllegalArgumentException)
        }
    }

    @Test
    fun `круг растёт 4 секунды и сжимается 6`() {
        assertEquals(0f, breathSize(0), 0.001f)
        assertEquals(1f, breathSize(4_000), 0.001f)
        assertEquals(0.5f, breathSize(7_000), 0.001f)
        assertEquals(0f, breathSize(10_000), 0.001f)
        assertTrue(isInhale(3_999))
        assertFalse(isInhale(4_000))
        assertTrue(isInhale(10_000))
    }
}
