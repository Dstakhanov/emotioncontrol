package ru.emotioncontrol.empathy

import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import ru.emotioncontrol.core.ui.AppScreen

const val EMPATHY_ROUTE = "empathy"

fun NavGraphBuilder.empathyGraph() {
    composable(EMPATHY_ROUTE) { AppScreen(stringResource(R.string.empathy_title)) {} }
}
