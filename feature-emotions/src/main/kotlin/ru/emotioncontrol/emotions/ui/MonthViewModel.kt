package ru.emotioncontrol.emotions.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.time.AppClock
import ru.emotioncontrol.emotions.data.Entry
import ru.emotioncontrol.emotions.data.EntryRepository
import ru.emotioncontrol.emotions.domain.DayStats
import ru.emotioncontrol.emotions.domain.statsByDay
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

data class MonthState(
    val today: LocalDate,
    val month: YearMonth,
    val selected: LocalDate,
    /** Месяц, данные которого уже загружены: с ним начинается анимация графика. */
    val loadedMonth: YearMonth? = null,
    val days: Map<LocalDate, DayStats> = emptyMap(),
    val dayEntries: List<Entry> = emptyList(),
) {
    val canGoForward: Boolean get() = month < YearMonth.from(today)
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MonthViewModel @Inject constructor(
    private val repository: EntryRepository,
    private val clock: AppClock,
    val catalog: EmotionCatalog,
) : ViewModel() {
    private data class Position(val today: LocalDate, val month: YearMonth, val selected: LocalDate)

    private class MonthData(val month: YearMonth, val byDay: Map<LocalDate, List<Entry>>, val stats: Map<LocalDate, DayStats>)

    private val position = MutableStateFlow(clock.now().toLocalDate().let { Position(it, YearMonth.from(it), it) })

    private val data = position.map { it.month }.distinctUntilChanged().flatMapLatest { month ->
        repository.observe(month.atDay(1), month.atEndOfMonth()).map { entries ->
            MonthData(month, entries.groupBy { it.entry.localDate }, entries.statsByDay(catalog))
        }
    }.flowOn(Dispatchers.Default)

    val state: StateFlow<MonthState> = combine(position, data) { place, data ->
        val ready = data.month == place.month
        MonthState(
            today = place.today,
            month = place.month,
            selected = place.selected,
            loadedMonth = data.month,
            days = if (ready) data.stats else emptyMap(),
            dayEntries = if (ready) data.byDay[place.selected].orEmpty() else emptyList(),
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        position.value.let { MonthState(it.today, it.month, it.selected) },
    )

    fun select(day: LocalDate) = position.update { if (day.isAfter(it.today)) it else it.copy(selected = day) }

    fun changeMonth(offset: Long) = position.update {
        val month = it.month.plusMonths(offset)
        val current = YearMonth.from(it.today)
        if (month > current) it else it.copy(month = month, selected = if (month == current) it.today else month.atEndOfMonth())
    }

    /** Вызывается при возвращении на экран: за это время могла наступить полночь. */
    fun refreshToday() = position.update {
        val today = clock.now().toLocalDate()
        when {
            today == it.today -> it
            it.selected == it.today -> Position(today, YearMonth.from(today), today)
            else -> it.copy(today = today)
        }
    }
}
