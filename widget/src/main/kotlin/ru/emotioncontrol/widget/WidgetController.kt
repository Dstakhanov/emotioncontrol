package ru.emotioncontrol.widget

import ru.emotioncontrol.core.emotions.Emotion
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.emotions.EmotionGroup
import ru.emotioncontrol.core.time.AppClock
import ru.emotioncontrol.core.time.RuDates
import ru.emotioncontrol.emotions.data.EntryRepository
import ru.emotioncontrol.emotions.data.EntrySource
import javax.inject.Inject

/** Вся логика виджета: по нажатию меняет записи и возвращает новое состояние. О Glance ничего не знает. */
class WidgetController @Inject constructor(
    private val repository: EntryRepository,
    private val catalog: EmotionCatalog,
    private val clock: AppClock,
) {
    suspend fun handle(state: WidgetState, action: WidgetAction): WidgetState = when (action) {
        is WidgetAction.OpenGroup -> state.copy(screen = WidgetScreen.EMOTIONS, group = action.group, family = null, page = 0, saved = null)
        WidgetAction.ShowFamilies -> if (state.group == null) state.home() else state.copy(screen = WidgetScreen.FAMILIES, page = 0)
        is WidgetAction.OpenFamily -> state.copy(screen = WidgetScreen.FAMILY, family = action.family, page = 0)
        WidgetAction.NextPage -> state.copy(page = state.group?.let { (state.page + 1) % pageCount(it) } ?: 0)
        is WidgetAction.OpenPage -> state.copy(page = action.page)
        is WidgetAction.Pick -> pick(state, action.code)
        is WidgetAction.SetIntensity -> setIntensity(state, action)
        is WidgetAction.Undo -> {
            repository.delete(action.entryId)
            if (state.saved?.entryId == action.entryId) state.home() else state
        }
        WidgetAction.Back -> when (state.screen) {
            WidgetScreen.FAMILY -> state.copy(screen = WidgetScreen.FAMILIES, family = null, page = 0)
            WidgetScreen.FAMILIES -> state.copy(screen = WidgetScreen.EMOTIONS, page = 0)
            else -> state.home()
        }
        WidgetAction.Done -> state.home()
        is WidgetAction.Timeout -> if (state.saved?.entryId == action.entryId) state.home() else state
    }

    private suspend fun pick(state: WidgetState, code: String): WidgetState {
        val now = clock.now()
        val millis = now.toInstant().toEpochMilli()
        val last = state.lastTap
        if (last != null && last.code == code && millis - last.at in 0 until DOUBLE_TAP_MS) return state
        val entry = repository.add(mapOf(code to DEFAULT_INTENSITY), EntrySource.WIDGET)
        return state.copy(
            screen = WidgetScreen.SAVED,
            saved = SavedEntry(entry.entry.id, code, RuDates.time(now.toLocalTime()), DEFAULT_INTENSITY),
            lastTap = Tap(code, millis),
        )
    }

    private suspend fun setIntensity(state: WidgetState, action: WidgetAction.SetIntensity): WidgetState {
        val saved = state.saved?.takeIf { it.entryId == action.entryId } ?: return state
        repository.setIntensity(saved.entryId, saved.code, action.intensity)
        return state.copy(saved = saved.copy(intensity = action.intensity))
    }

    private fun WidgetState.home() = WidgetState(lastTap = lastTap)

    private fun pageCount(group: EmotionGroup) = (catalog.ofGroup(group).size + PAGE_SIZE - 1) / PAGE_SIZE

    companion object {
        const val DOUBLE_TAP_MS = 2_000L
        const val DEFAULT_INTENSITY = 2

        /** Сколько эмоций помещается при высоте в одну ячейку. */
        const val PAGE_SIZE = 3

        /** Страница эмоций для низкого виджета: сначала частые, затем остальные по порядку справочника. */
        fun page(catalog: EmotionCatalog, group: EmotionGroup, counts: Map<String, Int>, page: Int): List<Emotion> =
            (catalog.frequent(group, counts) + catalog.ofGroup(group)).distinct().chunked(PAGE_SIZE).let { it[page.coerceIn(it.indices)] }
    }
}
