package ru.emotioncontrol.empathy.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.emotioncontrol.core.emotions.Emotion
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.ui.AppScreen
import ru.emotioncontrol.core.ui.BottomButtons
import ru.emotioncontrol.core.ui.ChoiceItem
import ru.emotioncontrol.core.ui.FlatCard
import ru.emotioncontrol.core.ui.PrimaryButton
import ru.emotioncontrol.core.ui.ScreenColumn
import ru.emotioncontrol.core.ui.SecondaryText
import ru.emotioncontrol.core.ui.SectionTitle
import ru.emotioncontrol.empathy.ID
import ru.emotioncontrol.empathy.R
import ru.emotioncontrol.empathy.data.EmpathyContent
import ru.emotioncontrol.empathy.data.EmpathyRepository
import ru.emotioncontrol.empathy.data.Scenario
import ru.emotioncontrol.empathy.data.Topic
import ru.emotioncontrol.empathy.data.orderScenarios
import javax.inject.Inject
import ru.emotioncontrol.core.R as CoreR

@get:StringRes
private val Topic.title: Int
    get() = when (this) {
        Topic.WORK -> R.string.topic_work
        Topic.FAMILY -> R.string.topic_family
        Topic.FRIENDS -> R.string.topic_friends
        Topic.STRANGERS -> R.string.topic_strangers
    }

// --- Список ---

data class ScenarioRow(val scenario: Scenario, val completed: Boolean)

