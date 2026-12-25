package ru.emotioncontrol.emotions.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.emotioncontrol.core.emotions.EmotionGroup
import ru.emotioncontrol.core.time.RuDates
import ru.emotioncontrol.core.ui.AppIcon
import ru.emotioncontrol.core.ui.color
import ru.emotioncontrol.core.ui.contentColor
import ru.emotioncontrol.emotions.R
import ru.emotioncontrol.emotions.domain.DayStats
import java.time.DayOfWeek
import java.time.LocalDate

/** Календарь месяца, неделя с понедельника. */
@Composable
fun MonthCalendar(state: MonthState, onSelect: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    val offset = state.month.atDay(1).dayOfWeek.value - 1
    val length = state.month.lengthOfMonth()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
            DayOfWeek.entries.forEach {
                Text(
                    RuDates.weekday(it), Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1,
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        for (week in 0 until (offset + length + 6) / 7) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (column in 0 until 7) {
                    val day = week * 7 + column - offset + 1
                    if (day in 1..length) {
                        val date = state.month.atDay(day)
                        DayCell(date, state.days[date] ?: DayStats.EMPTY, date == state.selected, date == state.today, !date.isAfter(state.today), Modifier.weight(1f)) { onSelect(date) }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, stats: DayStats, selected: Boolean, today: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val group = stats.dominant
    val description = dayDescription(date, stats)
    Column(
        modifier
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(group?.color ?: scheme.surfaceVariant)
            .then(if (selected) Modifier.border(2.dp, scheme.onSurface, shape) else Modifier)
            .selectable(selected, enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "${date.dayOfMonth}",
            Modifier.clearAndSetSemantics { },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (today) FontWeight.Black else FontWeight.Normal,
            color = group?.contentColor ?: scheme.onSurfaceVariant,
        )
        if (group != null) AppIcon(group.icon, null, Modifier.size(16.dp), group.contentColor)
    }
}

@Composable
fun dayDescription(date: LocalDate, stats: DayStats): String {
    val day = RuDates.day(date)
    val dominant = stats.dominant ?: return stringResource(R.string.day_empty_description, day)
    val name = when (dominant) {
        EmotionGroup.JOY -> R.string.dominant_joy
        EmotionGroup.CALM -> R.string.dominant_calm
        EmotionGroup.SAD -> R.string.dominant_sad
        EmotionGroup.TENSE -> R.string.dominant_tense
    }
    return stringResource(R.string.day_description, day, stringResource(name), pluralStringResource(R.plurals.entries, stats.entryCount, stats.entryCount))
}
