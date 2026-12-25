package ru.emotioncontrol.empathy

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import ru.emotioncontrol.empathy.ui.ConversationEditScreen
import ru.emotioncontrol.empathy.ui.ConversationListScreen
import ru.emotioncontrol.empathy.ui.ConversationViewScreen
import ru.emotioncontrol.empathy.ui.EmpathyHome
import ru.emotioncontrol.empathy.ui.ScenarioListScreen
import ru.emotioncontrol.empathy.ui.ScenarioScreen

const val EMPATHY_ROUTE = "empathy"
private const val SCENARIOS = "$EMPATHY_ROUTE/scenarios"
private const val CONVERSATIONS = "$EMPATHY_ROUTE/conversations"
internal const val ID = "id"

fun NavGraphBuilder.empathyGraph(nav: NavController) {
    val back: () -> Unit = { nav.popBackStack() }
    composable(EMPATHY_ROUTE) { EmpathyHome({ nav.navigate(SCENARIOS) }, { nav.navigate(CONVERSATIONS) }) }
    composable(SCENARIOS) { ScenarioListScreen(back, onOpen = { nav.navigate("$SCENARIOS/$it") }) }
    composable("$SCENARIOS/{$ID}") { ScenarioScreen(back) }
    composable(CONVERSATIONS) {
        ConversationListScreen(back, onNew = { nav.navigate("$CONVERSATIONS/edit") }, onOpen = { nav.navigate("$CONVERSATIONS/view/$it") })
    }
    composable("$CONVERSATIONS/view/{$ID}") { ConversationViewScreen(back, onEdit = { nav.navigate("$CONVERSATIONS/edit?$ID=$it") }) }
    composable("$CONVERSATIONS/edit?$ID={$ID}", listOf(navArgument(ID) { nullable = true })) { ConversationEditScreen(back) }
}
