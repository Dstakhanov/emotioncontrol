package ru.emotioncontrol.emotions

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import ru.emotioncontrol.core.time.AppClock
import ru.emotioncontrol.emotions.data.EmotionsDatabase
import ru.emotioncontrol.emotions.data.EntriesChangedListener
import ru.emotioncontrol.emotions.data.EntryRepository
import ru.emotioncontrol.emotions.data.EntrySource
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
class EntryRepositoryTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), EmotionsDatabase::class.java).build()
    private var now = ZonedDateTime.of(2026, 12, 24, 23, 59, 30, 0, ZoneId.of("Europe/Moscow"))
    private var changes = 0
    private val repository = EntryRepository(db.entries(), AppClock { now }, setOf(EntriesChangedListener { changes++ }))

    @After
    fun close() = db.close()

    @Test
    fun `запись около полуночи остаётся в своём дне после смены пояса`() = runTest {
        val before = repository.add(mapOf("joy" to 2), EntrySource.APP).entry
        now = now.plusMinutes(1)
        val after = repository.add(mapOf("joy" to 2), EntrySource.APP).entry
        assertEquals(LocalDate.of(2026, 12, 24), before.localDate)
        assertEquals(LocalDate.of(2026, 12, 25), after.localDate)

        now = now.withZoneSameInstant(ZoneId.of("America/New_York"))
        val saved = repository.get(before.id)!!.entry
        assertEquals(LocalDate.of(2026, 12, 24), saved.localDate)
        assertEquals(LocalDateTime.of(2026, 12, 24, 23, 59, 30), saved.localDateTime)
        assertEquals(1, repository.observe(LocalDate.of(2026, 12, 25), LocalDate.of(2026, 12, 25)).first().size)
    }

    @Test
    fun `правка заметки в другом поясе не меняет день и время`() = runTest {
        val old = repository.add(mapOf("joy" to 2), EntrySource.APP).entry
        now = now.plusDays(1).withZoneSameInstant(ZoneId.of("Asia/Tokyo"))
        repository.update(old.id, mapOf("calm" to 1), " текст ")
        val changed = repository.get(old.id)!!
        assertEquals(old.copy(note = "текст", updatedAt = changed.entry.updatedAt), changed.entry)
        assertEquals(listOf("calm"), changed.emotions.map { it.code })
    }

    @Test
    fun `прошедшее время сохраняется, будущее заменяется текущим`() = runTest {
        val past = LocalDateTime.of(2026, 12, 20, 8, 15)
        assertEquals(past, repository.add(mapOf("joy" to 2), EntrySource.APP, at = past).entry.localDateTime)
        val future = repository.add(mapOf("joy" to 2), EntrySource.APP, at = LocalDateTime.of(2027, 1, 1, 0, 0))
        assertEquals(now.toLocalDateTime(), future.entry.localDateTime)
    }

    @Test
    fun `удаление и отмена возвращают ту же запись`() = runTest {
        val entry = repository.add(mapOf("joy" to 3, "fear" to 1), EntrySource.WIDGET, "заметка")
        val deleted = repository.delete(entry.entry.id)!!
        assertNull(repository.get(entry.entry.id))
        assertTrue(db.entries().all().isEmpty())
        repository.restore(deleted)
        val restored = repository.get(entry.entry.id)!!
        assertEquals(entry.entry, restored.entry)
        assertEquals(entry.emotions.toSet(), restored.emotions.toSet())
        assertEquals(3, changes)
    }

    @Test
    fun `частота считается за 60 дней`() = runTest {
        repository.add(mapOf("joy" to 2), EntrySource.APP, at = now.minusDays(61).toLocalDateTime())
        repository.add(mapOf("joy" to 2, "calm" to 1), EntrySource.APP, at = now.minusDays(59).toLocalDateTime())
        assertEquals(mapOf("joy" to 1, "calm" to 1), repository.observeRecentCounts().first())
    }

    @Test
    fun `месяц при 5000 записей читается быстро`() = runTest {
        db.withTransaction {
            repeat(5000) { repository.add(mapOf("joy" to 2, "calm" to 1), EntrySource.APP, at = now.minusHours(it * 3L).toLocalDateTime()) }
        }
        val start = System.nanoTime()
        val month = repository.observe(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)).first()
        val millis = (System.nanoTime() - start) / 1_000_000
        assertEquals(24 * 8, month.size)
        assertTrue("Чтение месяца заняло $millis мс", millis < 500)
    }
}
