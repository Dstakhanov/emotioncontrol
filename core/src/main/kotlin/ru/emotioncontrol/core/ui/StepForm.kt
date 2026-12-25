package ru.emotioncontrol.core.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.emotioncontrol.core.R
import kotlin.math.roundToInt

/**
 * Форма «один вопрос на экран». Любой шаг можно пропустить: пока ответа нет ([answered] = false),
 * кнопка называется «Пропустить». [scroll] выключается, если содержимое прокручивается само.
 */
@Composable
fun StepForm(
    title: String,
    step: Int,
    count: Int,
    question: String,
    answered: Boolean,
    onStep: (Int) -> Unit,
    onExit: () -> Unit,
    onFinish: () -> Unit,
    hint: String? = null,
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val back = { if (step > 0) onStep(step - 1) else onExit() }
    BackHandler(onBack = back)
    AppScreen(title, onExit, bottomBar = {
        BottomButtons {
            if (step > 0) SecondaryButton(stringResource(R.string.action_back), back, Modifier.weight(1f))
            val last = step == count - 1
            PrimaryButton(
                stringResource(if (last) R.string.action_done else if (answered) R.string.action_next else R.string.action_skip),
                { if (last) onFinish() else onStep(step + 1) }, Modifier.weight(1f),
            )
        }
    }) { padding ->
        val base = Modifier.fillMaxSize().padding(padding).imePadding()
        Column(
            (if (scroll) base.verticalScroll(rememberScrollState()) else base).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LinearProgressIndicator({ (step + 1f) / count }, Modifier.fillMaxWidth(), drawStopIndicator = {})
            SecondaryText(stringResource(R.string.step_of, step + 1, count))
            Text(question, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            if (hint != null) SecondaryText(hint)
            content()
        }
    }
}

/** Ряд крупных кнопок внизу экрана. */
@Composable
fun BottomButtons(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(onClick, modifier.heightIn(min = 52.dp), enabled, shape = MaterialTheme.shapes.large) { Text(text) }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    OutlinedButton(onClick, modifier.heightIn(min = 52.dp), enabled, shape = MaterialTheme.shapes.large) { Text(text) }
}

/** Оценка целым числом. */
@Composable
fun ScoreSlider(label: String, value: Int, onChange: (Int) -> Unit, range: IntRange, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text("$value", style = MaterialTheme.typography.titleLarge)
        }
        Slider(
            value.toFloat(), { onChange(it.roundToInt()) },
            Modifier.semantics { contentDescription = label },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = range.last - range.first - 1,
        )
    }
}
