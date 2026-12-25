package ru.emotioncontrol.emotions

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import ru.emotioncontrol.core.ui.AppScreen

const val EMOTIONS_ROUTE = "emotions"

fun NavGraphBuilder.emotionsGraph() {
    composable(EMOTIONS_ROUTE) { AppScreen(stringResource(R.string.emotions_title)) {} }
}
