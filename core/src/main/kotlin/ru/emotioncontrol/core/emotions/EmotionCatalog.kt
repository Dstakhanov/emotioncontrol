package ru.emotioncontrol.core.emotions

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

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

/** Справочник эмоций. Не зависит от Android, поэтому проверяется обычными тестами. */
class EmotionCatalog(families: List<EmotionFamily>, emotions: List<Emotion>) {
    val families: List<EmotionFamily> = families

    /** Все эмоции, включая архивные. */
    val all: List<Emotion> = emotions.sortedBy { it.sortOrder }

    /** Эмоции, которые можно выбрать. */
    val active: List<Emotion> = all.filterNot { it.archived }

    private val byCode = all.associateBy { it.code }
    private val byFamily = active.groupBy { it.family }
    private val byGroup = active.groupBy { it.group }
    private val searchIndex = active.map { it to normalize("${it.title}\n${it.hint}") }

    fun find(code: String): Emotion? = byCode[code]

    fun ofGroup(group: EmotionGroup): List<Emotion> = byGroup[group].orEmpty()

    fun familiesOf(group: EmotionGroup): List<EmotionFamily> = families.filter { it.group == group }

    fun ofFamily(family: String): List<Emotion> = byFamily[family].orEmpty()

    fun starters(group: EmotionGroup): List<Emotion> = ofGroup(group).filter { it.starter }

    fun search(query: String): List<Emotion> {
        val needle = normalize(query.trim())
        if (needle.isEmpty()) return emptyList()
        val found = searchIndex.filter { needle in it.second }.map { it.first }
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

        fun parse(json: String): EmotionCatalog {
            val file = Json.decodeFromString<CatalogFile>(json)
            return EmotionCatalog(file.families, file.emotions)
        }

        private fun normalize(text: String) = text.lowercase(Locale.ROOT).replace('ё', 'е')
    }
}
