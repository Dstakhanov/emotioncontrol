package ru.emotioncontrol.regulation.data

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonElement
import ru.emotioncontrol.core.backup.BackupJson
import ru.emotioncontrol.core.backup.ImportMode
import ru.emotioncontrol.core.backup.ParsedSection
import ru.emotioncontrol.core.backup.SectionBackup
import ru.emotioncontrol.core.backup.checkBackup
import ru.emotioncontrol.core.backup.checkUnique
import ru.emotioncontrol.core.backup.parseBackupDate
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.time.AppClock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RegulationRepository @Inject constructor(private val db: RegulationDatabase, private val clock: AppClock) {
    private val dao = db.dao()

    val stats: Flow<List<TechniqueStats>> = dao.observeStats()
    val situations: Flow<List<SituationWithEmotions>> = dao.observeSituations()
    val values: Flow<List<PersonalValue>> = dao.observeValues()

    fun reviews(valueId: String) = dao.observeReviews(valueId)
    fun steps(valueId: String) = dao.observeSteps(valueId)

    suspend fun saveSession(technique: Technique, emotionCode: String?, before: Int?, after: Int?, startedAt: Long, durationSec: Int) =
        dao.insertSession(TechniqueSession(newId(), technique, emotionCode, before, after, startedAt, durationSec))

    suspend fun situation(id: String) = dao.situation(id)

    fun newSituation(id: String): Situation {
        val now = clock.now()
        val millis = now.toInstant().toEpochMilli()
        return Situation(id, now.toLocalDate().toString(), createdAt = millis, updatedAt = millis)
    }

    suspend fun saveSituation(situation: Situation, emotions: Collection<String>) =
        dao.saveSituation(situation.copy(updatedAt = clock.now().toInstant().toEpochMilli()), emotions)

    suspend fun deleteSituation(id: String) = dao.deleteSituation(id)

    /** Делает ценность активной. [id] есть у готовых и у прежних ценностей. Вернёт false, если активных уже пять. */
    suspend fun activateValue(id: String?, title: String): Boolean = db.withTransaction {
        val existing = id?.let { dao.value(it) }
        when {
            existing?.isActive == true -> true
            dao.activeCount() >= RegulationDao.MAX_ACTIVE_VALUES -> false
            else -> {
                dao.upsertValue(existing?.copy(isActive = true) ?: PersonalValue(id ?: newId(), title, isActive = true, sortOrder = dao.nextOrder()))
                true
            }
        }
    }

    /** Ценность с историей или описанием становится неактивной, остальные удаляются совсем. */
    suspend fun removeValue(id: String) = db.withTransaction {
        val value = dao.value(id) ?: return@withTransaction
        if (value.meaning.isNotBlank() || dao.hasHistory(id)) dao.upsertValue(value.copy(isActive = false)) else dao.deleteValue(id)
    }

    suspend fun setMeaning(id: String, meaning: String) = dao.setMeaning(id, meaning)

    /** Одна оценка на неделю: повторная в ту же неделю заменяет прежнюю. */
    suspend fun saveReview(valueId: String, importance: Int, lived: Int) = db.withTransaction {
        val today = clock.now().toLocalDate()
        val id = dao.reviewSince(valueId, weekStart(today).toString())?.id ?: newId()
        dao.upsertReview(ValueReview(id, valueId, today.toString(), importance, lived))
    }

    suspend fun addStep(valueId: String, title: String, dueDate: LocalDate?) =
        dao.upsertStep(ValueStep(newId(), valueId, title.trim(), dueDate?.toString(), null))

    suspend fun setStepDone(step: ValueStep, done: Boolean) =
        dao.upsertStep(step.copy(doneAt = if (done) clock.now().toInstant().toEpochMilli() else null))

    suspend fun deleteStep(id: String) = dao.deleteStep(id)

    private fun newId() = UUID.randomUUID().toString()

    companion object {
        fun weekStart(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
}

class RegulationBackup @Inject constructor(private val db: RegulationDatabase, private val catalog: EmotionCatalog) : SectionBackup {
    override val key = "regulation"

    override suspend fun export(): JsonElement = BackupJson.encodeToJsonElement(RegulationData.serializer(), db.dao().exportAll())

    override fun parse(data: JsonElement): ParsedSection {
        val parsed = BackupJson.decodeFromJsonElement(RegulationData.serializer(), data)
        validate(parsed)
        return ParsedSection { mode ->
            when (mode) {
                ImportMode.REPLACE -> db.dao().replaceAll(parsed)
                ImportMode.MERGE -> db.dao().mergeAll(parsed)
            }
        }
    }

    private fun validate(data: RegulationData) {
        checkUnique(data.sessions.map { it.id }, "техники")
        checkUnique(data.situation.map { it.id }, "ситуации")
        checkUnique(data.situationEmotions, "эмоции ситуаций")
        checkUnique(data.value.map { it.id }, "ценности")
        checkUnique(data.reviews.map { it.id }, "оценки")
        checkUnique(data.steps.map { it.id }, "шаги")

        val situations = data.situation.map { it.id }.toSet()
        val values = data.value.map { it.id }.toSet()
        checkBackup(data.value.count { it.isActive } <= RegulationDao.MAX_ACTIVE_VALUES) { "Больше пяти активных ценностей" }
        checkBackup(data.situationEmotions.all { it.situationId in situations }) { "Эмоция без ситуации" }
        checkBackup(data.situation.all { it.valueId == null || it.valueId in values }) { "Ситуация с неизвестной ценностью" }
        checkBackup(data.reviews.all { it.valueId in values } && data.steps.all { it.valueId in values }) { "Оценка или шаг без ценности" }

        val codes = data.situationEmotions.map { it.code } + data.sessions.mapNotNull { it.emotionCode }
        codes.forEach { checkBackup(catalog.find(it) != null) { "Неизвестная эмоция $it" } }
        data.sessions.forEach { checkBackup((it.before ?: 0) in 0..10 && (it.after ?: 0) in 0..10 && it.durationSec >= 0) { "Неверная оценка техники" } }
        data.reviews.forEach { checkBackup(it.importance in 1..10 && it.lived in 1..10) { "Неверная оценка ценности" } }
        (data.situation.map { it.localDate } + data.reviews.map { it.localDate } + data.steps.mapNotNull { it.dueDate }).forEach(::parseBackupDate)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RegulationModule {
    @Binds
    @IntoSet
    abstract fun backup(impl: RegulationBackup): SectionBackup

    companion object {
        @Provides
        @Singleton
        fun database(@ApplicationContext context: Context): RegulationDatabase =
            Room.databaseBuilder(context, RegulationDatabase::class.java, "regulation.db").build()
    }
}
