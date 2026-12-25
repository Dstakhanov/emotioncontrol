package ru.emotioncontrol.emotions.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.time.RuDates
import ru.emotioncontrol.core.ui.AppIcon
import ru.emotioncontrol.core.ui.EmotionPicker
import ru.emotioncontrol.core.ui.GroupBadge
import ru.emotioncontrol.core.ui.IntensitySelector
import ru.emotioncontrol.core.ui.NoteField
import ru.emotioncontrol.core.ui.SecondaryText
import ru.emotioncontrol.core.ui.SectionTitle
import ru.emotioncontrol.emotions.R
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import ru.emotioncontrol.core.R as CoreR

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryEditorSheet(state: EditorState, catalog: EmotionCatalog, viewModel: EntryEditorViewModel) {
    ModalBottomSheet(
        onDismissRequest = { viewModel.close() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        EntryEditor(state, catalog, viewModel, Modifier.fillMaxHeight(0.95f))
    }
}

@Composable
private fun EntryEditor(state: EditorState, catalog: EmotionCatalog, viewModel: EntryEditorViewModel, modifier: Modifier) {
    Column(modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(
            stringResource(if (state.id != null) R.string.editor_edit else if (state.showDetails) R.string.editor_details_title else R.string.editor_new),
        )
        if (state.showDetails) {
            Details(state, catalog, viewModel, Modifier.weight(1f))
        } else {
            EmotionPicker(catalog, state.emotions.keys, viewModel::toggle, Modifier.weight(1f)) { catalog.frequent(it, state.counts) }
            SecondaryText(
                if (state.emotions.isEmpty()) stringResource(R.string.editor_nothing_selected)
                else stringResource(R.string.editor_selected, state.emotions.size) + ": " + state.emotions.keys.mapNotNull { catalog.find(it)?.title }.joinToString(),
            )
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ viewModel.showDetails(!state.showDetails) }, Modifier.weight(1f).heightIn(min = 52.dp), shape = MaterialTheme.shapes.large) {
                Text(stringResource(if (state.showDetails) R.string.editor_change_emotions else R.string.editor_details))
            }
            Button(viewModel::save, Modifier.weight(1f).heightIn(min = 52.dp), enabled = state.canSave, shape = MaterialTheme.shapes.large) {
                Text(stringResource(CoreR.string.action_save))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Details(state: EditorState, catalog: EmotionCatalog, viewModel: EntryEditorViewModel, modifier: Modifier) {
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }

    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        state.emotions.forEach { (code, intensity) ->
            val emotion = catalog.find(code) ?: return@forEach
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GroupBadge(emotion.group)
                    Text(emotion.title, style = MaterialTheme.typography.bodyLarge)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IntensitySelector(intensity, { viewModel.setIntensity(code, it) })
                    IconButton({ viewModel.toggle(emotion) }) {
                        AppIcon(CoreR.drawable.ic_close, stringResource(R.string.editor_remove_emotion, emotion.title), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        NoteField(state.note, viewModel::setNote, stringResource(R.string.editor_note))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val isNow = state.id == null && state.at == null
            val date = state.shown.toLocalDate()
            OutlinedButton({ pickDate = true }, shape = MaterialTheme.shapes.medium) {
                Text(stringResource(R.string.editor_date, if (date == state.today) stringResource(R.string.editor_today) else RuDates.dayYear(date)))
            }
            OutlinedButton({ pickTime = true }, shape = MaterialTheme.shapes.medium) {
                Text(stringResource(R.string.editor_time, if (isNow) stringResource(R.string.editor_now) else RuDates.time(state.shown.toLocalTime())))
            }
        }
        if (state.isFuture) SecondaryText(stringResource(R.string.editor_future))
        if (state.id != null) TextButton(viewModel::delete) { Text(stringResource(R.string.editor_delete)) }
    }

    if (pickDate) DateDialog(state.shown.toLocalDate(), state.today, { pickDate = false }, viewModel::setDate)
    if (pickTime) TimeDialog(state.shown.toLocalTime(), { pickTime = false }, viewModel::setTime)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateDialog(initial: LocalDate, today: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate) -> Unit) {
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        yearRange = 1900..today.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = !utcDate(utcTimeMillis).isAfter(today)
            override fun isSelectableYear(year: Int) = year <= today.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton({ onDismiss(); picker.selectedDateMillis?.let { onPick(utcDate(it)) } }) { Text(stringResource(CoreR.string.action_choose)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(CoreR.string.action_cancel)) } },
    ) { DatePicker(picker) }
}

private fun utcDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initial: LocalTime, onDismiss: () -> Unit, onPick: (LocalTime) -> Unit) {
    val picker = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton({ onDismiss(); onPick(LocalTime.of(picker.hour, picker.minute)) }) { Text(stringResource(CoreR.string.action_choose)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(CoreR.string.action_cancel)) } },
        text = { TimeInput(picker) },
    )
}
