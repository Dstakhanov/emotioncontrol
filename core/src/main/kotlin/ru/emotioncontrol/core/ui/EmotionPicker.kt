package ru.emotioncontrol.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.BorderStroke
import ru.emotioncontrol.core.R
import ru.emotioncontrol.core.emotions.Emotion
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.emotions.EmotionGroup

/** Выбор эмоций из справочника: группы, поиск, частые и все эмоции группы по семействам. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmotionPicker(
    catalog: EmotionCatalog,
    selected: Set<String>,
    onToggle: (Emotion) -> Unit,
    modifier: Modifier = Modifier,
    frequent: (EmotionGroup) -> List<Emotion> = { catalog.starters(it) },
) {
    var group by rememberSaveable { mutableStateOf<EmotionGroup?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf(false) }
    val found = remember(query, catalog.active) { catalog.search(query) }

    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "groups") { GroupButtons(group) { group = it; query = "" } }
        item(key = "search") {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.picker_search)) },
                leadingIcon = { AppIcon(R.drawable.ic_search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton({ query = "" }) { AppIcon(R.drawable.ic_close, stringResource(R.string.picker_clear_search)) }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
            )
        }
        item(key = "new") {
            TextButton({ creating = true }) {
                AppIcon(R.drawable.ic_add, null, Modifier.size(20.dp))
                Text(stringResource(R.string.picker_new), Modifier.padding(start = 8.dp))
            }
        }
        val current = group
        if (query.isNotBlank()) {
            if (found.isEmpty()) item { SecondaryText(stringResource(R.string.picker_nothing_found), Modifier.padding(8.dp)) }
            items(found, key = { "found-${it.code}" }) { EmotionRow(it, it.code in selected) { onToggle(it) } }
        } else if (current == null) {
            item { SecondaryText(stringResource(R.string.picker_choose_group), Modifier.padding(8.dp)) }
        } else {
            item(key = "frequent-$current") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionTitle(stringResource(R.string.picker_frequent))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        frequent(current).forEach { EmotionChip(it, it.code in selected) { onToggle(it) } }
                    }
                }
            }
            catalog.familiesOf(current).forEach { family ->
                item(key = "family-${family.code}") { SectionTitle(family.title, Modifier.padding(top = 8.dp)) }
                items(catalog.ofFamily(family.code), key = { it.code }) { EmotionRow(it, it.code in selected) { onToggle(it) } }
            }
        }
    }

    if (creating) {
        NewEmotionDialog(catalog, group, query, onDismiss = { creating = false }) { emotion ->
            creating = false
            // Показываем группу эмоции, чтобы было видно, куда она попала и что уже отмечена.
            group = emotion.group
            query = ""
            if (emotion.code !in selected) onToggle(emotion)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GroupButtons(
    selected: EmotionGroup?,
    // При крупном шрифте четыре кнопки в ряд не помещаются.
    perRow: Int = if (LocalDensity.current.fontScale > 1.15f) 2 else 4,
    enabled: Boolean = true,
    onSelect: (EmotionGroup) -> Unit,
) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = perRow,
    ) {
        EmotionGroup.entries.forEach { group ->
            Surface(
                selected = group == selected,
                onClick = { onSelect(group) },
                enabled = enabled,
                modifier = Modifier.weight(1f).heightIn(min = 72.dp),
                shape = MaterialTheme.shapes.medium,
                color = group.color,
                contentColor = group.contentColor,
                border = if (group == selected) BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else null,
            ) {
                Column(Modifier.padding(horizontal = 2.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    AppIcon(group.icon, null, Modifier.size(26.dp), group.contentColor)
                    Text(stringResource(group.shortTitle), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun EmotionChip(emotion: Emotion, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected, onClick,
        label = { Text(emotion.title, Modifier.padding(vertical = 8.dp)) },
        leadingIcon = { AppIcon(if (selected) R.drawable.ic_check else emotion.group.icon, null, Modifier.size(18.dp), if (selected) emotion.group.contentColor else MaterialTheme.colorScheme.onSurfaceVariant) },
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = emotion.group.color, selectedLabelColor = emotion.group.contentColor),
    )
}

@Composable
private fun EmotionRow(emotion: Emotion, selected: Boolean, onClick: () -> Unit) =
    ChoiceItem(emotion.title, selected, onClick, supporting = emotion.hint.ifEmpty { null })
