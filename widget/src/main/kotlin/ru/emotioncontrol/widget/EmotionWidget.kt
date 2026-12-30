package ru.emotioncontrol.widget

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider as dayNight
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.flow.first
import ru.emotioncontrol.core.emotions.Emotion
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.emotions.EmotionGroup
import ru.emotioncontrol.emotions.data.Entry
import ru.emotioncontrol.emotions.domain.DayStats
import ru.emotioncontrol.emotions.domain.statsByDay
import java.time.LocalDate
import kotlin.math.roundToInt
import ru.emotioncontrol.core.R as CoreR

private const val CHART_DAYS = 14L

class EmotionWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val deps = WidgetEntryPoint.get(context)
        val repository = deps.entries()
        val firstDay = deps.clock().now().toLocalDate()
        val firstCounts = repository.observeRecentCounts().first()
        val firstEntries = repository.observe(firstDay.minusDays(CHART_DAYS - 1), firstDay).first()
        provideContent {
            val prefs = currentState<Preferences>()
            // Ключ меняется при новых записях и в полночь, тогда «сегодня» читается заново.
            val today = remember(prefs[REFRESH_KEY]) { deps.clock().now().toLocalDate() }
            val counts by remember(today) { repository.observeRecentCounts() }.collectAsState(firstCounts)
            val entries by remember(today) { repository.observe(today.minusDays(CHART_DAYS - 1), today) }.collectAsState(firstEntries)
            WidgetContent(prefs.widgetState(), deps.catalog(), counts, entries, today)
        }
    }
}

/** Размеры одной раскладки: отступы уменьшаются вместе с виджетом. */
private class Metrics(size: DpSize) {
    val compact = size.height < 96.dp
    val tight = size.height < 130.dp || size.width < 290.dp
    val padding = if (size.height < 60.dp) 2.dp else if (tight) 4.dp else 8.dp

    /** Половина зазора между кнопками. */
    val cell = if (tight) 1.dp else 2.dp
    val width = size.width - padding * 2
    val height = size.height - padding * 2
    val header = if (compact) 0.dp else if (size.height < 120.dp) 22.dp else (height * 0.27f).coerceIn(28.dp, 48.dp)
    val rowHeight = if (compact) height else (height - header) / 2
}

private val LocalCellPadding = compositionLocalOf { 2.dp }
private val TEXT_PADDING = 1.dp
private val MIN_ICON = 14.dp

@Composable
private fun WidgetContent(state: WidgetState, catalog: EmotionCatalog, counts: Map<String, Int>, entries: List<Entry>, today: LocalDate) {
    val metrics = Metrics(LocalSize.current)
    CompositionLocalProvider(LocalCellPadding provides metrics.cell) {
        Column(GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_shape_background)).padding(metrics.padding)) {
            Screen(state, catalog, counts, entries, today, metrics)
        }
    }
}

@Composable
private fun Screen(state: WidgetState, catalog: EmotionCatalog, counts: Map<String, Int>, entries: List<Entry>, today: LocalDate, metrics: Metrics) {
    val group = state.group
    val saved = state.saved
    when {
        state.screen == WidgetScreen.SAVED && saved != null && catalog.find(saved.code) != null -> Saved(saved, catalog, metrics)
        // Эмоции могло не стать после импорта, тогда экран «Сохранено» показать нечем.
        group == null || state.screen == WidgetScreen.GROUPS || state.screen == WidgetScreen.SAVED -> Groups(entries, catalog, today, metrics)
        metrics.compact -> CompactEmotions(group, WidgetController.page(catalog, group, counts, state.page), metrics)
        state.screen == WidgetScreen.FAMILIES -> {
            Header(group, text(group.title), metrics)
            Grid(paged(catalog.familiesOf(group).map { GridItem(it.title, WidgetAction.OpenFamily(it.code), group.shape) }, state.page), group, metrics)
        }
        state.screen == WidgetScreen.FAMILY && state.family != null -> {
            Header(group, catalog.families.find { it.code == state.family }?.title.orEmpty(), metrics)
            Grid(paged(catalog.ofFamily(state.family).map { it.toItem() }, state.page), group, metrics)
        }
        else -> {
            Header(group, text(group.title), metrics)
            val more = GridItem(text(R.string.widget_more), WidgetAction.ShowFamilies, R.drawable.widget_shape_neutral, neutral = true)
            Grid(catalog.frequent(group, counts).map { it.toItem() } + more, group, metrics)
        }
    }
}

// --- А. Выбор группы ---

