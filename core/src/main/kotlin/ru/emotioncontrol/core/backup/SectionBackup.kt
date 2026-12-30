package ru.emotioncontrol.core.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.time.LocalDate
import java.time.format.DateTimeParseException

enum class ImportMode { MERGE, REPLACE }

/** Файл нельзя импортировать. Данные приложения при этом не изменены. */
class BackupException(val reason: Reason, detail: String) : Exception(detail) {
    enum class Reason { NOT_A_BACKUP, NEWER_VERSION, DAMAGED }
}

/** Контракт экспорта и импорта: его реализует каждый раздел для своей базы. */
interface SectionBackup {
    /** Имя раздела в файле. После релиза не меняется. */
    val key: String

    suspend fun export(): JsonElement

    /**
     * Полностью проверяет данные, ничего не меняя. При ошибке бросает [BackupException].
     * [emotions]: допустимые коды, то есть встроенный справочник и свои эмоции из этого же файла.
     */
    fun parse(data: JsonElement, emotions: Set<String>): ParsedSection
}

/** Проверенные данные раздела, готовые к записи одной транзакцией. */
fun interface ParsedSection {
    suspend fun apply(mode: ImportMode)
}

/** Строгий формат: лишние поля означают файл другой версии. */
val BackupJson = Json { encodeDefaults = true }

fun damaged(detail: String): Nothing = throw BackupException(BackupException.Reason.DAMAGED, detail)

fun checkBackup(condition: Boolean, detail: () -> String) {
    if (!condition) damaged(detail())
}

fun <T> checkUnique(items: List<T>, what: String) = checkBackup(items.size == items.toSet().size) { "Повторяются ключи: $what" }

fun parseBackupDate(text: String): LocalDate = try {
    LocalDate.parse(text)
} catch (e: DateTimeParseException) {
    damaged("Неверная дата: $text")
}
