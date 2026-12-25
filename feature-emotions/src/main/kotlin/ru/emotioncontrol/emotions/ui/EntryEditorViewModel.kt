package ru.emotioncontrol.emotions.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.emotioncontrol.core.emotions.Emotion
import ru.emotioncontrol.core.time.AppClock
import ru.emotioncontrol.emotions.data.Entry
import ru.emotioncontrol.emotions.data.EntryRepository
import ru.emotioncontrol.emotions.data.EntrySource
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import javax.inject.Inject

data class EditorState(
    /** null у новой записи. */
    val id: String? = null,
    /** Код эмоции → сила. */
    val emotions: Map<String, Int> = emptyMap(),
    val note: String = "",
    val today: LocalDate,
    /** null: время не выбирали. Для новой записи это «сейчас», для старой «без изменений». */
    val date: LocalDate? = null,
    val time: LocalTime? = null,
    /** Время, показанное в форме, пока другое не выбрано. */
    val original: LocalDateTime,
    val isFuture: Boolean = false,
    val showDetails: Boolean = false,
    /** Частота эмоций, по ней строится список «Частые». */
    val counts: Map<String, Int> = emptyMap(),
    val saving: Boolean = false,
) {
    val at: LocalDateTime?
        get() = if (date == null && time == null) null else LocalDateTime.of(date ?: original.toLocalDate(), time ?: original.toLocalTime())
    val shown: LocalDateTime get() = at ?: original
    val canSave: Boolean get() = emotions.isNotEmpty() && !isFuture && !saving
}

@HiltViewModel
class EntryEditorViewModel @Inject constructor(private val repository: EntryRepository, private val clock: AppClock) : ViewModel() {
    private val _state = MutableStateFlow<EditorState?>(null)
    /** null: панель закрыта. */
    val state: StateFlow<EditorState?> = _state

    private val _deleted = Channel<Entry>(Channel.BUFFERED)
    val deleted = _deleted.receiveAsFlow()

    fun openNew() {
        if (_state.value != null) return
        val now = clock.now()
        open(EditorState(today = now.toLocalDate(), original = now.toLocalDateTime()))
    }

    fun openExisting(entry: Entry) = open(
        EditorState(
            id = entry.entry.id,
            emotions = entry.emotions.associate { it.code to it.intensity },
            note = entry.entry.note.orEmpty(),
            today = clock.now().toLocalDate(),
            original = entry.entry.localDateTime,
            showDetails = true,
        ),
    )

    private fun open(state: EditorState) {
        _state.value = state
        viewModelScope.launch {
            val counts = repository.observeRecentCounts().first()
            _state.update { it?.copy(counts = counts) }
        }
    }

    fun close() = _state.update { null }

    fun toggle(emotion: Emotion) = edit {
        it.copy(emotions = if (emotion.code in it.emotions) it.emotions - emotion.code else it.emotions + (emotion.code to DEFAULT_INTENSITY))
    }

    fun setIntensity(code: String, intensity: Int) = edit { it.copy(emotions = it.emotions + (code to intensity)) }

    fun setNote(note: String) = edit { it.copy(note = note) }

    fun setDate(date: LocalDate) = edit { checkFuture(it.copy(date = date)) }

    fun setTime(time: LocalTime) = edit { checkFuture(it.copy(time = time)) }

    fun showDetails(show: Boolean) = edit { it.copy(showDetails = show) }

    fun save() {
        val current = _state.value?.takeIf { it.canSave } ?: return
        edit { it.copy(saving = true) }
        viewModelScope.launch {
            if (current.id == null) repository.add(current.emotions, EntrySource.APP, current.note, current.at)
            else repository.update(current.id, current.emotions, current.note, current.at)
            close()
        }
    }

    fun delete() {
        val id = _state.value?.id ?: return
        close()
        viewModelScope.launch { repository.delete(id)?.let { _deleted.send(it) } }
    }

    fun restore(entry: Entry) {
        viewModelScope.launch { repository.restore(entry) }
    }

    private fun checkFuture(state: EditorState) = state.copy(isFuture = state.at?.isAfter(clock.now().toLocalDateTime()) == true)

    private fun edit(change: (EditorState) -> EditorState) = _state.update { it?.let(change) }

    companion object {
        const val DEFAULT_INTENSITY = 2
    }
}