@Composable
private fun Groups(entries: List<Entry>, catalog: EmotionCatalog, today: LocalDate, metrics: Metrics) {
    val context = LocalContext.current
    val showChart = !metrics.compact
    val buttons = if (showChart) (metrics.height * 0.55f).coerceIn(48.dp, 84.dp) else metrics.height
    val cell = metrics.width / 4 - metrics.cell * 2
    val inner = buttons - metrics.cell * 2
    val titles = EmotionGroup.entries.map { text(it.shortTitle) }
    val labels = remember(cell, buttons) { context.fit(titles, (cell - TEXT_PADDING * 2), (inner - MIN_ICON)) }
    val lines = labels.labels.maxOf { it.lines }
    val iconSize = (inner - 3.dp - (lines * lineHeight(labels.size)).dp).coerceIn(MIN_ICON, 26.dp)

    Row(GlanceModifier.fillMaxWidth().height(buttons)) {
        EmotionGroup.entries.forEachIndexed { index, group ->
            Cell(group.shape, titles[index], run(WidgetAction.OpenGroup(group))) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                    Image(ImageProvider(group.icon), null, GlanceModifier.size(iconSize), colorFilter = ColorFilter.tint(group.onColor))
                    Label(labels.labels[index], labels.size, group.onColor)
                }
            }
        }
    }
    if (showChart) {
        val gap = 6.dp
        val chartHeight = metrics.height - buttons - gap - 2.dp
        val chartWidth = metrics.width - metrics.cell * 2
        Spacer(GlanceModifier.height(gap))
        val density = context.resources.displayMetrics.density
        val empty = ContextCompat.getColor(context, R.color.widget_empty_day)
        val bitmap = remember(entries, today, chartWidth, chartHeight) {
            val stats = entries.statsByDay(catalog)
            val days = (CHART_DAYS - 1 downTo 0).map { stats[today.minusDays(it)] ?: DayStats.EMPTY }
            miniChart(days, (chartWidth.value * density).toInt(), (chartHeight.value * density).toInt(), density, empty)
        }
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val open = if (launch != null) GlanceModifier.clickable(actionStartActivity(launch)) else GlanceModifier
        Image(
            ImageProvider(bitmap), text(R.string.widget_chart_description),
            open.fillMaxWidth().height(chartHeight).padding(horizontal = metrics.cell), ContentScale.FillBounds,
        )
    }
}

// --- Б. Выбор эмоции ---

private class GridItem(val title: String, val action: WidgetAction, @param:DrawableRes val shape: Int, val neutral: Boolean = false)

private fun Emotion.toItem() = GridItem(title, WidgetAction.Pick(code), group.shape)

private const val GRID_SIZE = 8

/** Если кнопок больше восьми, последняя на каждой странице листает дальше по кругу. */
@Composable
private fun paged(items: List<GridItem>, page: Int): List<GridItem> {
    if (items.size <= GRID_SIZE) return items
    val pages = items.chunked(GRID_SIZE - 1)
    val current = page.coerceIn(pages.indices)
    return pages[current] + GridItem(text(R.string.widget_more), WidgetAction.OpenPage((current + 1) % pages.size), R.drawable.widget_shape_neutral, neutral = true)
}

@Composable
private fun Header(group: EmotionGroup, title: String, metrics: Metrics) {
    Row(GlanceModifier.fillMaxWidth().height(metrics.header), verticalAlignment = Alignment.CenterVertically) {
        BackButton(GlanceModifier.width(48.dp).fillMaxHeight())
        Image(ImageProvider(group.icon), null, GlanceModifier.size(18.dp), colorFilter = ColorFilter.tint(textColor))
        Title(title, metrics.width - 48.dp - 18.dp, 6.dp)
    }
}

/** Заголовок в одну строку: если не помещается, шрифт уменьшается. */
@Composable
private fun RowScope.Title(title: String, width: Dp, start: Dp) {
    val context = LocalContext.current
    val size = remember(title, width) { context.fit(listOf(title), width - start, 20.dp).size }
    Text(title, GlanceModifier.defaultWeight().padding(start = start), TextStyle(textColor, context.dpToSp(size.toFloat()), FontWeight.Medium), maxLines = 1)
}

@Composable
private fun BackButton(modifier: GlanceModifier) {
    Box(modifier.clickable(run(WidgetAction.Back)), contentAlignment = Alignment.Center) {
        Image(ImageProvider(CoreR.drawable.ic_back), text(R.string.widget_back), GlanceModifier.size(22.dp), colorFilter = ColorFilter.tint(textColor))
    }
}

