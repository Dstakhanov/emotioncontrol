package ru.emotioncontrol.empathy.ui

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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.emotioncontrol.core.AppScope
import ru.emotioncontrol.core.time.RuDates
import ru.emotioncontrol.core.ui.AppIcon
import ru.emotioncontrol.core.ui.AppScreen
import ru.emotioncontrol.core.ui.BottomButtons
import ru.emotioncontrol.core.ui.ChoiceItem
import ru.emotioncontrol.core.ui.DeleteDialog
import ru.emotioncontrol.core.ui.FlatCard
import ru.emotioncontrol.core.ui.NoteField
import ru.emotioncontrol.core.ui.PrimaryButton
import ru.emotioncontrol.core.ui.ScreenColumn
import ru.emotioncontrol.core.ui.SecondaryText
import ru.emotioncontrol.core.ui.StepForm
import ru.emotioncontrol.empathy.ID
import ru.emotioncontrol.empathy.R
import ru.emotioncontrol.empathy.data.Conversation
import ru.emotioncontrol.empathy.data.EmpathyRepository
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import ru.emotioncontrol.core.R as CoreR

private fun Conversation.date() = RuDates.dayYear(LocalDate.parse(localDate))

// --- Список ---

@HiltViewModel
class ConversationListViewModel @Inject constructor(repository: EmpathyRepository) : ViewModel() {
    val state: StateFlow<List<Conversation>?> = repository.conversations.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun ConversationListScreen(onBack: () -> Unit, onNew: () -> Unit, onOpen: (String) -> Unit, viewModel: ConversationListViewModel = hiltViewModel()) {
    val list by viewModel.state.collectAsStateWithLifecycle()
    AppScreen(stringResource(R.string.conversations_title), onBack, bottomBar = {
        BottomButtons { PrimaryButton(stringResource(R.string.conversation_new), onNew, Modifier.weight(1f)) }
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (list?.isEmpty() == true) item { SecondaryText(stringResource(R.string.conversations_empty)) }
            items(list.orEmpty(), key = { it.id }) { item ->
                FlatCard(onClick = { onOpen(item.id) }) {
                    SecondaryText(listOf(item.date(), item.person).filter { it.isNotBlank() }.joinToString(" · "))
                    val title = listOf(item.said, item.felt, item.needed, item.myReply, item.betterReply).firstOrNull { it.isNotBlank() }
                    Text(title ?: stringResource(R.string.conversation_untitled), maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// --- Просмотр ---

@HiltViewModel
class ConversationViewViewModel @Inject constructor(handle: SavedStateHandle, private val repository: EmpathyRepository) : ViewModel() {
    private val id: String = checkNotNull(handle[ID])

    val state: StateFlow<Conversation?> = repository.conversations.map { list -> list.find { it.id == id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun delete(then: () -> Unit) {
        viewModelScope.launch {
            repository.deleteConversation(id)
            then()
        }
    }
}

@Composable
fun ConversationViewScreen(onBack: () -> Unit, onEdit: (String) -> Unit, viewModel: ConversationViewViewModel = hiltViewModel()) {
    val item = viewModel.state.collectAsStateWithLifecycle().value
    var confirm by rememberSaveable { mutableStateOf(false) }
    AppScreen(
        item?.date().orEmpty(), onBack,
        actions = { IconButton({ confirm = true }) { AppIcon(CoreR.drawable.ic_delete, stringResource(CoreR.string.action_delete)) } },
        bottomBar = { BottomButtons { PrimaryButton(stringResource(R.string.conversation_edit), { item?.let { onEdit(it.id) } }, Modifier.weight(1f)) } },
    ) { padding ->
        ScreenColumn(padding) {
            if (item != null) {
                val checked = stringResource(if (item.wasChecked) R.string.conversation_checked else R.string.conversation_not_checked)
                val answers = listOf(item.person, item.said, item.felt, item.needed, item.myReply, item.betterReply, checked)
                stringArrayResource(R.array.conversation_questions).zip(answers).filter { it.second.isNotBlank() }.forEach { (question, answer) ->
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

data class ConversationEditState(val item: Conversation, val step: Int)

private const val STEPS = 7

@HiltViewModel
class ConversationEditViewModel @Inject constructor(
    private val handle: SavedStateHandle,
    private val repository: EmpathyRepository,
    @param:AppScope private val scope: CoroutineScope,
) : ViewModel() {
    private val id: String = handle[ID] ?: UUID.randomUUID().toString().also { handle[ID] = it }
    private val saving = Mutex()

    private val _state = MutableStateFlow<ConversationEditState?>(null)
    val state: StateFlow<ConversationEditState?> = _state

    init {
        viewModelScope.launch {
            _state.value = ConversationEditState(repository.conversation(id) ?: repository.newConversation(id), handle[STEP] ?: 0)
        }
    }

    /** Сохраняет сразу. Работает в области приложения, чтобы не потерять последнее при уходе с экрана. */
    fun edit(change: (Conversation) -> Conversation) {
        _state.update { it?.copy(item = change(it.item)) }
        scope.launch { save() }
    }

    fun go(step: Int) {
        handle[STEP] = step
        _state.update { it?.copy(step = step) }
    }

    fun finish(then: () -> Unit) {
        viewModelScope.launch {
            save()
            then()
        }
    }

    private suspend fun save() = saving.withLock {
        val item = _state.value?.item ?: return@withLock
        if (item != repository.conversation(id) && (!item.isEmpty || repository.conversation(id) != null)) repository.saveConversation(item)
    }

    private companion object {
        const val STEP = "step"
    }
}

@Composable
fun ConversationEditScreen(onExit: () -> Unit, viewModel: ConversationEditViewModel = hiltViewModel()) {
    val state = viewModel.state.collectAsStateWithLifecycle().value ?: return
    val item = state.item
    val texts = listOf(item.person, item.said, item.felt, item.needed, item.myReply, item.betterReply)
    StepForm(
        title = stringResource(R.string.conversations_title),
        step = state.step,
        count = STEPS,
        question = stringArrayResource(R.array.conversation_questions)[state.step],
        hint = if (state.step == 0) stringResource(R.string.conversation_person_hint) else null,
        answered = texts.getOrNull(state.step)?.isNotBlank() ?: true,
        onStep = viewModel::go,
        onExit = onExit,
        onFinish = { viewModel.finish(onExit) },
    ) {
        val text = texts.getOrNull(state.step)
        if (text != null) {
            NoteField(text, { value -> viewModel.edit { it.with(state.step, value) } }, null, minLines = if (state.step == 0) 1 else 4)
        } else {
            ChoiceItem(stringResource(R.string.conversation_checked), item.wasChecked, { viewModel.edit { it.copy(wasChecked = true) } })
            ChoiceItem(stringResource(R.string.conversation_not_checked), !item.wasChecked, { viewModel.edit { it.copy(wasChecked = false) } })
        }
    }
}

private fun Conversation.with(step: Int, value: String) = when (step) {
    0 -> copy(person = value)
    1 -> copy(said = value)
    2 -> copy(felt = value)
    3 -> copy(needed = value)
    4 -> copy(myReply = value)
    else -> copy(betterReply = value)
}
