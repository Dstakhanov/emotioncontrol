package ru.emotioncontrol.emotions.data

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
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

enum class EntrySource { APP, WIDGET }

@Entity(tableName = "entry")
data class EntryEntity(
    @PrimaryKey val id: String,
    /** День события в часовом поясе на момент записи. Смена пояса его не меняет. */
    @ColumnInfo(name = "local_date", index = true) val localDate: LocalDate,
    @ColumnInfo(name = "occurred_at") val occurredAt: Long,
    @ColumnInfo(name = "zone_offset_min") val zoneOffsetMin: Int,
    val note: String?,
    val source: EntrySource,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
) {
    /** Местное время события, каким оно было при записи. */
    val localDateTime: LocalDateTime
        get() = LocalDateTime.ofInstant(Instant.ofEpochMilli(occurredAt), ZoneOffset.ofTotalSeconds(zoneOffsetMin * 60))
}

@Entity(
    tableName = "entry_emotion",
    primaryKeys = ["entry_id", "emotion_code"],
    foreignKeys = [ForeignKey(EntryEntity::class, ["id"], ["entry_id"], onDelete = ForeignKey.CASCADE)],
)
data class EntryEmotion(
    @ColumnInfo(name = "entry_id") val entryId: String,
    @ColumnInfo(name = "emotion_code") val code: String,
    val intensity: Int,
)

/** Запись вместе с её эмоциями. */
data class Entry(
    @Embedded val entry: EntryEntity,
    @Relation(parentColumn = "id", entityColumn = "entry_id") val emotions: List<EntryEmotion>,
)

data class EmotionCount(@ColumnInfo(name = "emotion_code") val code: String, val count: Int)

class Converters {
    @TypeConverter
    fun toDate(value: String?): LocalDate? = value?.let(LocalDate::parse)

    @TypeConverter
    fun fromDate(value: LocalDate?): String? = value?.toString()
}

@Dao
interface EntryDao {
    @Transaction
    @Query("SELECT * FROM entry WHERE local_date BETWEEN :from AND :to ORDER BY occurred_at")
    fun observe(from: LocalDate, to: LocalDate): Flow<List<Entry>>

    @Transaction
    @Query("SELECT * FROM entry WHERE id = :id")
    suspend fun get(id: String): Entry?

    @Transaction
    @Query("SELECT * FROM entry ORDER BY occurred_at")
    suspend fun all(): List<Entry>

    @Query(
        "SELECT emotion_code, COUNT(*) AS count FROM entry_emotion JOIN entry ON entry.id = entry_id " +
            "WHERE local_date >= :since GROUP BY emotion_code",
    )
    fun observeCounts(since: LocalDate): Flow<List<EmotionCount>>

    @Insert
    suspend fun insertEntry(entry: EntryEntity)

    @Insert
    suspend fun insertEmotions(emotions: List<EntryEmotion>)

    @Update
    suspend fun updateEntry(entry: EntryEntity)

    @Query("DELETE FROM entry_emotion WHERE entry_id = :id")
    suspend fun deleteEmotions(id: String)

    @Query("UPDATE entry_emotion SET intensity = :intensity WHERE entry_id = :id AND emotion_code = :code")
    suspend fun setIntensity(id: String, code: String, intensity: Int): Int

    @Query("UPDATE entry SET updated_at = :now WHERE id = :id")
    suspend fun touch(id: String, now: Long)

    @Query("DELETE FROM entry WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM entry")
    suspend fun deleteAll()

    @Transaction
    suspend fun insert(entry: Entry) {
        insertEntry(entry.entry)
        insertEmotions(entry.emotions)
    }

    @Transaction
    suspend fun update(entry: Entry) {
        updateEntry(entry.entry)
        deleteEmotions(entry.entry.id)
        insertEmotions(entry.emotions)
    }
}

@Database(entities = [EntryEntity::class, EntryEmotion::class], version = 1)
@TypeConverters(Converters::class)
abstract class EmotionsDatabase : RoomDatabase() {
    abstract fun entries(): EntryDao
}
