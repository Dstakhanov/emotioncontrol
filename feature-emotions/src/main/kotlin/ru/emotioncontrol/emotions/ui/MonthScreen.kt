package ru.emotioncontrol.emotions.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withTimeoutOrNull
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.emotions.EmotionGroup
import ru.emotioncontrol.core.time.RuDates
import ru.emotioncontrol.core.ui.AppIcon
import ru.emotioncontrol.core.ui.AppScreen
import ru.emotioncontrol.core.ui.FlatCard
import ru.emotioncontrol.core.ui.GroupBadge
import ru.emotioncontrol.core.ui.IntensityDots
import ru.emotioncontrol.core.ui.SecondaryText
import ru.emotioncontrol.core.ui.SectionTitle
import ru.emotioncontrol.emotions.R
import ru.emotioncontrol.emotions.data.Entry
import kotlin.math.abs
import ru.emotioncontrol.core.R as CoreR

private const val UNDO_MS = 5_000L

/** [openEditor]: сигналы открыть панель записи извне, например из напоминания. */
@Composable
fun MonthScreen(
    onOpenSettings: () -> Unit,
    openEditor: Flow<Unit>,
    viewModel: MonthViewModel = hiltViewModel(),
    editor: EntryEditorViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val editorState by editor.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val deletedText = stringResource(R.string.entry_deleted)
    val undoText = stringResource(R.string.undo)

    LifecycleResumeEffect(Unit) {
        viewModel.refreshToday()
        onPauseOrDispose { }
    }
    LaunchedEffect(openEditor) { openEditor.collect { editor.openNew() } }
    LaunchedEffect(Unit) {
        editor.deleted.collect { entry ->
            val result = withTimeoutOrNull(UNDO_MS) { snackbar.showSnackbar(deletedText, undoText, duration = SnackbarDuration.Indefinite) }
            if (result == SnackbarResult.ActionPerformed) editor.restore(entry)
        }
    }

    AppScreen(
        title = RuDates.month(state.month),
        actions = {
            IconButton({ viewModel.changeMonth(-1) }) { AppIcon(CoreR.drawable.ic_chevron_left, stringResource(R.string.month_previous)) }
            IconButton({ viewModel.changeMonth(1) }, enabled = state.canGoForward) {
                val scheme = MaterialTheme.colorScheme
                AppIcon(CoreR.drawable.ic_chevron_right, stringResource(R.string.month_next), tint = if (state.canGoForward) scheme.onSurface else scheme.outlineVariant)
            }
            IconButton(onOpenSettings) { AppIcon(CoreR.drawable.ic_settings, stringResource(R.string.open_settings)) }
        },
        bottomBar = {
            Button(editor::openNew, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 52.dp), shape = MaterialTheme.shapes.large) {
                Text(stringResource(R.string.add_entry), style = MaterialTheme.typography.titleMedium)
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Legend()
            Column(
                Modifier.pointerInput(Unit) {
                    var drag = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { drag = 0f },
                        onDragEnd = { if (abs(drag) > 56.dp.toPx()) viewModel.changeMonth(if (drag > 0) -1 else 1) },
                    ) { _, amount -> drag += amount }
                },
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MonthChart(state, viewModel::select)
                MonthCalendar(state, viewModel::select)
            }
            DayCard(state, viewModel.catalog, editor::openExisting, Modifier.padding(bottom = 12.dp))
        }
    }

    editorState?.let { EntryEditorSheet(it, viewModel.catalog, editor) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend() {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EmotionGroup.entries.forEach {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                GroupBadge(it, size = 20.dp)
                Text(stringResource(it.title), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun DayCard(state: MonthState, catalog: EmotionCatalog, onOpen: (Entry) -> Unit, modifier: Modifier) {
    FlatCard(modifier) {
        SectionTitle(RuDates.day(state.selected))
        if (state.dayEntries.isEmpty()) SecondaryText(stringResource(R.string.day_empty))
        state.dayEntries.forEachIndexed { index, entry ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            EntryRow(entry, catalog) { onOpen(entry) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntryRow(entry: Entry, catalog: EmotionCatalog, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.entry_edit_action), role = Role.Button, onClick = onClick).heightIn(min = 48.dp).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(RuDates.time(entry.entry.localDateTime.toLocalTime()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                entry.emotions.mapNotNull { row -> catalog.find(row.code)?.let { it to row.intensity } }.sortedBy { it.first.sortOrder }.forEach { (emotion, intensity) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        GroupBadge(emotion.group, size = 20.dp)
                        Text(emotion.title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyLarge)
                        IntensityDots(intensity)
                    }
                }
            }
            entry.entry.note?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
