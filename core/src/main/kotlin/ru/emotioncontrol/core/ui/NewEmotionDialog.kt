package ru.emotioncontrol.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import ru.emotioncontrol.core.R
import ru.emotioncontrol.core.emotions.Emotion
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.emotions.EmotionGroup
import java.io.IOException

/** Карточка новой эмоции: группа и название. Если такая эмоция уже есть, предлагает выбрать её. */
@Composable
fun NewEmotionDialog(catalog: EmotionCatalog, initialGroup: EmotionGroup?, initialName: String, onDismiss: () -> Unit, onReady: (Emotion) -> Unit) {
    var group by rememberSaveable { mutableStateOf(initialGroup) }
    var name by rememberSaveable { mutableStateOf(initialName.trim().take(EmotionCatalog.MAX_TITLE_LENGTH)) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val existing = catalog.findByTitle(name)

    fun confirm() {
        if (existing != null) return onReady(existing)
        val chosen = group ?: return
        saving = true
        scope.launch {
            try {
                onReady(catalog.add(name, chosen))
            } catch (e: IOException) {
                failed = true
                saving = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        // Своя ширина: стандартная узкая, и названия групп крупным шрифтом в ней тесны.
        modifier = Modifier.padding(horizontal = 20.dp).fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(stringResource(R.string.picker_new)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryText(stringResource(R.string.new_emotion_group))
                GroupButtons(existing?.group ?: group, perRow = if (LocalDensity.current.fontScale > 1.5f) 1 else 2, enabled = existing == null) { group = it }
                OutlinedTextField(
                    name, { name = it.take(EmotionCatalog.MAX_TITLE_LENGTH); failed = false }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.new_emotion_name)) },
                    supportingText = { Text(stringResource(R.string.new_emotion_counter, name.length, EmotionCatalog.MAX_TITLE_LENGTH)) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                )
                if (existing != null) SecondaryText(stringResource(R.string.new_emotion_exists, existing.title, stringResource(existing.group.title)))
                if (failed) Text(stringResource(R.string.new_emotion_failed), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(::confirm, enabled = !saving && (existing != null || group != null && name.isNotBlank())) {
                Text(stringResource(if (existing != null) R.string.action_choose else R.string.new_emotion_add))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
