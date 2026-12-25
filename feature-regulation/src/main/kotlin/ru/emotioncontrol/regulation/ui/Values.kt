package ru.emotioncontrol.regulation.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.emotioncontrol.core.AppScope
import ru.emotioncontrol.core.time.AppClock
import ru.emotioncontrol.core.time.RuDates
import ru.emotioncontrol.core.ui.AppIcon
import ru.emotioncontrol.core.ui.AppScreen
import ru.emotioncontrol.core.ui.ConfirmDialog
import ru.emotioncontrol.core.ui.DateDialog
import ru.emotioncontrol.core.ui.FlatCard
import ru.emotioncontrol.core.ui.NoteField
import ru.emotioncontrol.core.ui.ScoreSlider
import ru.emotioncontrol.core.ui.ScreenColumn
import ru.emotioncontrol.core.ui.SecondaryButton
import ru.emotioncontrol.core.ui.SecondaryText
import ru.emotioncontrol.core.ui.SectionTitle
import ru.emotioncontrol.regulation.ID
import ru.emotioncontrol.regulation.R
import ru.emotioncontrol.regulation.data.PersonalValue
import ru.emotioncontrol.regulation.data.RegulationDao
import ru.emotioncontrol.regulation.data.RegulationRepository
import ru.emotioncontrol.regulation.data.ValueReview
import ru.emotioncontrol.regulation.data.ValueStep
import ru.emotioncontrol.regulation.data.toDate
import java.time.LocalDate
import javax.inject.Inject
import ru.emotioncontrol.core.R as CoreR

// --- Список ценностей ---