/** Сетка в два ряда, до четырёх кнопок в ряду. Если элементов мало, кнопки шире. */
@Composable
private fun Grid(items: List<GridItem>, group: EmotionGroup, metrics: Metrics) {
    val context = LocalContext.current
    val columns = ((items.size + 1) / 2).coerceIn(2, 4)
    val width = metrics.width / columns - (metrics.cell + TEXT_PADDING) * 2
    val height = metrics.rowHeight - metrics.cell * 2
    val labels = remember(items.map { it.title }, width, height) { context.fit(items.map { it.title }, width, height) }
    items.indices.chunked(columns).forEach { row ->
        Row(GlanceModifier.fillMaxWidth().height(metrics.rowHeight)) {
            row.forEach { index ->
                val item = items[index]
                Cell(item.shape, item.title, run(item.action)) { Label(labels.labels[index], labels.size, if (item.neutral) textColor else group.onColor) }
            }
            repeat(columns - row.size) { Spacer(GlanceModifier.defaultWeight()) }
        }
    }
}

/** Высота в одну ячейку: «Назад», три эмоции и «Дальше». */
@Composable
private fun CompactEmotions(group: EmotionGroup, emotions: List<Emotion>, metrics: Metrics) {
    val context = LocalContext.current
    val side = 40.dp
    val width = (metrics.width - side * 2) / 3 - (metrics.cell + TEXT_PADDING) * 2
    val labels = remember(emotions, width, metrics.height) {
        context.fit(emotions.map { it.title }, width, (metrics.height - metrics.cell * 2))
    }
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        BackButton(GlanceModifier.width(side).fillMaxHeight())
        emotions.forEachIndexed { index, emotion ->
            Cell(group.shape, emotion.title, run(WidgetAction.Pick(emotion.code))) { Label(labels.labels[index], labels.size, group.onColor) }
        }
        repeat(WidgetController.PAGE_SIZE - emotions.size) { Spacer(GlanceModifier.defaultWeight()) }
        Box(GlanceModifier.width(side).fillMaxHeight().clickable(run(WidgetAction.NextPage)), contentAlignment = Alignment.Center) {
            Text(text(R.string.widget_more), style = TextStyle(textColor, shortText(12), FontWeight.Medium), maxLines = 1)
        }
    }
}

// --- В. Сохранено ---

@Composable
private fun Saved(saved: SavedEntry, catalog: EmotionCatalog, metrics: Metrics) {
    val emotion = catalog.find(saved.code) ?: return
    val undo = run(WidgetAction.Undo(saved.entryId))
    val done = run(WidgetAction.Done)
    if (metrics.compact) {
        Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            val context = LocalContext.current
            val button = if (metrics.tight && metrics.width < 290.dp) 30.dp else 36.dp
            val width = metrics.width - button * 5 - 6.dp
            val label = remember(emotion, width) { context.fit(listOf(emotion.title), width, (metrics.height - 16.dp)) }
            Column(GlanceModifier.defaultWeight().padding(start = 4.dp)) {
                Text(label.labels[0].text, style = TextStyle(textColor, context.dpToSp(label.size.toFloat()), FontWeight.Medium))
                Text(saved.time, style = TextStyle(textColor, shortText(11)), maxLines = 1)
            }
            Row(GlanceModifier.width(button * 3).fillMaxHeight()) { Intensities(saved) }
            IconButton(CoreR.drawable.ic_close, text(R.string.widget_undo), undo, button)
            IconButton(CoreR.drawable.ic_check, text(R.string.widget_done), done, button)
        }
        return
    }
    Row(GlanceModifier.fillMaxWidth().height(metrics.header), verticalAlignment = Alignment.CenterVertically) {
        Spacer(GlanceModifier.width(6.dp))
        Box(GlanceModifier.size(24.dp).background(ImageProvider(emotion.group.shape)), contentAlignment = Alignment.Center) {
            Image(ImageProvider(emotion.group.icon), null, GlanceModifier.size(16.dp), colorFilter = ColorFilter.tint(emotion.group.onColor))
        }
        Title(text(R.string.widget_saved_at, emotion.title, saved.time), metrics.width - 6.dp - 24.dp, 8.dp)
    }
    Row(GlanceModifier.fillMaxWidth().height(metrics.rowHeight)) { Intensities(saved) }
    Row(GlanceModifier.fillMaxWidth().height(metrics.rowHeight)) {
        val style = TextStyle(textColor, shortText(14), FontWeight.Medium)
        Cell(R.drawable.widget_shape_neutral, text(R.string.widget_undo), undo) { Text(text(R.string.widget_undo), style = style, maxLines = 1) }
        Cell(R.drawable.widget_shape_neutral, text(R.string.widget_done), done) { Text(text(R.string.widget_done), style = style, maxLines = 1) }
    }
}

