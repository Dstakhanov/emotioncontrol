package ru.emotioncontrol.core.emotions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.util.Locale
import java.util.UUID

@Serializable
data class Emotion(
    val code: String,
    val title: String,
    val group: EmotionGroup,
    val family: String,
    val hint: String,
    val starter: Boolean,
    @SerialName("sort_order") val sortOrder: Int,
    /** Эмоция из старого справочника: выбрать нельзя, но старые записи показываются правильно. */
    val archived: Boolean = false,
)

@Serializable
data class EmotionFamily(val code: String, val title: String, val group: EmotionGroup)

@Serializable
private data class CatalogFile(val families: List<EmotionFamily>, val emotions: List<Emotion>)

/**
 * Справочник эмоций: встроенный список и эмоции, которые добавил пользователь ([store]).
 *
 * Содержимое лежит в состоянии Compose, поэтому экраны и виджет сами обновляются, когда словарь пополнился.
 */
class EmotionCatalog(private val builtInFamilies: List<EmotionFamily>, private val builtIn: List<Emotion>, private val store: CustomEmotionStore? = null) {
    private val mutex = Mutex()
    private var index by mutableStateOf(Index(store?.load().orEmpty()))

    private inner class Index(val custom: List<CustomEmotion>) {
        val families = EmotionGroup.entries.filter { group -> custom.any { it.group == group } }
            .map { EmotionFamily(customFamily(it), CUSTOM_FAMILY_TITLE, it) } + builtInFamilies
        val all = (builtIn + custom.toEmotions()).sortedBy { it.sortOrder }
        val active = all.filterNot { it.archived }
        val byCode = all.associateBy { it.code }
        val byFamily = active.groupBy { it.family }
        val byGroup = active.groupBy { it.group }
        val searchIndex = active.map { it to normalize("${it.title}\n${it.hint}") }
    }

    /** Семейства. Первым в группе идёт «Свои», если в ней есть эмоции пользователя. */
    val families: List<EmotionFamily> get() = index.families

    /** Все эмоции, включая архивные. */
    val all: List<Emotion> get() = index.all

    /** Эмоции, которые можно выбрать. */
    val active: List<Emotion> get() = index.active

    /** Эмоции пользователя в порядке добавления. */
    val custom: List<CustomEmotion> get() = index.custom

    /** Коды, которые есть всегда, без эмоций пользователя. */
    val builtInCodes: Set<String> = builtIn.map { it.code }.toSet()

    fun find(code: String): Emotion? = index.byCode[code]

    /** Эмоция с таким же названием. Регистр, лишние пробелы и «ё» не важны. */
    fun findByTitle(title: String): Emotion? {
        val needle = normalize(cleanTitle(title))
        return active.find { normalize(it.title) == needle }
    }

    /** Добавляет эмоцию в словарь. Если такая уже есть, возвращает её. */
    @Throws(IOException::class)
    suspend fun add(title: String, group: EmotionGroup): Emotion {
        val clean = cleanTitle(title)
        require(isValidTitle(clean)) { "Неверное название" }
        return change { current ->
            if (findByTitle(clean) != null) current else current + CustomEmotion(customCode(clean), clean, group)
        }.let { findByTitle(clean)!! }
    }

    /** Меняет весь список эмоций пользователя. Нужен импорту. */
    @Throws(IOException::class)
    suspend fun updateCustom(update: (List<CustomEmotion>) -> List<CustomEmotion>) = change(update)

    private suspend fun change(update: (List<CustomEmotion>) -> List<CustomEmotion>) = withContext(Dispatchers.IO + NonCancellable) {
        mutex.withLock {
            val new = update(custom)
            if (new != custom) {
                store?.save(new)
                index = Index(new)
            }
        }
    }

    private fun List<CustomEmotion>.toEmotions(): List<Emotion> {
        val start = (builtIn.maxOfOrNull { it.sortOrder } ?: 0) + 1
        return mapIndexed { i, it -> Emotion(it.code, it.title, it.group, customFamily(it.group), hint = "", starter = false, sortOrder = start + i) }
    }

    fun ofGroup(group: EmotionGroup): List<Emotion> = index.byGroup[group].orEmpty()

    fun familiesOf(group: EmotionGroup): List<EmotionFamily> = families.filter { it.group == group }

    fun ofFamily(family: String): List<Emotion> = index.byFamily[family].orEmpty()

    fun starters(group: EmotionGroup): List<Emotion> = ofGroup(group).filter { it.starter }

    fun search(query: String): List<Emotion> {
        val needle = normalize(query.trim())
        if (needle.isEmpty()) return emptyList()
        val found = index.searchIndex.filter { needle in it.second }.map { it.first }
        // Совпадения в названии важнее совпадений в подсказке.
        return found.sortedBy { if (needle in normalize(it.title)) 0 else 1 }
    }

    /**
     * Частые эмоции группы: сначала по числу записей, недостающие места занимают стартовые.
     * [counts]: код эмоции → сколько раз отмечена.
     */
    fun frequent(group: EmotionGroup, counts: Map<String, Int>, limit: Int = FREQUENT_COUNT): List<Emotion> {
        val used = ofGroup(group).filter { (counts[it.code] ?: 0) > 0 }.sortedByDescending { counts[it.code] }
        return (used + starters(group)).distinct().take(limit)
    }

    companion object {
        const val FREQUENT_COUNT = 7
        const val MAX_TITLE_LENGTH = 30
        const val CUSTOM_PREFIX = "custom-"
        private const val CUSTOM_FAMILY_TITLE = "Свои"

        fun parse(json: String, store: CustomEmotionStore? = null): EmotionCatalog {
            val file = Json.decodeFromString<CatalogFile>(json)
            return EmotionCatalog(file.families, file.emotions, store)
        }

        /** Убирает лишние пробелы и начинает с большой буквы, как во всём справочнике. */
        fun cleanTitle(title: String): String = title.trim().replace(Regex("\\s+"), " ").replaceFirstChar { it.titlecase(Locale.ROOT) }

        fun isValidTitle(title: String): Boolean = title.isNotBlank() && title.length <= MAX_TITLE_LENGTH && title == cleanTitle(title)

        private fun customFamily(group: EmotionGroup) = CUSTOM_PREFIX + group.name

        /** Код зависит только от названия: одна и та же эмоция, добавленная на двух телефонах, при импорте не раздвоится. */
        private fun customCode(title: String) = CUSTOM_PREFIX + UUID.nameUUIDFromBytes(normalize(title).toByteArray())

        private fun normalize(text: String) = text.lowercase(Locale.ROOT).replace('ё', 'е')
    }
}