@HiltViewModel
class ValuesViewModel @Inject constructor(private val repository: RegulationRepository) : ViewModel() {
    val state: StateFlow<List<PersonalValue>?> = repository.values.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun activate(id: String?, title: String) {
        if (title.isNotBlank()) viewModelScope.launch { repository.activateValue(id, title.trim()) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ValuesScreen(onBack: () -> Unit, onOpen: (String) -> Unit, viewModel: ValuesViewModel = hiltViewModel()) {
    val values = viewModel.state.collectAsStateWithLifecycle().value ?: return
    val (active, inactive) = values.partition { it.isActive }
    val full = active.size >= RegulationDao.MAX_ACTIVE_VALUES
    val presets = stringArrayResource(R.array.preset_value_codes).zip(stringArrayResource(R.array.preset_value_titles))
    var custom by rememberSaveable { mutableStateOf("") }

    AppScreen(stringResource(R.string.values_title), onBack) { padding ->
        ScreenColumn(padding) {
            if (active.isEmpty()) SecondaryText(stringResource(R.string.values_none)) else SectionTitle(stringResource(R.string.values_active))
            active.forEach { value ->
                FlatCard(onClick = { onOpen(value.id) }) {
                    Text(value.title, style = MaterialTheme.typography.titleMedium)
                    SecondaryText(value.meaning.ifBlank { stringResource(R.string.value_meaning) }.lines().first())
                }
            }
            if (full) SecondaryText(stringResource(R.string.values_full))
            if (inactive.isNotEmpty()) {
                SectionTitle(stringResource(R.string.values_earlier))
                Chips(inactive.map { it.id to it.title }, !full, viewModel::activate)
            }
            val known = values.map { it.id }.toSet()
            SectionTitle(stringResource(R.string.values_choose))
            Chips(presets.filter { it.first !in known }, !full, viewModel::activate)
            OutlinedTextField(
                custom, { custom = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.values_custom)) },
                singleLine = true, shape = MaterialTheme.shapes.medium, enabled = !full,
            )
            SecondaryButton(stringResource(R.string.values_add), { viewModel.activate(null, custom); custom = "" }, enabled = !full && custom.isNotBlank())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(items: List<Pair<String, String>>, enabled: Boolean, onPick: (String, String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (id, title) -> SuggestionChip({ onPick(id, title) }, { Text(title) }, enabled = enabled) }
    }
}

// --- Одна ценность ---

data class ValueState(
    val today: LocalDate,
    val value: PersonalValue? = null,
    val reviews: List<ValueReview> = emptyList(),
    val steps: List<ValueStep> = emptyList(),
    val loaded: Boolean = false,
)

@HiltViewModel
class ValueViewModel @Inject constructor(
    handle: SavedStateHandle,
    private val repository: RegulationRepository,
    private val clock: AppClock,
    @param:AppScope private val scope: CoroutineScope,
) : ViewModel() {
    private val id: String = checkNotNull(handle[ID])

    val state: StateFlow<ValueState> = combine(repository.values, repository.reviews(id), repository.steps(id)) { values, reviews, steps ->
        ValueState(clock.now().toLocalDate(), values.find { it.id == id }, reviews, steps, loaded = true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ValueState(clock.now().toLocalDate()))

    fun setMeaning(text: String) {
        scope.launch { repository.setMeaning(id, text) }
    }

    fun review(importance: Int, lived: Int) = launch { repository.saveReview(id, importance, lived) }
    fun addStep(title: String, due: LocalDate?) = launch { repository.addStep(id, title, due) }
    fun setDone(step: ValueStep, done: Boolean) = launch { repository.setStepDone(step, done) }
    fun deleteStep(step: ValueStep) = launch { repository.deleteStep(step.id) }

    fun remove(then: () -> Unit) = launch {
        repository.removeValue(id)
        then()
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}

@Composable
fun ValueScreen(onBack: () -> Unit, viewModel: ValueViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val value = state.value ?: return
    var confirm by rememberSaveable { mutableStateOf(false) }

    AppScreen(value.title, onBack) { padding ->
        ScreenColumn(padding) {
            // Текст поля живёт на экране: ответ базы не должен сбивать курсор при быстром вводе.
            var meaning by rememberSaveable { mutableStateOf(value.meaning) }
            NoteField(meaning, { meaning = it; viewModel.setMeaning(it) }, stringResource(R.string.value_meaning))
            ReviewCard(state, viewModel::review)
            StepsCard(state, viewModel)
            TextButton({ confirm = true }) { Text(stringResource(R.string.value_remove)) }
        }
    }
    if (confirm) {
        ConfirmDialog(
            stringResource(R.string.value_remove_title, value.title), stringResource(R.string.value_remove_text), stringResource(R.string.value_remove),
            { viewModel.remove(onBack) }, { confirm = false },
        )
    }
}

@Composable
private fun ReviewCard(state: ValueState, onSave: (Int, Int) -> Unit) {
    val last = state.reviews.lastOrNull()
    var importance by rememberSaveable { mutableIntStateOf(last?.importance ?: 5) }
    var lived by rememberSaveable { mutableIntStateOf(last?.lived ?: 5) }
    FlatCard {
        SectionTitle(stringResource(R.string.value_review))
        SecondaryText(stringResource(R.string.value_review_note))
        ScoreSlider(stringResource(R.string.value_importance), importance, { importance = it }, 1..10)
        ScoreSlider(stringResource(R.string.value_lived), lived, { lived = it }, 1..10)
        SecondaryButton(stringResource(R.string.value_review_save), { onSave(importance, lived) })
        if (last != null) {
            Text(stringResource(R.string.value_last_review, RuDates.day(last.localDate.toDate())), style = MaterialTheme.typography.titleSmall)
            ScoreBar(stringResource(R.string.value_importance), last.importance)
            ScoreBar(stringResource(R.string.value_lived), last.lived)
        }
        if (state.reviews.size > 1) History(state.reviews.takeLast(12))
    }
}

@Composable
private fun ScoreBar(label: String, score: Int) {
    val description = stringResource(R.string.value_score, label, score)
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.clearAndSetSemantics { contentDescription = description }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            SecondaryText(label, Modifier.weight(1f))
            SecondaryText("$score")
        }
        Box(Modifier.fillMaxWidth().height(10.dp).background(scheme.surfaceContainerHighest, MaterialTheme.shapes.extraSmall)) {
            Box(Modifier.fillMaxWidth(score / 10f).fillMaxHeight().background(scheme.secondary, MaterialTheme.shapes.extraSmall))
        }
    }
}

/** История второй оценки: столбик на неделю. */
@Composable
private fun History(reviews: List<ValueReview>) {
    val title = stringResource(R.string.value_history)
    val description = title + ": " + reviews.joinToString { "${RuDates.day(it.localDate.toDate())} ${it.lived}" }
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.clearAndSetSemantics { contentDescription = description }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SecondaryText(title)
        Row(Modifier.height(72.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            reviews.forEach {
                Box(Modifier.weight(1f, fill = false).widthIn(max = 24.dp).fillMaxWidth().fillMaxHeight(it.lived / 10f).background(scheme.secondary, MaterialTheme.shapes.extraSmall))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(RuDates.day(reviews.first().localDate.toDate()), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            Text(RuDates.day(reviews.last().localDate.toDate()), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepsCard(state: ValueState, viewModel: ValueViewModel) {
    var title by rememberSaveable { mutableStateOf("") }
    var due by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var picking by remember { mutableStateOf(false) }
    FlatCard {
        SectionTitle(stringResource(R.string.value_steps))
        state.steps.forEach { step ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = 48.dp).toggleable(step.doneAt != null, role = Role.Checkbox) { viewModel.setDone(step, it) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Checkbox(step.doneAt != null, null)
                    Column {
                        Text(step.title, textDecoration = if (step.doneAt != null) TextDecoration.LineThrough else null, overflow = TextOverflow.Ellipsis)
                        step.dueDate?.let { SecondaryText(RuDates.dayYear(it.toDate())) }
                    }
                }
                IconButton({ viewModel.deleteStep(step) }) {
                    AppIcon(CoreR.drawable.ic_close, stringResource(R.string.value_step_delete, step.title), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        NoteField(title, { title = it }, stringResource(R.string.value_step_new), minLines = 1)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val date = due
            TextButton({ picking = true }) { Text(if (date == null) stringResource(R.string.value_step_add_date) else stringResource(R.string.value_step_date, RuDates.dayYear(date))) }
            if (date != null) TextButton({ due = null }) { Text(stringResource(R.string.value_step_clear_date)) }
        }
        SecondaryButton(stringResource(R.string.values_add), { viewModel.addStep(title, due); title = ""; due = null }, enabled = title.isNotBlank())
    }
    if (picking) DateDialog(due ?: state.today, { picking = false }, { due = it })
}
