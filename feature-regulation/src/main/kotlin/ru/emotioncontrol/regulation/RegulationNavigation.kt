package ru.emotioncontrol.regulation

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import ru.emotioncontrol.core.ui.AppScreen
import ru.emotioncontrol.core.ui.LinkCard
import ru.emotioncontrol.core.ui.ScreenColumn
import ru.emotioncontrol.regulation.ui.HelpScreen
import ru.emotioncontrol.regulation.ui.SituationEditScreen
import ru.emotioncontrol.regulation.ui.SituationListScreen
import ru.emotioncontrol.regulation.ui.SituationViewScreen
import ru.emotioncontrol.regulation.ui.ValueScreen
import ru.emotioncontrol.regulation.ui.ValuesScreen

const val REGULATION_ROUTE = "regulation"
private const val HELP = "$REGULATION_ROUTE/help"
private const val SITUATIONS = "$REGULATION_ROUTE/situations"
private const val VALUES = "$REGULATION_ROUTE/values"
internal const val ID = "id"

fun NavGraphBuilder.regulationGraph(nav: NavController, onOpenCrisis: () -> Unit) {
    val back: () -> Unit = { nav.popBackStack() }
    composable(REGULATION_ROUTE) { RegulationHome(nav, onOpenCrisis) }
    composable(HELP) { HelpScreen(back) }
    composable(SITUATIONS) {
        SituationListScreen(back, onNew = { nav.navigate("$SITUATIONS/edit") }, onOpen = { nav.navigate("$SITUATIONS/view/$it") }, onEdit = { nav.navigate("$SITUATIONS/edit?$ID=$it") })
    }
    composable("$SITUATIONS/view/{$ID}") { SituationViewScreen(back, onEdit = { nav.navigate("$SITUATIONS/edit?$ID=$it") }) }
    composable("$SITUATIONS/edit?$ID={$ID}", listOf(navArgument(ID) { nullable = true })) { SituationEditScreen(back) }
    composable(VALUES) { ValuesScreen(back, onOpen = { nav.navigate("$VALUES/$it") }) }
    composable("$VALUES/{$ID}") { ValueScreen(back) }
}

@Composable
private fun RegulationHome(nav: NavController, onOpenCrisis: () -> Unit) {
    AppScreen(stringResource(R.string.regulation_title)) { padding ->
        ScreenColumn(padding) {
            LinkCard(stringResource(R.string.help_title), stringResource(R.string.help_text)) { nav.navigate(HELP) }
            LinkCard(stringResource(R.string.situations_title), stringResource(R.string.situations_text)) { nav.navigate(SITUATIONS) }
            LinkCard(stringResource(R.string.values_title), stringResource(R.string.values_text)) { nav.navigate(VALUES) }
            LinkCard(stringResource(R.string.crisis_link), onClick = onOpenCrisis)
        }
    }
}
