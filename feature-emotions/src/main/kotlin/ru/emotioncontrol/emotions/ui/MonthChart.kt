package ru.emotioncontrol.emotions.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import ru.emotioncontrol.core.time.RuDates
import ru.emotioncontrol.core.ui.color
import ru.emotioncontrol.emotions.R
import java.time.LocalDate

private const val GROW_MS = 350

/** График месяца: столбик на каждый день, все одной высоты, сегменты по долям групп. */
@Composable
fun MonthChart(state: MonthState, onSelect: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val length = state.month.lengthOfMonth()
    // Рост начинается, когда данные месяца загружены. При выключенной анимации Compose сразу ставит конечное значение.
    val ready = state.loadedMonth == state.month
    val growth = remember(state.month) { Animatable(0f) }
    LaunchedEffect(state.month, ready) { if (ready) growth.animateTo(1f, tween(GROW_MS)) }
    val select by rememberUpdatedState(onSelect)
    val description = stringResource(R.string.chart_description, RuDates.month(state.month))

    Column(modifier.clearAndSetSemantics { contentDescription = description }) {
        Canvas(
            Modifier.fillMaxWidth().height(116.dp).pointerInput(state.month) {
                detectTapGestures { tap ->
                    val day = (tap.x / size.width * length).toInt().coerceIn(0, length - 1) + 1
                    select(state.month.atDay(day))
                }
            },
        ) {
            val slot = size.width / length
            val barWidth = slot - 3.dp.toPx()
            val gap = 2.dp.toPx()
            val inset = 4.dp.toPx()
            val bottom = size.height - inset
            val fullHeight = bottom - inset
            val radius = CornerRadius(2.5.dp.toPx())
            for (day in 1..length) {
                val date = state.month.atDay(day)
                val left = slot * (day - 1) + (slot - barWidth) / 2
                if (date == state.selected) {
                    drawRoundRect(scheme.outlineVariant, Offset(slot * (day - 1), 0f), Size(slot, size.height), CornerRadius(5.dp.toPx()))
                }
                val segments = state.days[date]?.segments.orEmpty()
                if (segments.isEmpty()) {
                    val height = 4.dp.toPx()
                    val color = if (date == state.selected) scheme.outline else scheme.outlineVariant
                    drawRoundRect(color, Offset(left, bottom - height), Size(barWidth, height), radius, alpha = if (date.isAfter(state.today)) 0.45f else 1f)
                } else {
                    val height = fullHeight * growth.value
                    val available = (height - gap * (segments.size - 1)).coerceAtLeast(0f)
                    var y = bottom
                    segments.forEach { segment ->
                        val part = available * segment.share
                        drawRoundRect(segment.group.color, Offset(left, y - part), Size(barWidth, part), radius)
                        y -= part + gap
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val style = MaterialTheme.typography.labelSmall
            Text(RuDates.day(state.month.atDay(1)), style = style, color = scheme.onSurfaceVariant)
            Text(RuDates.day(state.month.atEndOfMonth()), style = style, color = scheme.onSurfaceVariant)
        }
    }
}
