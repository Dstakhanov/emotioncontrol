package ru.emotioncontrol.empathy.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.emotioncontrol.core.AppScope
import ru.emotioncontrol.core.time.AppClock
import ru.emotioncontrol.core.ui.AppScreen
import ru.emotioncontrol.core.ui.FlatCard
import ru.emotioncontrol.core.ui.LinkCard
import ru.emotioncontrol.core.ui.NoteField
import ru.emotioncontrol.core.ui.ScreenColumn
import ru.emotioncontrol.core.ui.SectionTitle
import ru.emotioncontrol.empathy.R
import ru.emotioncontrol.empathy.data.DailyPractice
import ru.emotioncontrol.empathy.data.EmpathyContent
import ru.emotioncontrol.empathy.data.EmpathyRepository
import java.time.LocalDate
import javax.inject.Inject

data class PracticeState(val saved: DailyPractice, val text: String)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class EmpathyHomeViewModel @Inject constructor(
    private val repository: EmpathyRepository,
    private val content: EmpathyContent,
    private val clock: AppClock,
    @param:AppScope private val scope: CoroutineScope,
) : ViewModel() {
    private val day = MutableStateFlow(clock.now().toLocalDate())

    val practice: StateFlow<PracticeState?> = day.flatMapLatest { repository.practice(it) }
        .map { saved -> saved?.let { row -> content.practice(row.practiceId)?.let { PracticeState(row, it.text) } } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** При каждом возвращении на экран: день мог смениться. */
    fun refresh() {
        val today = clock.now().toLocalDate()
        day.value = today
        viewModelScope.launch { repository.ensurePractice(today) }
    }

    fun replace() {
        viewModelScope.launch { repository.replacePractice(day.value) }
    }

    fun setDone(done: Boolean) {
        viewModelScope.launch { repository.setPracticeDone(day.value, done) }
    }

    /** День берётся из показанного задания, чтобы заметка после полуночи не попала в новое. */
    fun setNote(date: String, note: String) {
        scope.launch { repository.setPracticeNote(LocalDate.parse(date), note) }
    }
}

@Composable
fun EmpathyHome(onScenarios: () -> Unit, onConversations: () -> Unit, viewModel: EmpathyHomeViewModel = hiltViewModel()) {
    val practice by viewModel.practice.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    AppScreen(stringResource(R.string.empathy_title)) { padding ->
        ScreenColumn(padding) {
            practice?.let { PracticeCard(it, viewModel) }
            LinkCard(stringResource(R.string.scenarios_title), stringResource(R.string.scenarios_text), onScenarios)
            LinkCard(stringResource(R.string.conversations_title), stringResource(R.string.conversations_text), onConversations)
        }
    }
}

@Composable
private fun PracticeCard(state: PracticeState, viewModel: EmpathyHomeViewModel) {
    val saved = state.saved
    val done = saved.doneAt != null
    FlatCard {
        SectionTitle(stringResource(R.string.practice_title))
        Text(state.text, style = MaterialTheme.typography.titleLarge)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp).toggleable(done, role = Role.Checkbox, onValueChange = viewModel::setDone),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Checkbox(done, null)
                Text(stringResource(R.string.practice_done))
            }
            if (!done && !saved.wasReplaced) TextButton(viewModel::replace) { Text(stringResource(R.string.practice_replace)) }
        }
        key(saved.localDate) {
            var note by rememberSaveable { mutableStateOf(saved.note.orEmpty()) }
            NoteField(note, { note = it; viewModel.setNote(saved.localDate, it) }, stringResource(R.string.practice_note), Modifier.fillMaxWidth(), minLines = 1)
        }
    }
}
