package ru.emotioncontrol.emotions.domain

import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.emotions.EmotionGroup
import ru.emotioncontrol.emotions.data.Entry
import java.time.LocalDate

/** Одна отмеченная эмоция: группа, сила 1..3 и время записи. */
data class Mark(val group: EmotionGroup, val intensity: Int, val occurredAt: Long)

data class Segment(val group: EmotionGroup, val share: Float)

/** [segments] идут снизу вверх, их доли в сумме дают 1. У пустого дня сегментов нет. */
data class DayStats(val entryCount: Int, val segments: List<Segment>, val dominant: EmotionGroup?) {
    companion object {
        val EMPTY = DayStats(0, emptyList(), null)
    }
}

/** Порядок сегментов снизу вверх. */
val STACK_ORDER = listOf(EmotionGroup.CALM, EmotionGroup.JOY, EmotionGroup.SAD, EmotionGroup.TENSE)

fun dayStats(marks: List<Mark>, entryCount: Int): DayStats {
    if (marks.isEmpty()) return DayStats.EMPTY
    val weights = marks.groupBy { it.group }.mapValues { (_, list) -> list.sumOf { it.intensity } }
    val total = weights.values.sum()
    // При равенстве весов побеждает группа с более поздней записью.
    val dominant = weights.keys.maxWith(
        compareBy<EmotionGroup> { weights.getValue(it) }
            .thenBy { group -> marks.filter { it.group == group }.maxOf { it.occurredAt } }
            .thenBy { STACK_ORDER.indexOf(it) },
    )
    val segments = STACK_ORDER.mapNotNull { group -> weights[group]?.let { Segment(group, it.toFloat() / total) } }
    return DayStats(entryCount, segments, dominant)
}

fun List<Entry>.statsByDay(catalog: EmotionCatalog): Map<LocalDate, DayStats> =
    groupBy { it.entry.localDate }.mapValues { (_, entries) ->
        val marks = entries.flatMap { entry ->
            entry.emotions.mapNotNull { row -> catalog.find(row.code)?.let { Mark(it.group, row.intensity, entry.entry.occurredAt) } }
        }
        dayStats(marks, entries.size)
    }
