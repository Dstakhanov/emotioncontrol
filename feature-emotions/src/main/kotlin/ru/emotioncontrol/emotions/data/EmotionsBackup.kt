package ru.emotioncontrol.emotions.data

import androidx.room.withTransaction
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import ru.emotioncontrol.core.backup.BackupJson
import ru.emotioncontrol.core.backup.ImportMode
import ru.emotioncontrol.core.backup.ParsedSection
import ru.emotioncontrol.core.backup.SectionBackup
import ru.emotioncontrol.core.backup.checkBackup
import ru.emotioncontrol.core.backup.checkUnique
import ru.emotioncontrol.core.backup.parseBackupDate
import ru.emotioncontrol.core.emotions.EmotionCatalog
import javax.inject.Inject

@Serializable
private data class EntryDto(
    val id: String,
    @SerialName("local_date") val localDate: String,
    @SerialName("occurred_at") val occurredAt: Long,
    @SerialName("zone_offset_min") val zoneOffsetMin: Int,
    val note: String?,
    val source: EntrySource,
    @SerialName("created_at") val createdAt: Long,
    @SerialName("updated_at") val updatedAt: Long,
    val emotions: List<EmotionDto>,
)

@Serializable
private data class EmotionDto(val code: String, val intensity: Int)

class EmotionsBackup @Inject constructor(
    private val db: EmotionsDatabase,
    private val repository: EntryRepository,
    private val catalog: EmotionCatalog,
) : SectionBackup {
    override val key = "emotions"
    private val serializer = ListSerializer(EntryDto.serializer())

    override suspend fun export(): JsonElement = BackupJson.encodeToJsonElement(
        serializer,
        db.entries().all().map { (entry, emotions) ->
            EntryDto(
                entry.id, entry.localDate.toString(), entry.occurredAt, entry.zoneOffsetMin, entry.note, entry.source,
                entry.createdAt, entry.updatedAt, emotions.map { EmotionDto(it.code, it.intensity) },
            )
        },
    )

    override fun parse(data: JsonElement): ParsedSection {
        val entries = BackupJson.decodeFromJsonElement(serializer, data).map(::toEntry)
        checkUnique(entries.map { it.entry.id }, "записи")
        return ParsedSection { mode -> apply(entries, mode) }
    }

    private fun toEntry(dto: EntryDto): Entry {
        checkBackup(dto.id.isNotBlank()) { "Запись без id" }
        checkBackup(dto.zoneOffsetMin in -18 * 60..18 * 60) { "Неверный пояс у ${dto.id}" }
        checkBackup(dto.emotions.isNotEmpty()) { "Нет эмоций у ${dto.id}" }
        checkUnique(dto.emotions.map { it.code }, "эмоции записи ${dto.id}")
        dto.emotions.forEach {
            checkBackup(catalog.find(it.code) != null) { "Неизвестная эмоция ${it.code}" }
            checkBackup(it.intensity in 1..3) { "Неверная сила у ${dto.id}" }
        }
        val entity = EntryEntity(
            dto.id, parseBackupDate(dto.localDate), dto.occurredAt, dto.zoneOffsetMin, dto.note, dto.source, dto.createdAt, dto.updatedAt,
        )
        checkBackup(runCatching { entity.localDateTime.toLocalDate() }.getOrNull() == entity.localDate) { "День не совпадает со временем у ${dto.id}" }
        return Entry(entity, dto.emotions.map { EntryEmotion(dto.id, it.code, it.intensity) })
    }

    private suspend fun apply(entries: List<Entry>, mode: ImportMode) {
        val dao = db.entries()
        db.withTransaction {
            if (mode == ImportMode.REPLACE) dao.deleteAll()
            val existing = if (mode == ImportMode.MERGE) dao.all().associate { it.entry.id to it.entry.updatedAt } else emptyMap()
            entries.forEach { entry ->
                val current = existing[entry.entry.id]
                if (current == null) dao.insert(entry) else if (entry.entry.updatedAt > current) dao.update(entry)
            }
        }
        repository.notifyChanged()
    }
}
