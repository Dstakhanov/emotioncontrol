package ru.emotioncontrol.core.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ru.emotioncontrol.core.R
import ru.emotioncontrol.core.emotions.EmotionGroup

val EmotionGroup.color: Color get() = Color(background)
val EmotionGroup.contentColor: Color get() = Color(content)

@Composable
fun AppIcon(@DrawableRes id: Int, description: String?, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurface) {
    Icon(painterResource(id), description, modifier, tint)
}

/** Значок группы в цветном кружке. Рядом обязательно должен быть текст, поэтому сам значок для TalkBack не описан. */
@Composable
fun GroupBadge(group: EmotionGroup, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).background(group.color, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(group.icon), null, Modifier.size(size * 0.64f), group.contentColor)
    }
}

/** Экран с заголовком; кнопка «Назад» показывается, если передан [onBack]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScreen(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onBack) { AppIcon(R.drawable.ic_back, stringResource(R.string.action_back)) }
                    }
                },
                actions = actions,
            )
        },
        bottomBar = bottomBar,
        snackbarHost = snackbarHost,
        content = content,
    )
}

/** Прокручиваемая колонка с обычными отступами экрана. */
@Composable
fun ScreenColumn(padding: PaddingValues, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

/** Плоская карточка без тени. */
@Composable
fun FlatCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val body: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
    val shape = MaterialTheme.shapes.large
    val color = MaterialTheme.colorScheme.surfaceContainerLow
    if (onClick != null) Surface(onClick, modifier.fillMaxWidth(), shape = shape, color = color, content = body)
    else Surface(modifier.fillMaxWidth(), shape = shape, color = color, content = body)
}

/** Карточка-ссылка: заголовок и пояснение. */
@Composable
fun LinkCard(title: String, text: String? = null, onClick: () -> Unit) {
    FlatCard(onClick = onClick) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
fun SecondaryText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun NoteField(value: String, onChange: (String) -> Unit, label: String?, modifier: Modifier = Modifier, minLines: Int = 3) {
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth(),
        label = label?.let { { Text(it) } },
        minLines = minLines,
        shape = MaterialTheme.shapes.medium,
    )
}

/** Вариант ответа: переключаемая плашка. Подходит и для одиночного, и для множественного выбора. */
@Composable
fun ChoiceItem(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, supporting: String? = null, enabled: Boolean = true) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) scheme.primaryContainer else scheme.surfaceContainerLow,
        border = BorderStroke(1.dp, if (selected) scheme.primary else scheme.outlineVariant),
    ) {
        Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(text, style = MaterialTheme.typography.bodyLarge)
                if (supporting != null) SecondaryText(supporting)
            }
            if (selected) AppIcon(R.drawable.ic_check, null, Modifier.padding(start = 8.dp).size(20.dp))
        }
    }
}

/** Ряд чисел с выбором одного. Используется для силы эмоции. */
@Composable
fun IntensitySelector(value: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (level in 1..3) {
            val selected = level == value
            val label = stringResource(R.string.intensity_label, level)
            Box(
                Modifier
                    .size(48.dp)
                    .background(if (selected) scheme.primary else scheme.surfaceContainerHighest, MaterialTheme.shapes.small)
                    .selectable(selected, role = Role.RadioButton) { onChange(level) }
                    .semantics { contentDescription = label },
                contentAlignment = Alignment.Center,
            ) {
                Text("$level", color = if (selected) scheme.onPrimary else scheme.onSurface, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** Точки силы: ●●○. Для TalkBack читается текстом. */
@Composable
fun IntensityDots(value: Int, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.intensity_label, value)
    val scheme = MaterialTheme.colorScheme
    Row(modifier.semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(3) { Box(Modifier.size(7.dp).background(if (it < value) scheme.onSurfaceVariant else scheme.outlineVariant, CircleShape)) }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton({ onDismiss(); onConfirm() }) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.action_cancel)) } },
        title = { Text(title) },
        text = { Text(text) },
    )
}

@Composable
fun DeleteDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) = ConfirmDialog(
    stringResource(R.string.delete_confirm_title), stringResource(R.string.delete_confirm_text),
    stringResource(R.string.action_delete), onConfirm, onDismiss,
)
