package ru.emotioncontrol.regulation.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.LocalDate

// Сущности заодно служат форматом экспорта, поэтому имена в JSON совпадают с именами колонок.

@Serializable
@Entity(tableName = "technique_session")
data class TechniqueSession(
    @PrimaryKey val id: String,
    @SerialName("technique_code") @ColumnInfo(name = "technique_code", index = true) val technique: Technique,
    @SerialName("emotion_code") @ColumnInfo(name = "emotion_code") val emotionCode: String?,
    val before: Int?,
    val after: Int?,
    @SerialName("started_at") @ColumnInfo(name = "started_at") val startedAt: Long,
    @SerialName("duration_sec") @ColumnInfo(name = "duration_sec") val durationSec: Int,
)

@Serializable
@Entity(tableName = "situation")
data class Situation(
    @PrimaryKey val id: String,
    @SerialName("local_date") @ColumnInfo(name = "local_date") val localDate: String,
    val facts: String = "",
    val thoughts: String = "",
    val body: String = "",
    val action: String = "",
    @SerialName("next_time") @ColumnInfo(name = "next_time") val nextTime: String = "",
    @SerialName("value_id") @ColumnInfo(name = "value_id") val valueId: String? = null,
    @SerialName("is_draft") @ColumnInfo(name = "is_draft") val isDraft: Boolean = true,
    @SerialName("created_at") @ColumnInfo(name = "created_at") val createdAt: Long,
    @SerialName("updated_at") @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Serializable
@Entity(
    tableName = "situation_emotion",
    primaryKeys = ["situation_id", "emotion_code"],
    foreignKeys = [ForeignKey(Situation::class, ["id"], ["situation_id"], onDelete = ForeignKey.CASCADE)],
)
data class SituationEmotion(
    @SerialName("situation_id") @ColumnInfo(name = "situation_id") val situationId: String,
    @SerialName("emotion_code") @ColumnInfo(name = "emotion_code") val code: String,
)

data class SituationWithEmotions(
    @Embedded val situation: Situation,
    @Relation(parentColumn = "id", entityColumn = "situation_id") val emotions: List<SituationEmotion>,
)

@Serializable
@Entity(tableName = "value")
data class PersonalValue(
    /** У готовых ценностей постоянный код, у своих UUID. */
    @PrimaryKey val id: String,
    val title: String,
    val meaning: String = "",
    @SerialName("is_active") @ColumnInfo(name = "is_active") val isActive: Boolean,
    @SerialName("sort_order") @ColumnInfo(name = "sort_order") val sortOrder: Int,
)

@Serializable
@Entity(
    tableName = "value_review",
    foreignKeys = [ForeignKey(PersonalValue::class, ["id"], ["value_id"], onDelete = ForeignKey.CASCADE)],
)
data class ValueReview(
    @PrimaryKey val id: String,
    @SerialName("value_id") @ColumnInfo(name = "value_id", index = true) val valueId: String,
    @SerialName("local_date") @ColumnInfo(name = "local_date") val localDate: String,
    val importance: Int,
    val lived: Int,
)

@Serializable
@Entity(
    tableName = "value_step",
    foreignKeys = [ForeignKey(PersonalValue::class, ["id"], ["value_id"], onDelete = ForeignKey.CASCADE)],
)
data class ValueStep(
    @PrimaryKey val id: String,
    @SerialName("value_id") @ColumnInfo(name = "value_id", index = true) val valueId: String,
    val title: String,
    @SerialName("due_date") @ColumnInfo(name = "due_date") val dueDate: String?,
    @SerialName("done_at") @ColumnInfo(name = "done_at") val doneAt: Long?,
)

/** Все данные раздела: одновременно содержимое экспорта. */
@Serializable
data class RegulationData(
    @SerialName("technique_session") val sessions: List<TechniqueSession>,
    val situation: List<Situation>,
    @SerialName("situation_emotion") val situationEmotions: List<SituationEmotion>,
    val value: List<PersonalValue>,
    @SerialName("value_review") val reviews: List<ValueReview>,
    @SerialName("value_step") val steps: List<ValueStep>,
)

data class TechniqueStats(
    @ColumnInfo(name = "technique_code") val technique: Technique,
    val total: Int,
    /** Сколько применений с обеими оценками. */
    val rated: Int,
    @ColumnInfo(name = "avg_change") val averageChange: Double?,
)

class Converters {
    @TypeConverter
    fun technique(value: String): Technique = Technique.entries.first { it.code == value }

    @TypeConverter
    fun code(value: Technique): String = value.code
}

fun String.toDate(): LocalDate = LocalDate.parse(this)

@Dao
interface RegulationDao {
    @Insert
    suspend fun insertSession(session: TechniqueSession)

    @Query(
        "SELECT technique_code, COUNT(*) AS total, SUM(`before` IS NOT NULL AND `after` IS NOT NULL) AS rated, " +
            "AVG(`after` - `before`) AS avg_change FROM technique_session GROUP BY technique_code",
    )
    fun observeStats(): Flow<List<TechniqueStats>>

    @Transaction
    @Query("SELECT * FROM situation ORDER BY local_date DESC, created_at DESC")
    fun observeSituations(): Flow<List<SituationWithEmotions>>

    @Transaction
    @Query("SELECT * FROM situation WHERE id = :id")
    suspend fun situation(id: String): SituationWithEmotions?

    @Upsert
    suspend fun upsertSituation(situation: Situation)

    @Query("DELETE FROM situation_emotion WHERE situation_id = :id")
    suspend fun clearSituationEmotions(id: String)

    @Insert
    suspend fun insertSituationEmotions(items: List<SituationEmotion>)

    @Transaction
    suspend fun saveSituation(situation: Situation, emotions: Collection<String>) {
        upsertSituation(situation)
        clearSituationEmotions(situation.id)
        insertSituationEmotions(emotions.map { SituationEmotion(situation.id, it) })
    }

    @Query("DELETE FROM situation WHERE id = :id")
    suspend fun deleteSituation(id: String)

    @Query("SELECT * FROM value ORDER BY sort_order")
    fun observeValues(): Flow<List<PersonalValue>>

    @Query("SELECT * FROM value WHERE id = :id")
    suspend fun value(id: String): PersonalValue?

    @Query("SELECT COUNT(*) FROM value WHERE is_active")
    suspend fun activeCount(): Int

    @Query("SELECT COALESCE(MAX(sort_order), 0) + 1 FROM value")
    suspend fun nextOrder(): Int

    @Upsert
    suspend fun upsertValue(value: PersonalValue)

    @Query("UPDATE value SET meaning = :meaning WHERE id = :id")
    suspend fun setMeaning(id: String, meaning: String)

    @Query("DELETE FROM value WHERE id = :id")
    suspend fun deleteValue(id: String)

    @Query(
        "SELECT EXISTS(SELECT 1 FROM value_review WHERE value_id = :id) OR EXISTS(SELECT 1 FROM value_step WHERE value_id = :id) " +
            "OR EXISTS(SELECT 1 FROM situation WHERE value_id = :id)",
    )
    suspend fun hasHistory(id: String): Boolean

    @Query("SELECT * FROM value_review WHERE value_id = :valueId ORDER BY local_date")
    fun observeReviews(valueId: String): Flow<List<ValueReview>>

    @Query("SELECT * FROM value_review WHERE value_id = :valueId AND local_date >= :since ORDER BY local_date DESC LIMIT 1")
    suspend fun reviewSince(valueId: String, since: String): ValueReview?

    @Upsert
    suspend fun upsertReview(review: ValueReview)

    @Query("SELECT * FROM value_step WHERE value_id = :valueId ORDER BY done_at IS NOT NULL, due_date IS NULL, due_date, title")
    fun observeSteps(valueId: String): Flow<List<ValueStep>>

    @Upsert
    suspend fun upsertStep(step: ValueStep)

    @Query("DELETE FROM value_step WHERE id = :id")
    suspend fun deleteStep(id: String)

    // --- Экспорт и импорт ---

    @Query("SELECT * FROM technique_session ORDER BY started_at, id") suspend fun allSessions(): List<TechniqueSession>
    @Query("SELECT * FROM situation ORDER BY created_at, id") suspend fun allSituations(): List<Situation>
    @Query("SELECT * FROM situation_emotion ORDER BY situation_id, emotion_code") suspend fun allSituationEmotions(): List<SituationEmotion>
    @Query("SELECT * FROM value ORDER BY sort_order, id") suspend fun allValues(): List<PersonalValue>
    @Query("SELECT * FROM value_review ORDER BY local_date, id") suspend fun allReviews(): List<ValueReview>
    @Query("SELECT * FROM value_step ORDER BY id") suspend fun allSteps(): List<ValueStep>

    @Transaction
    suspend fun exportAll() =
        RegulationData(allSessions(), allSituations(), allSituationEmotions(), allValues(), allReviews(), allSteps())

    @Query("DELETE FROM technique_session") suspend fun clearSessions()
    @Query("DELETE FROM situation") suspend fun clearSituations()
    @Query("DELETE FROM value") suspend fun clearValues()

    @Transaction
    suspend fun replaceAll(data: RegulationData) {
        clearSessions()
        clearSituations()
        clearValues()
        insertAll(data)
    }

    /** Добавляет недостающее. При совпадении ключа остаётся текущая запись, а у ситуаций та, что новее. */
    @Transaction
    suspend fun mergeAll(data: RegulationData) {
        val current = exportAll()
        val situationTimes = current.situation.associate { it.id to it.updatedAt }
        val situations = data.situation.filter { (situationTimes[it.id] ?: Long.MIN_VALUE) < it.updatedAt }
        val changed = situations.map { it.id }.toSet()
        changed.forEach { clearSituationEmotions(it) }

        val valueIds = current.value.map { it.id }.toSet()
        var free = MAX_ACTIVE_VALUES - current.value.count { it.isActive }
        val values = data.value.filter { it.id !in valueIds }.map { value ->
            // Активных ценностей не больше пяти и после объединения.
            if (value.isActive && free-- <= 0) value.copy(isActive = false) else value
        }
        insertAll(
            RegulationData(
                data.sessions.missingIn(current.sessions) { it.id },
                situations,
                data.situationEmotions.filter { it.situationId in changed },
                values,
                data.reviews.missingIn(current.reviews) { it.id },
                data.steps.missingIn(current.steps) { it.id },
            ),
        )
    }

    suspend fun insertAll(data: RegulationData) {
        data.value.forEach { upsertValue(it) }
        data.sessions.forEach { insertSession(it) }
        data.situation.forEach { upsertSituation(it) }
        insertSituationEmotions(data.situationEmotions)
        data.reviews.forEach { upsertReview(it) }
        data.steps.forEach { upsertStep(it) }
    }

    companion object {
        const val MAX_ACTIVE_VALUES = 5
    }
}

private fun <T> List<T>.missingIn(current: List<T>, key: (T) -> String): List<T> {
    val known = current.map(key).toSet()
    return filter { key(it) !in known }
}

@Database(
    entities = [TechniqueSession::class, Situation::class, SituationEmotion::class, PersonalValue::class, ValueReview::class, ValueStep::class],
    version = 1,
)
@TypeConverters(Converters::class)
abstract class RegulationDatabase : RoomDatabase() {
    abstract fun dao(): RegulationDao
}
