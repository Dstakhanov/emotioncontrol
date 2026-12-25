package ru.emotioncontrol.emotions

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.coroutines.flow.Flow
import ru.emotioncontrol.emotions.ui.MonthScreen

const val EMOTIONS_ROUTE = "emotions"

fun NavGraphBuilder.emotionsGraph(onOpenSettings: () -> Unit, openEditor: Flow<Unit>) {
    composable(EMOTIONS_ROUTE) { MonthScreen(onOpenSettings, openEditor) }
}
