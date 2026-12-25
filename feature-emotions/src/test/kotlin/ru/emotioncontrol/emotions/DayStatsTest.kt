package ru.emotioncontrol.emotions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.emotioncontrol.core.emotions.EmotionGroup.CALM
import ru.emotioncontrol.core.emotions.EmotionGroup.JOY
import ru.emotioncontrol.core.emotions.EmotionGroup.SAD
import ru.emotioncontrol.core.emotions.EmotionGroup.TENSE
import ru.emotioncontrol.emotions.domain.Mark
import ru.emotioncontrol.emotions.domain.dayStats

class DayStatsTest {
    @Test
    fun `доли считаются по сумме силы, а не по числу эмоций`() {
        val stats = dayStats(listOf(Mark(JOY, 3, 1), Mark(TENSE, 1, 2), Mark(TENSE, 1, 3), Mark(CALM, 1, 4)), 4)
        assertEquals(listOf(CALM, JOY, TENSE), stats.segments.map { it.group })
        assertEquals(listOf(1f / 6, 3f / 6, 2f / 6), stats.segments.map { it.share })
        assertEquals(JOY, stats.dominant)
        assertEquals(4, stats.entryCount)
    }

    @Test
    fun `сегменты снизу вверх - CALM JOY SAD TENSE`() {
        val stats = dayStats(listOf(Mark(TENSE, 1, 1), Mark(SAD, 1, 2), Mark(JOY, 1, 3), Mark(CALM, 1, 4)), 4)
        assertEquals(listOf(CALM, JOY, SAD, TENSE), stats.segments.map { it.group })
        assertEquals(1f, stats.segments.sumOf { it.share.toDouble() }.toFloat(), 0.0001f)
    }

    @Test
    fun `при равенстве весов преобладает группа с более поздней записью`() {
        assertEquals(SAD, dayStats(listOf(Mark(JOY, 2, 10), Mark(SAD, 2, 20)), 2).dominant)
        assertEquals(JOY, dayStats(listOf(Mark(JOY, 2, 30), Mark(SAD, 2, 20)), 2).dominant)
        // Более поздняя запись группы с меньшим весом ничего не меняет.
        assertEquals(JOY, dayStats(listOf(Mark(JOY, 2, 30), Mark(SAD, 2, 20), Mark(CALM, 1, 99)), 3).dominant)
    }

    @Test
    fun `пустой день`() {
        val stats = dayStats(emptyList(), 0)
        assertTrue(stats.segments.isEmpty())
        assertNull(stats.dominant)
    }
}
