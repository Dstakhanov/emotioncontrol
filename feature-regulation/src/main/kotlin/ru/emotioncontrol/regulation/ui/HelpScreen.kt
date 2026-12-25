package ru.emotioncontrol.regulation.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.time.AppClock
import ru.emotioncontrol.core.time.RuDates
import ru.emotioncontrol.core.ui.AppScreen
import ru.emotioncontrol.core.ui.BottomButtons
import ru.emotioncontrol.core.ui.EmotionPicker
import ru.emotioncontrol.core.ui.FlatCard
import ru.emotioncontrol.core.ui.PrimaryButton
import ru.emotioncontrol.core.ui.ScoreSlider
import ru.emotioncontrol.core.ui.ScreenColumn
import ru.emotioncontrol.core.ui.SecondaryButton
import ru.emotioncontrol.core.ui.SecondaryText
import ru.emotioncontrol.regulation.R
import ru.emotioncontrol.regulation.data.RegulationRepository
import ru.emotioncontrol.regulation.data.Technique
import ru.emotioncontrol.regulation.data.TechniqueStats
import java.time.Instant
import javax.inject.Inject
import kotlin.math.abs
import ru.emotioncontrol.core.R as CoreR

enum class HelpStage { EMOTION, BEFORE, CHOOSE, TECHNIQUE, AFTER, FINISHED }

data class HelpState(
    val stage: HelpStage = HelpStage.EMOTION,
    val emotion: String? = null,
    val before: Int = 5,
    val after: Int = 5,
    val technique: Technique? = null,
    val stats: Map<Technique, TechniqueStats> = emptyMap(),
)

@HiltViewModel
class HelpViewModel @Inject constructor(
    private val repository: RegulationRepository,
    private val clock: AppClock,
    val catalog: EmotionCatalog,
) : ViewModel() {
    private val local = MutableStateFlow(HelpState())
    private var startedAt = Instant.EPOCH
    private var durationSec = 0

    val state: StateFlow<HelpState> = combine(local, repository.stats) { state, stats -> state.copy(stats = stats.associateBy { it.technique }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HelpState())

    fun setEmotion(code: String) = local.update { it.copy(emotion = if (it.emotion == code) null else code) }
    fun setBefore(value: Int) = local.update { it.copy(before = value, after = value) }
    fun setAfter(value: Int) = local.update { it.copy(after = value) }
    fun go(stage: HelpStage) = local.update { it.copy(stage = stage) }

    fun start(technique: Technique) {
        startedAt = clock.now().toInstant()
        local.update { it.copy(technique = technique, stage = HelpStage.TECHNIQUE) }
    }

    fun complete() {
        durationSec = (clock.now().toInstant().epochSecond - startedAt.epochSecond).toInt().coerceAtLeast(0)
        go(HelpStage.AFTER)
    }

    fun save(withAfter: Boolean) {
        val state = local.value
        val technique = state.technique ?: return
        if (state.stage != HelpStage.AFTER) return
        go(HelpStage.FINISHED)
        viewModelScope.launch {
            repository.saveSession(technique, state.emotion, state.before, state.after.takeIf { withAfter }, startedAt.toEpochMilli(), durationSec)
            local.update { it.copy(technique = null) }
        }
    }
}

@Composable
fun HelpScreen(onExit: () -> Unit, viewModel: HelpViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val technique = state.technique
    LaunchedEffect(state.stage, technique) { if (state.stage == HelpStage.FINISHED && technique == null) onExit() }

    val previous = when (state.stage) {
        HelpStage.EMOTION, HelpStage.AFTER, HelpStage.FINISHED -> null
        HelpStage.BEFORE -> HelpStage.EMOTION
        HelpStage.CHOOSE -> HelpStage.BEFORE
        HelpStage.TECHNIQUE -> HelpStage.CHOOSE
    }
    val back = { if (previous != null) viewModel.go(previous) else onExit() }
    BackHandler(enabled = previous != null, onBack = back)

    when (state.stage) {
        HelpStage.EMOTION -> AppScreen(stringResource(R.string.help_emotion), back, bottomBar = {
            BottomButtons {
                PrimaryButton(stringResource(if (state.emotion == null) CoreR.string.action_skip else CoreR.string.action_next), { viewModel.go(HelpStage.BEFORE) }, Modifier.weight(1f))
            }
        }) { padding ->
            EmotionPicker(viewModel.catalog, setOfNotNull(state.emotion), { viewModel.setEmotion(it.code) }, Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp))
        }

        HelpStage.BEFORE -> AppScreen(stringResource(R.string.help_before), back, bottomBar = {
            BottomButtons { PrimaryButton(stringResource(CoreR.string.action_next), { viewModel.go(HelpStage.CHOOSE) }, Modifier.weight(1f)) }
        }) { padding ->
            ScreenColumn(padding) {
                ScoreSlider(stringResource(R.string.help_tension), state.before, viewModel::setBefore, 0..10)
                SecondaryText(stringResource(R.string.help_scale_hint))
            }
        }

        HelpStage.CHOOSE -> AppScreen(stringResource(R.string.help_choose), back) { padding ->
            ScreenColumn(padding) {
                Technique.entries.forEach { TechniqueCard(it, state.stats[it]) { viewModel.start(it) } }
            }
        }

        HelpStage.TECHNIQUE -> if (technique != null) AppScreen(stringResource(technique.title), back, bottomBar = {
            BottomButtons { PrimaryButton(stringResource(R.string.help_finish), viewModel::complete, Modifier.weight(1f)) }
        }) { padding -> ScreenColumn(padding) { TechniqueContent(technique) } }

        HelpStage.AFTER, HelpStage.FINISHED -> AppScreen(stringResource(R.string.help_after), back, bottomBar = {
            BottomButtons {
                SecondaryButton(stringResource(R.string.help_skip_after), { viewModel.save(false) }, Modifier.weight(1f))
                PrimaryButton(stringResource(CoreR.string.action_save), { viewModel.save(true) }, Modifier.weight(1f))
            }
        }) { padding ->
            ScreenColumn(padding) {
                ScoreSlider(stringResource(R.string.help_tension), state.after, viewModel::setAfter, 0..10)
                SecondaryText(stringResource(R.string.help_scale_hint))
            }
        }
    }
}

/** Личная статистика видна после трёх применений с обеими оценками. */
private const val MIN_RATED = 3

@Composable
private fun TechniqueCard(technique: Technique, stats: TechniqueStats?, onClick: () -> Unit) {
    FlatCard(onClick = onClick) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(technique.title), style = MaterialTheme.typography.titleMedium)
            SecondaryText(stringResource(technique.summary))
            val change = stats?.averageChange
            if (stats != null && change != null && stats.rated >= MIN_RATED) {
                Text(
                    pluralStringResource(R.plurals.stats_total, stats.total, stats.total) + ", " + stringResource(R.string.stats_change, signed(change)),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

private fun signed(change: Double): String {
    val number = String.format(RuDates.locale, "%.1f", abs(change))
    return if (number == "0,0") "0" else if (change < 0) "−$number" else "+$number"
}
