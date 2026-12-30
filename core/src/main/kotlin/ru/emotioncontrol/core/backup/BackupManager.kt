package ru.emotioncontrol.core.backup

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import ru.emotioncontrol.core.emotions.CustomEmotion
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.time.AppClock
import java.io.File
import java.time.format.DateTimeFormatter

@Serializable
private data class BackupFile(
    val format: String,
    val version: Int,
    @SerialName("exported_at") val exportedAt: String,
    /** В файлах версии 1 этого поля нет: своих эмоций тогда не было. */
    @SerialName("custom_emotions") val customEmotions: List<CustomEmotion> = emptyList(),
    val sections: Map<String, JsonElement>,
)

/** Проверенный файл. Получить его можно только через [BackupManager.parse]. */
class ParsedBackup internal constructor(internal val customEmotions: List<CustomEmotion>, internal val sections: List<ParsedSection>)

/**
 * Собирает разделы в один файл и восстанавливает их. Базы разделов отдельные, общей транзакции нет,
 * поэтому перед импортом делается внутренняя копия [snapshot]. Она возвращается при ошибке в любом разделе,
 * а если приложение закрылось посреди импорта, то при следующем запуске.
 */
class BackupManager(
    sections: Collection<SectionBackup>,
    private val catalog: EmotionCatalog,
    private val snapshot: File,
    private val clock: AppClock,
) {
    private val sections = sections.sortedBy { it.key }
    private val mutex = Mutex()

    suspend fun export(): String = withContext(Dispatchers.IO) {
        BackupJson.encodeToString(
            BackupFile.serializer(),
            BackupFile(
                FORMAT, VERSION, clock.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME), catalog.custom,
                sections.associate { it.key to it.export() },
            ),
        )
    }

    suspend fun parse(text: String): ParsedBackup = withContext(Dispatchers.Default) {
        val root = try {
            BackupJson.parseToJsonElement(text) as? JsonObject
        } catch (e: SerializationException) {
            null
        }
        if (root == null || (root["format"] as? JsonPrimitive)?.content != FORMAT) {
            throw BackupException(BackupException.Reason.NOT_A_BACKUP, "Нет признака формата")
        }
        val version = (root["version"] as? JsonPrimitive)?.intOrNull ?: damaged("Нет версии")
        if (version > VERSION) throw BackupException(BackupException.Reason.NEWER_VERSION, "Версия $version")
        checkBackup(version in 1..VERSION) { "Неизвестная версия $version" }
        try {
            val file = BackupJson.decodeFromJsonElement(BackupFile.serializer(), root)
            val expected = sections.map { it.key }.toSet()
            checkBackup(file.sections.keys == expected) { "Разделы ${file.sections.keys}, ожидались $expected" }
            validate(file.customEmotions)
            val codes = catalog.builtInCodes + file.customEmotions.map { it.code }
            ParsedBackup(file.customEmotions, sections.map { it.parse(file.sections.getValue(it.key), codes) })
        } catch (e: IllegalArgumentException) {
            // SerializationException тоже сюда: не те поля или типы.
            damaged(e.message.orEmpty())
        }
    }

    /** Либо применяет файл целиком, либо возвращает всё как было и бросает исходную ошибку. */
    suspend fun import(backup: ParsedBackup, mode: ImportMode) = withContext(Dispatchers.IO + NonCancellable) {
        mutex.withLock {
            saveSnapshot(export())
            try {
                apply(backup, mode)
            } catch (e: Throwable) {
                restoreSnapshot()
                throw e
            }
            snapshot.delete()
        }
    }

    val needsRecovery: Boolean get() = snapshot.exists()

    /** Завершает возврат данных, если прошлый импорт был прерван. */
    suspend fun recover() = withContext(Dispatchers.IO + NonCancellable) {
        mutex.withLock {
            if (snapshot.exists()) {
                try {
                    restoreSnapshot()
                } catch (e: Exception) {
                    // Копию не удаляем, но и не мешаем приложению запускаться.
                    Log.e("BackupManager", "Не удалось вернуть данные после прерванного импорта", e)
                    snapshot.renameTo(File(snapshot.path + ".failed"))
                }
            }
        }
    }

    private suspend fun apply(backup: ParsedBackup, mode: ImportMode) {
        // Эмоции появляются раньше записей, а лишние уходят позже них: запись не остаётся без своей эмоции.
        catalog.updateCustom { current ->
            (if (mode == ImportMode.REPLACE) backup.customEmotions + current else current + backup.customEmotions).distinctBy { it.code }
        }
        backup.sections.forEach { it.apply(mode) }
        if (mode == ImportMode.REPLACE) catalog.updateCustom { backup.customEmotions }
    }

    private fun validate(emotions: List<CustomEmotion>) {
        checkUnique(emotions.map { it.code }, "свои эмоции")
        emotions.forEach {
            checkBackup(it.code.startsWith(EmotionCatalog.CUSTOM_PREFIX) && EmotionCatalog.isValidTitle(it.title)) { "Неверная своя эмоция ${it.code}" }
        }
    }

    private suspend fun restoreSnapshot() {
        apply(parse(snapshot.readText()), ImportMode.REPLACE)
        snapshot.delete()
    }

    private fun saveSnapshot(text: String) {
        // Сначала временный файл: неполная копия не должна выглядеть как готовая.
        val temp = File(snapshot.path + ".tmp")
        temp.outputStream().use {
            it.write(text.toByteArray())
            it.fd.sync()
        }
        check(temp.renameTo(snapshot)) { "Не удалось сохранить внутреннюю копию" }
    }

    companion object {
        const val FORMAT = "emotioncontrol-backup"
        const val VERSION = 2
    }
}
