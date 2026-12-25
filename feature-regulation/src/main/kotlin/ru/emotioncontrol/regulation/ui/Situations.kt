package ru.emotioncontrol.regulation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.emotioncontrol.core.AppScope
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.time.RuDates
import ru.emotioncontrol.core.ui.AppIcon
import ru.emotioncontrol.core.ui.AppScreen
import ru.emotioncontrol.core.ui.BottomButtons
import ru.emotioncontrol.core.ui.ChoiceItem
import ru.emotioncontrol.core.ui.DeleteDialog
import ru.emotioncontrol.core.ui.EmotionPicker
import ru.emotioncontrol.core.ui.FlatCard
import ru.emotioncontrol.core.ui.NoteField
import ru.emotioncontrol.core.ui.PrimaryButton
import ru.emotioncontrol.core.ui.ScreenColumn
import ru.emotioncontrol.core.ui.SecondaryText
import ru.emotioncontrol.core.ui.StepForm
import ru.emotioncontrol.regulation.ID
import ru.emotioncontrol.regulation.R
import ru.emotioncontrol.regulation.data.PersonalValue
import ru.emotioncontrol.regulation.data.RegulationRepository
import ru.emotioncontrol.regulation.data.Situation
import ru.emotioncontrol.regulation.data.SituationWithEmotions
import ru.emotioncontrol.regulation.data.toDate
import java.util.UUID
import javax.inject.Inject
import ru.emotioncontrol.core.R as CoreR

// --- Список ---

