package ru.emotioncontrol.regulation

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import ru.emotioncontrol.core.ui.AppScreen

const val REGULATION_ROUTE = "regulation"

fun NavGraphBuilder.regulationGraph() {
    composable(REGULATION_ROUTE) { AppScreen(stringResource(R.string.regulation_title)) {} }
}
