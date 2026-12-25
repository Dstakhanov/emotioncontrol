package ru.emotioncontrol.regulation.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.emotioncontrol.core.ui.FlatCard
import ru.emotioncontrol.core.ui.NoteField
import ru.emotioncontrol.core.ui.PrimaryButton
import ru.emotioncontrol.core.ui.SecondaryButton
import ru.emotioncontrol.core.ui.SecondaryText
import ru.emotioncontrol.regulation.R
import ru.emotioncontrol.regulation.data.Technique
import kotlin.math.PI
import kotlin.math.cos
import ru.emotioncontrol.core.R as CoreR

@Composable
fun TechniqueContent(technique: Technique) = when (technique) {
    Technique.BREATHING -> Breathing()
    Technique.GROUNDING -> StepByStep(stringArrayResource(R.array.grounding_steps).toList())
    Technique.PAUSE -> StepByStep(stringArrayResource(R.array.pause_steps).toList())
    Technique.MUSCLES -> Muscles()
    Technique.REFRAME -> Reframe()
    Technique.DEFUSION -> Defusion()
}

private const val INHALE_MS = 4_000L
private const val EXHALE_MS = 6_000L

/** Размер круга от 0 до 1 в заданный момент: 4 секунды растёт, 6 секунд сжимается, без рывков на концах. */
internal fun breathSize(elapsedMs: Long): Float {
    val moment = elapsedMs % (INHALE_MS + EXHALE_MS)
    val phase = if (moment < INHALE_MS) moment.toFloat() / INHALE_MS else 1f - (moment - INHALE_MS).toFloat() / EXHALE_MS
    return ((1 - cos(phase * PI)) / 2).toFloat()
}

internal fun isInhale(elapsedMs: Long) = elapsedMs % (INHALE_MS + EXHALE_MS) < INHALE_MS

/** Прошедшее время, пока [running]. В фоне стоит на месте, поворот экрана переживает. */
@Composable
private fun rememberElapsed(running: Boolean, limitMs: Long): Long {
    var elapsed by rememberSaveable { mutableLongStateOf(0) }
    val view = LocalView.current
    DisposableEffect(running) {
        view.keepScreenOn = running
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(running, limitMs) {
        if (!running) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (elapsed < limitMs) {
            withFrameMillis { now ->
                // Большой разрыв между кадрами значит, что экран был свёрнут.
                elapsed = (elapsed + (now - last).coerceIn(0, 100)).coerceAtMost(limitMs)
                last = now
            }
        }
    }
    return elapsed
}

@Composable
private fun Breathing() {
    var minutes by rememberSaveable { mutableIntStateOf(1) }
    var running by rememberSaveable { mutableStateOf(false) }
    val limit = minutes * 60_000L
    val elapsed = rememberElapsed(running, limit)
    val finished = elapsed >= limit
    val color = MaterialTheme.colorScheme.primaryContainer

    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        if (!running) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 3, 5).forEach { option ->
                    FilterChip(option == minutes, { minutes = option }, { Text(pluralStringResource(R.plurals.minutes, option, option)) })
                }
            }
        }
        Box(Modifier.widthIn(max = 320.dp).fillMaxWidth().aspectRatio(1f), Alignment.Center) {
            val size = if (running && !finished) breathSize(elapsed) else 0f
            Canvas(Modifier.fillMaxSize()) { drawCircle(color, this.size.minDimension / 2 * (0.45f + 0.55f * size)) }
            if (running && !finished) {
                Text(
                    stringResource(if (isInhale(elapsed)) R.string.breathing_in else R.string.breathing_out),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        when {
            !running -> PrimaryButton(stringResource(R.string.technique_start), { running = true })
            finished -> Text(stringResource(R.string.technique_complete), textAlign = TextAlign.Center)
            else -> SecondaryText(stringResource(R.string.time_left, clockText(limit - elapsed)))
        }
        SecondaryText(stringResource(R.string.breathing_warning))
    }
}

private fun clockText(ms: Long): String {
    val seconds = (ms + 999) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

@Composable
private fun StepByStep(steps: List<String>) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    LinearProgressIndicator({ (index + 1f) / steps.size }, Modifier.fillMaxWidth(), drawStopIndicator = {})
    FlatCard {
        SecondaryText(stringResource(CoreR.string.step_of, index + 1, steps.size))
        Text(steps[index], Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.headlineSmall)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (index > 0) SecondaryButton(stringResource(CoreR.string.action_back), { index-- })
        if (index < steps.lastIndex) PrimaryButton(stringResource(R.string.technique_next), { index++ })
    }
    if (index == steps.lastIndex) SecondaryText(stringResource(R.string.technique_complete))
}

private const val TENSE_MS = 5_000L
private const val RELEASE_MS = 10_000L

@Composable
private fun Muscles() {
    val groups = stringArrayResource(R.array.muscle_groups)
    var index by rememberSaveable { mutableIntStateOf(-1) }
    SecondaryText(stringResource(R.string.muscles_warning))
    when {
        index < 0 -> {
            FlatCard { groups.forEach { Text(it) } }
            PrimaryButton(stringResource(R.string.technique_start), { index = 0 })
        }
        index > groups.lastIndex -> Text(stringResource(R.string.technique_complete))
        else -> key(index) {
            val total = TENSE_MS + RELEASE_MS
            val elapsed = rememberElapsed(true, total)
            LaunchedEffect(elapsed >= total) { if (elapsed >= total) index++ }
            val tense = elapsed < TENSE_MS
            FlatCard {
                SecondaryText(stringResource(CoreR.string.step_of, index + 1, groups.size))
                Text(groups[index], style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(if (tense) R.string.muscles_tense else R.string.muscles_release),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.titleLarge,
                )
                val left = if (tense) TENSE_MS - elapsed else total - elapsed
                LinearProgressIndicator({ left.toFloat() / if (tense) TENSE_MS else RELEASE_MS }, Modifier.fillMaxWidth(), drawStopIndicator = {})
                SecondaryText(stringResource(R.string.time_left, clockText(left)))
            }
            SecondaryButton(stringResource(R.string.muscles_skip), { index++ })
        }
    }
}

@Composable
private fun Reframe() {
    stringArrayResource(R.array.reframe_questions).forEachIndexed { index, question ->
        var answer by rememberSaveable(index) { mutableStateOf("") }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(question, style = MaterialTheme.typography.titleMedium)
            NoteField(answer, { answer = it }, null, minLines = 2)
        }
    }
    SecondaryText(stringResource(R.string.answers_not_saved))
}

@Composable
private fun Defusion() {
    var thought by rememberSaveable { mutableStateOf("") }
    NoteField(thought, { thought = it }, stringResource(R.string.defusion_think), minLines = 2)
    FlatCard {
        Text(
            if (thought.isBlank()) stringResource(R.string.defusion_notice) else stringResource(R.string.defusion_result, thought.trim()),
            style = MaterialTheme.typography.headlineSmall,
        )
    }
    SecondaryText(stringResource(R.string.defusion_hint))
    SecondaryText(stringResource(R.string.answers_not_saved))
}