@HiltViewModel
class SituationListViewModel @Inject constructor(repository: RegulationRepository) : ViewModel() {
    val state: StateFlow<List<SituationWithEmotions>?> = repository.situations.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun SituationListScreen(
    onBack: () -> Unit,
    onNew: () -> Unit,
    onOpen: (String) -> Unit,
    onEdit: (String) -> Unit,
    viewModel: SituationListViewModel = hiltViewModel(),
) {
    val list by viewModel.state.collectAsStateWithLifecycle()
    AppScreen(stringResource(R.string.situations_title), onBack, bottomBar = {
        BottomButtons { PrimaryButton(stringResource(R.string.situation_new), onNew, Modifier.weight(1f)) }
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (list?.isEmpty() == true) item { SecondaryText(stringResource(R.string.situations_empty)) }
            items(list.orEmpty(), key = { it.situation.id }) { (situation, _) ->
                FlatCard(onClick = { if (situation.isDraft) onEdit(situation.id) else onOpen(situation.id) }) {
                    val date = RuDates.dayYear(situation.localDate.toDate())
                    SecondaryText(if (situation.isDraft) "$date · ${stringResource(R.string.situation_draft)}" else date)
                    val title = listOf(situation.facts, situation.thoughts, situation.action, situation.nextTime).firstOrNull { it.isNotBlank() }
                    Text(title ?: stringResource(R.string.situation_untitled), maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// --- Просмотр ---

data class SituationViewState(val item: SituationWithEmotions? = null, val value: String? = null)

@HiltViewModel
class SituationViewViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val repository: RegulationRepository,
    val catalog: EmotionCatalog,
) : ViewModel() {
    private val id: String = checkNotNull(handle[ID])

    val state: StateFlow<SituationViewState> = combine(repository.situations, repository.values) { list, values ->
        val item = list.find { it.situation.id == id }
        SituationViewState(item, values.find { it.id == item?.situation?.valueId }?.title)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SituationViewState())

    fun delete(then: () -> Unit) {
        viewModelScope.launch {
            repository.deleteSituation(id)
            then()
        }
    }
}

@Composable
fun SituationViewScreen(onBack: () -> Unit, onEdit: (String) -> Unit, viewModel: SituationViewViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf(false) }
    val item = state.item
    AppScreen(
        item?.let { RuDates.dayYear(it.situation.localDate.toDate()) }.orEmpty(), onBack,
        actions = { IconButton({ confirm = true }) { AppIcon(CoreR.drawable.ic_delete, stringResource(CoreR.string.action_delete)) } },
        bottomBar = { BottomButtons { PrimaryButton(stringResource(R.string.situation_edit), { item?.let { onEdit(it.situation.id) } }, Modifier.weight(1f)) } },
    ) { padding ->
        ScreenColumn(padding) {
            if (item != null) {
                val situation = item.situation
                val feelings = item.emotions.mapNotNull { viewModel.catalog.find(it.code) }.sortedBy { it.sortOrder }.joinToString { it.title }
                val answers = listOf(situation.facts, situation.thoughts, feelings, situation.body, situation.action, state.value.orEmpty(), situation.nextTime)
                stringArrayResource(R.array.situation_questions).zip(answers).filter { it.second.isNotBlank() }.forEach { (question, answer) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SecondaryText(question)
                        Text(answer, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
    if (confirm) DeleteDialog({ viewModel.delete(onBack) }, { confirm = false })
}

// --- Пошаговая форма ---

data class SituationEditState(
    val situation: Situation,
    val emotions: Set<String> = emptySet(),
    val step: Int = 0,
    val values: List<PersonalValue> = emptyList(),
)

private const val STEPS = 7

@HiltViewModel
class SituationEditViewModel @Inject constructor(
    private val handle: SavedStateHandle,
    private val repository: RegulationRepository,
    @param:AppScope private val scope: CoroutineScope,
    val catalog: EmotionCatalog,
) : ViewModel() {
    // Новый разбор получает id сразу и хранит его, чтобы после закрытия процесса продолжить тот же черновик.
    private val id: String = handle[ID] ?: UUID.randomUUID().toString().also { handle[ID] = it }
    private val saving = Mutex()

    private val _state = MutableStateFlow<SituationEditState?>(null)
    val state: StateFlow<SituationEditState?> = _state

    init {
        viewModelScope.launch {
            val saved = repository.situation(id)
            val situation = saved?.situation ?: repository.newSituation(id)
            // Выбирать можно из активных ценностей; уже выбранная остаётся в списке, даже если стала неактивной.
            val values = repository.values.first().filter { it.isActive || it.id == situation.valueId }
            _state.value = SituationEditState(situation, saved?.emotions.orEmpty().map { it.code }.toSet(), handle[STEP] ?: 0, values)
        }
    }

    fun edit(change: (Situation) -> Situation) {
        _state.update { it?.copy(situation = change(it.situation)) }
        autosave()
    }

    fun toggleEmotion(code: String) {
        _state.update { it?.copy(emotions = if (code in it.emotions) it.emotions - code else it.emotions + code) }
        autosave()
    }

    fun go(step: Int) {
        handle[STEP] = step
        _state.update { it?.copy(step = step) }
    }

    fun finish(then: () -> Unit) {
        val current = _state.value ?: return
        if (isEmpty(current)) return then()
        _state.update { it?.copy(situation = it.situation.copy(isDraft = false)) }
        viewModelScope.launch {
            save()
            then()
        }
    }

    /** Сохраняет после каждого изменения. Работает в области приложения, чтобы не потерять последнее при уходе с экрана. */
    private fun autosave() {
        scope.launch { save() }
    }

    private suspend fun save() = saving.withLock {
        val current = _state.value ?: return@withLock
        if (!isEmpty(current) || repository.situation(id) != null) repository.saveSituation(current.situation, current.emotions)
    }

    private fun isEmpty(state: SituationEditState) = state.emotions.isEmpty() && state.situation.run {
        valueId == null && listOf(facts, thoughts, body, action, nextTime).all { it.isBlank() }
    }

    private companion object {
        const val STEP = "step"
    }
}

@Composable
fun SituationEditScreen(onExit: () -> Unit, viewModel: SituationEditViewModel = hiltViewModel()) {
    val state = viewModel.state.collectAsStateWithLifecycle().value ?: return
    val situation = state.situation
    val answered = when (state.step) {
        0 -> situation.facts.isNotBlank()
        1 -> situation.thoughts.isNotBlank()
        2 -> state.emotions.isNotEmpty()
        3 -> situation.body.isNotBlank()
        4 -> situation.action.isNotBlank()
        5 -> situation.valueId != null
        else -> true
    }
    StepForm(
        title = stringResource(R.string.situations_title),
        step = state.step,
        count = STEPS,
        question = stringArrayResource(R.array.situation_questions)[state.step],
        hint = if (state.step == 0) stringResource(R.string.situation_facts_hint) else null,
        answered = answered,
        onStep = viewModel::go,
        onExit = onExit,
        onFinish = { viewModel.finish(onExit) },
        scroll = state.step != 2,
    ) {
        when (state.step) {
            0 -> Answer(situation.facts) { text -> viewModel.edit { it.copy(facts = text) } }
            1 -> Answer(situation.thoughts) { text -> viewModel.edit { it.copy(thoughts = text) } }
            2 -> EmotionPicker(viewModel.catalog, state.emotions, { viewModel.toggleEmotion(it.code) }, Modifier.weight(1f))
            3 -> Answer(situation.body) { text -> viewModel.edit { it.copy(body = text) } }
            4 -> Answer(situation.action) { text -> viewModel.edit { it.copy(action = text) } }
            5 -> {
                if (state.values.isEmpty()) SecondaryText(stringResource(R.string.situation_no_values))
                state.values.forEach { value ->
                    val selected = value.id == situation.valueId
                    ChoiceItem(value.title, selected, { viewModel.edit { it.copy(valueId = if (selected) null else value.id) } })
                }
            }
            6 -> Answer(situation.nextTime) { text -> viewModel.edit { it.copy(nextTime = text) } }
        }
    }
}

@Composable
private fun Answer(value: String, onChange: (String) -> Unit) = NoteField(value, onChange, null, minLines = 5)