@Composable
private fun RowScope.Intensities(saved: SavedEntry) {
    for (level in 1..3) {
        val selected = level == saved.intensity
        val description = text(CoreR.string.intensity_label, level)
        Cell(if (selected) R.drawable.widget_shape_selected else R.drawable.widget_shape_neutral, description, run(WidgetAction.SetIntensity(saved.entryId, level))) {
            Text("$level", style = TextStyle(if (selected) selectedTextColor else textColor, shortText(16), FontWeight.Medium))
        }
    }
}

@Composable
private fun IconButton(@DrawableRes icon: Int, description: String, action: Action, width: Dp) {
    Box(GlanceModifier.width(width).fillMaxHeight().clickable(action), contentAlignment = Alignment.Center) {
        Image(ImageProvider(icon), description, GlanceModifier.size(22.dp), colorFilter = ColorFilter.tint(textColor))
    }
}

// --- Общее ---

/** Кнопка на всю высоту строки. Нажимается и зазор вокруг неё, чтобы зона была больше. */
@Composable
private fun RowScope.Cell(@DrawableRes shape: Int, description: String, action: Action, content: @Composable () -> Unit) {
    Box(
        GlanceModifier.defaultWeight().fillMaxHeight().padding(LocalCellPadding.current).clickable(action).semantics { contentDescription = description },
    ) {
        Box(GlanceModifier.fillMaxSize().background(ImageProvider(shape)), contentAlignment = Alignment.Center, content = content)
    }
}

@Composable
private fun Label(label: FittedLabel, size: Int, color: ColorProvider) {
    Text(label.text, style = TextStyle(color, LocalContext.current.dpToSp(size.toFloat()), FontWeight.Medium, textAlign = TextAlign.Center), maxLines = label.lines)
}

private val textColor = dayNight(day = Color(0xFF1C2120), night = Color(0xFFE3E7E5))
private val selectedTextColor = dayNight(day = Color.White, night = Color(0xFF1F2726))

private val EmotionGroup.onColor: ColorProvider get() = ColorProvider(Color(content))

@get:DrawableRes
private val EmotionGroup.shape: Int
    get() = when (this) {
        EmotionGroup.JOY -> R.drawable.widget_shape_joy
        EmotionGroup.CALM -> R.drawable.widget_shape_calm
        EmotionGroup.SAD -> R.drawable.widget_shape_sad
        EmotionGroup.TENSE -> R.drawable.widget_shape_tense
    }

@Composable
private fun text(id: Int, vararg args: Any): String = LocalContext.current.getString(id, *args)

private fun run(action: WidgetAction): Action =
    actionRunCallback<WidgetActionCallback>(actionParametersOf(WidgetActionCallback.ACTION to WidgetJson.encodeToString(WidgetAction.serializer(), action)))

/** Подбирает подпись с учётом системного масштаба шрифта: крупный шрифт используется, пока помещается. */
private fun Context.fit(texts: List<String>, width: Dp, height: Dp): FittedLabels {
    val density = resources.displayMetrics.density
    val paint = Paint().apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    val fitter = LabelFitter(
        measure = { text, size -> paint.apply { textSize = size * density }.measureText(text) / density },
        lineHeight = ::lineHeight,
    )
    return fitter.fit(texts, width.value, height.value, maxSize = (14 * resources.configuration.fontScale).roundToInt().coerceAtLeast(LabelFitter.MIN_SIZE))
}

/** Высота строки в dp. Чуть больше настоящей, чтобы хватило и выносным элементам букв. */
private fun lineHeight(size: Int): Float = size * 1.2f

/** Переводит размер в dp в sp, которые система снова превратит в тот же размер. */
private fun Context.dpToSp(size: Float): TextUnit {
    val metrics = resources.displayMetrics
    val sp = if (Build.VERSION.SDK_INT >= 34) TypedValue.convertPixelsToDimension(TypedValue.COMPLEX_UNIT_SP, size * metrics.density, metrics)
    else size / resources.configuration.fontScale
    return sp.sp
}

/** Размер для коротких надписей на кнопках: растёт с системным шрифтом, но не больше чем на 30 %. */
@Composable
private fun shortText(size: Int): TextUnit {
    val context = LocalContext.current
    return context.dpToSp(size * context.resources.configuration.fontScale.coerceAtMost(1.3f))
}
