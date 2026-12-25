package ru.emotioncontrol.emotions.data

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.emotioncontrol.core.time.AppClock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Узнаёт о любом изменении записей. Виджет подписывается так, чтобы раздел о нём не знал. */
fun interface EntriesChangedListener {
    suspend fun onEntriesChanged()
}

/** Единственный путь записи эмоций: им пользуются и приложение, и виджет. */
@Singleton
class EntryRepository @Inject constructor(
    private val dao: EntryDao,
    private val clock: AppClock,
    private val listeners: Set<@JvmSuppressWildcards EntriesChangedListener>,
) {
    fun observe(from: LocalDate, to: LocalDate): Flow<List<Entry>> = dao.observe(from, to)

    /** Сколько раз отмечалась каждая эмоция за последние 60 дней. */
    fun observeRecentCounts(): Flow<Map<String, Int>> =
        dao.observeCounts(clock.now().toLocalDate().minusDays(FREQUENT_DAYS)).map { list -> list.associate { it.code to it.count } }

    suspend fun get(id: String): Entry? = dao.get(id)

    /** [at]: местное время события; если не задано, берётся текущее. */
    suspend fun add(emotions: Map<String, Int>, source: EntrySource, note: String? = null, at: LocalDateTime? = null): Entry {
        checkEmotions(emotions)
        val now = clock.now()
        val moment = resolve(at, now)
        val id = UUID.randomUUID().toString()
        val millis = now.toInstant().toEpochMilli()
        val entry = Entry(
            EntryEntity(
                id = id,
                localDate = moment.toLocalDate(),
                occurredAt = moment.toInstant().toEpochMilli(),
                zoneOffsetMin = moment.offset.totalSeconds / 60,
                note = note.clean(),
                source = source,
                createdAt = millis,
                updatedAt = millis,
            ),
            emotions.toRows(id),
        )
        dao.insert(entry)
        notifyChanged()
        return entry
    }

    /** [at] = null оставляет день, время и часовой пояс записи без изменений. */
    suspend fun update(id: String, emotions: Map<String, Int>, note: String?, at: LocalDateTime? = null) {
        checkEmotions(emotions)
        val old = dao.get(id)?.entry ?: return
        val now = clock.now()
        var changed = old.copy(note = note.clean(), updatedAt = now.toInstant().toEpochMilli())
        if (at != null) {
            val moment = resolve(at, now)
            changed = changed.copy(
                localDate = moment.toLocalDate(),
                occurredAt = moment.toInstant().toEpochMilli(),
                zoneOffsetMin = moment.offset.totalSeconds / 60,
            )
        }
        dao.update(Entry(changed, emotions.toRows(id)))
        notifyChanged()
    }

    suspend fun setIntensity(id: String, code: String, intensity: Int) {
        require(intensity in 1..3)
        if (dao.setIntensity(id, code, intensity) > 0) {
            dao.touch(id, clock.now().toInstant().toEpochMilli())
            notifyChanged()
        }
    }

    suspend fun delete(id: String): Entry? {
        val entry = dao.get(id) ?: return null
        dao.delete(id)
        notifyChanged()
        return entry
    }

    /** Возвращает удалённую запись на место без изменений. */
    suspend fun restore(entry: Entry) {
        if (dao.get(entry.entry.id) == null) dao.insert(entry)
        notifyChanged()
    }

    suspend fun notifyChanged() {
        listeners.forEach {
            try {
                it.onEntriesChanged()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Запись уже сохранена: сбой обновления виджета не должен выглядеть как ошибка сохранения.
                Log.w("EntryRepository", "Не удалось сообщить об изменении записей", e)
            }
        }
    }

    private fun resolve(at: LocalDateTime?, now: ZonedDateTime): ZonedDateTime {
        val moment = at?.atZone(now.zone) ?: now
        return if (moment.isAfter(now)) now else moment
    }

    private fun checkEmotions(emotions: Map<String, Int>) =
        require(emotions.isNotEmpty() && emotions.values.all { it in 1..3 }) { "Нужна хотя бы одна эмоция с силой 1..3" }

    private fun String?.clean() = this?.trim()?.ifEmpty { null }

    private fun Map<String, Int>.toRows(id: String) = map { (code, intensity) -> EntryEmotion(id, code, intensity) }

    private companion object {
        const val FREQUENT_DAYS = 60L
    }
}
