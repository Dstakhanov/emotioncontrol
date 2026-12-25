package ru.emotioncontrol.empathy.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Сущности заодно служат форматом экспорта, поэтому имена в JSON совпадают с именами колонок.

@Serializable
@Entity(tableName = "scenario_result")
data class ScenarioResult(
    @PrimaryKey val id: String,
    @SerialName("scenario_id") @ColumnInfo(name = "scenario_id", index = true) val scenarioId: String,
    /** Выбранные коды эмоций. */
    val feelings: List<String>,
    @SerialName("need_index") @ColumnInfo(name = "need_index") val needIndex: Int,
    @SerialName("reply_index") @ColumnInfo(name = "reply_index") val replyIndex: Int,
    @SerialName("completed_at") @ColumnInfo(name = "completed_at") val completedAt: Long,
)

@Serializable
@Entity(tableName = "daily_practice")
data class DailyPractice(
    @SerialName("local_date") @PrimaryKey @ColumnInfo(name = "local_date") val localDate: String,
    @SerialName("practice_id") @ColumnInfo(name = "practice_id") val practiceId: String,
    @SerialName("was_replaced") @ColumnInfo(name = "was_replaced") val wasReplaced: Boolean = false,
    @SerialName("done_at") @ColumnInfo(name = "done_at") val doneAt: Long? = null,
    val note: String? = null,
)

@Serializable
@Entity(tableName = "conversation")
data class Conversation(
    @PrimaryKey val id: String,
    @SerialName("local_date") @ColumnInfo(name = "local_date") val localDate: String,
    val person: String = "",
    val said: String = "",
    val felt: String = "",
    val needed: String = "",
    @SerialName("my_reply") @ColumnInfo(name = "my_reply") val myReply: String = "",
    @SerialName("better_reply") @ColumnInfo(name = "better_reply") val betterReply: String = "",
    @SerialName("was_checked") @ColumnInfo(name = "was_checked") val wasChecked: Boolean = false,
    @SerialName("created_at") @ColumnInfo(name = "created_at") val createdAt: Long,
    @SerialName("updated_at") @ColumnInfo(name = "updated_at") val updatedAt: Long,
) {
    val isEmpty: Boolean get() = !wasChecked && listOf(person, said, felt, needed, myReply, betterReply).all { it.isBlank() }
}

@Serializable
data class EmpathyData(
    @SerialName("scenario_result") val results: List<ScenarioResult>,
    @SerialName("daily_practice") val practices: List<DailyPractice>,
    @SerialName("conversation") val conversations: List<Conversation>,
)

class Converters {
    @TypeConverter
    fun codes(value: List<String>): String = value.joinToString(",")

    @TypeConverter
    fun codes(value: String): List<String> = if (value.isEmpty()) emptyList() else value.split(",")
}

@Dao
interface EmpathyDao {
    @Insert
    suspend fun insertResult(result: ScenarioResult)

    @Query("SELECT * FROM scenario_result ORDER BY completed_at, id")
    fun observeResults(): Flow<List<ScenarioResult>>

    @Query("SELECT * FROM daily_practice WHERE local_date = :date")
    fun observePractice(date: String): Flow<DailyPractice?>

    @Query("SELECT * FROM daily_practice WHERE local_date = :date")
    suspend fun practice(date: String): DailyPractice?

    @Upsert
    suspend fun upsertPractice(practice: DailyPractice)

    @Query("SELECT * FROM conversation ORDER BY local_date DESC, created_at DESC")
    fun observeConversations(): Flow<List<Conversation>>

    @Query("SELECT * FROM conversation WHERE id = :id")
    suspend fun conversation(id: String): Conversation?

    @Upsert
    suspend fun upsertConversation(conversation: Conversation)

    @Query("DELETE FROM conversation WHERE id = :id")
    suspend fun deleteConversation(id: String)

    // --- Экспорт и импорт ---

    @Query("SELECT * FROM scenario_result ORDER BY completed_at, id") suspend fun allResults(): List<ScenarioResult>
    @Query("SELECT * FROM daily_practice ORDER BY local_date") suspend fun allPractices(): List<DailyPractice>
    @Query("SELECT * FROM conversation ORDER BY created_at, id") suspend fun allConversations(): List<Conversation>

    @Transaction
    suspend fun exportAll() = EmpathyData(allResults(), allPractices(), allConversations())

    @Query("DELETE FROM scenario_result") suspend fun clearResults()
    @Query("DELETE FROM daily_practice") suspend fun clearPractices()
    @Query("DELETE FROM conversation") suspend fun clearConversations()

    @Transaction
    suspend fun replaceAll(data: EmpathyData) {
        clearResults()
        clearPractices()
        clearConversations()
        insertAll(data)
    }

    /** Добавляет недостающее. При совпадении ключа остаётся текущая запись, а у разговоров та, что новее. */
    @Transaction
    suspend fun mergeAll(data: EmpathyData) {
        val current = exportAll()
        val results = current.results.map { it.id }.toSet()
        val days = current.practices.map { it.localDate }.toSet()
        val times = current.conversations.associate { it.id to it.updatedAt }
        insertAll(
            EmpathyData(
                data.results.filter { it.id !in results },
                data.practices.filter { it.localDate !in days },
                data.conversations.filter { (times[it.id] ?: Long.MIN_VALUE) < it.updatedAt },
            ),
        )
    }

    suspend fun insertAll(data: EmpathyData) {
        data.results.forEach { insertResult(it) }
        data.practices.forEach { upsertPractice(it) }
        data.conversations.forEach { upsertConversation(it) }
    }
}

@Database(entities = [ScenarioResult::class, DailyPractice::class, Conversation::class], version = 1)
@TypeConverters(Converters::class)
abstract class EmpathyDatabase : RoomDatabase() {
    abstract fun dao(): EmpathyDao
}