@HiltViewModel
class ScenarioListViewModel @Inject constructor(repository: EmpathyRepository, content: EmpathyContent) : ViewModel() {
    val state: StateFlow<List<ScenarioRow>> = repository.results.map { results ->
        // Результаты идут по времени, поэтому в карте остаётся последнее прохождение.
        val completed = results.associate { it.scenarioId to it.completedAt }
        orderScenarios(content.scenarios, completed).map { ScenarioRow(it, it.id in completed) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@Composable
fun ScenarioListScreen(onBack: () -> Unit, onOpen: (String) -> Unit, viewModel: ScenarioListViewModel = hiltViewModel()) {
    val rows by viewModel.state.collectAsStateWithLifecycle()
    AppScreen(stringResource(R.string.scenarios_title), onBack) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(rows, key = { it.scenario.id }) { (scenario, completed) ->
                FlatCard(onClick = { onOpen(scenario.id) }) {
                    val topic = stringResource(scenario.topic.title)
                    SecondaryText(if (completed) stringResource(R.string.scenario_completed, topic) else topic)
                    Text(scenario.scene, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// --- Одна ситуация ---

data class ScenarioState(
    val scenario: Scenario,
    val emotions: List<Emotion>,
    val step: Int = 0,
    val feelings: Set<String> = emptySet(),
    val feelingsChecked: Boolean = false,
    val need: Int? = null,
    val reply: Int? = null,
)

@HiltViewModel
class ScenarioViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val repository: EmpathyRepository,
    content: EmpathyContent,
    catalog: EmotionCatalog,
) : ViewModel() {
    private val scenario = checkNotNull(content.scenario(checkNotNull(handle[ID])))

    // Порядок справочника, чтобы подходящие варианты не стояли первыми.
    private val _state = MutableStateFlow(
        ScenarioState(scenario, (scenario.feelings.likely + scenario.feelings.other).mapNotNull(catalog::find).sortedBy { it.sortOrder }),
    )
    val state: StateFlow<ScenarioState> = _state

    fun toggleFeeling(code: String) = _state.update { it.copy(feelings = if (code in it.feelings) it.feelings - code else it.feelings + code) }
    fun checkFeelings() = _state.update { it.copy(feelingsChecked = true) }
    fun next() = _state.update { it.copy(step = it.step + 1) }
    fun chooseNeed(index: Int) = _state.update { it.copy(need = it.need ?: index) }

    fun chooseReply(index: Int) {
        val current = _state.value
        val need = current.need ?: return
        if (current.reply != null) return
        _state.update { it.copy(reply = index) }
        viewModelScope.launch { repository.saveResult(scenario, current.feelings, need, index) }
    }
}

@Composable
fun ScenarioScreen(onBack: () -> Unit, viewModel: ScenarioViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scenario = state.scenario
    AppScreen(stringResource(scenario.topic.title), onBack, bottomBar = {
        BottomButtons {
            val fill = Modifier.weight(1f)
            when {
                state.step == 0 && !state.feelingsChecked ->
                    PrimaryButton(stringResource(R.string.scenario_check), viewModel::checkFeelings, fill, enabled = state.feelings.isNotEmpty())
                state.step == 0 -> PrimaryButton(stringResource(CoreR.string.action_next), viewModel::next, fill)
                state.step == 1 -> PrimaryButton(stringResource(CoreR.string.action_next), viewModel::next, fill, enabled = state.need != null)
                else -> PrimaryButton(stringResource(CoreR.string.action_done), onBack, fill, enabled = state.reply != null)
            }
        }
    }) { padding ->
        key(state.step) {
            ScreenColumn(padding) {
                FlatCard { Text(scenario.scene, style = MaterialTheme.typography.bodyLarge) }
                SecondaryText(stringResource(CoreR.string.step_of, state.step + 1, 3))
                when (state.step) {
                    0 -> FeelingsStep(state, viewModel)
                    1 -> NeedsStep(state, viewModel)
                    else -> RepliesStep(state, viewModel)
                }
            }
        }
    }
}

@Composable
private fun FeelingsStep(state: ScenarioState, viewModel: ScenarioViewModel) {
    SectionTitle(stringResource(R.string.scenario_feelings))
    if (!state.feelingsChecked) {
        SecondaryText(stringResource(R.string.scenario_feelings_hint))
        state.emotions.forEach { ChoiceItem(it.title, it.code in state.feelings, { viewModel.toggleFeeling(it.code) }) }
    } else {
        state.emotions.sortedByDescending { it.code in state.scenario.feelings.likely }.forEach {
            Answer(it.title, null, it.code in state.scenario.feelings.likely, R.string.scenario_likely, R.string.scenario_unlikely, it.code in state.feelings)
        }
    }
}

@Composable
private fun NeedsStep(state: ScenarioState, viewModel: ScenarioViewModel) {
    SectionTitle(stringResource(R.string.scenario_needs))
    state.scenario.needs.forEachIndexed { index, need ->
        if (state.need == null) ChoiceItem(need.text, false, { viewModel.chooseNeed(index) })
        else Answer(need.text, null, need.likely, R.string.scenario_likely, R.string.scenario_unlikely, index == state.need)
    }
}

@Composable
private fun RepliesStep(state: ScenarioState, viewModel: ScenarioViewModel) {
    SectionTitle(stringResource(R.string.scenario_replies))
    if (state.reply == null) SecondaryText(stringResource(R.string.scenario_replies_hint))
    state.scenario.replies.forEachIndexed { index, reply ->
        if (state.reply == null) ChoiceItem(reply.text, false, { viewModel.chooseReply(index) })
        else Answer(reply.text, reply.effect, reply.fits, R.string.scenario_fits, R.string.scenario_not_fits, index == state.reply)
    }
    if (state.reply != null) Text(stringResource(R.string.scenario_reminder), style = MaterialTheme.typography.titleMedium)
}

/** Вариант после выбора. Различие передано словами и рамкой, а не красным и зелёным: это не проверка на правильность. */
@Composable
private fun Answer(text: String, effect: String?, good: Boolean, @StringRes yes: Int, @StringRes no: Int, chosen: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        shape = MaterialTheme.shapes.medium,
        color = if (good) scheme.primaryContainer else scheme.surfaceContainerLowest,
        border = if (chosen) BorderStroke(2.dp, scheme.primary) else null,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(text, style = MaterialTheme.typography.bodyLarge)
            if (effect != null) Text(effect, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            val verdict = stringResource(if (good) yes else no)
            Text(
                if (chosen) "${stringResource(R.string.scenario_your_choice)} · $verdict" else verdict,
                style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant,
            )
        }
    }
}
