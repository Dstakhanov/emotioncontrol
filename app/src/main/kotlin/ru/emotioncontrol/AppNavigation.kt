package ru.emotioncontrol

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import ru.emotioncontrol.core.ui.AppIcon
import ru.emotioncontrol.emotions.EMOTIONS_ROUTE
import ru.emotioncontrol.emotions.emotionsGraph
import ru.emotioncontrol.empathy.EMPATHY_ROUTE
import ru.emotioncontrol.empathy.empathyGraph
import ru.emotioncontrol.regulation.REGULATION_ROUTE
import ru.emotioncontrol.regulation.regulationGraph
import ru.emotioncontrol.core.R as CoreR

private enum class Tab(val route: String, @param:StringRes val title: Int, @param:DrawableRes val icon: Int) {
    EMOTIONS(EMOTIONS_ROUTE, R.string.tab_emotions, CoreR.drawable.ic_section_emotions),
    REGULATION(REGULATION_ROUTE, R.string.tab_regulation, CoreR.drawable.ic_section_regulation),
    EMPATHY(EMPATHY_ROUTE, R.string.tab_empathy, CoreR.drawable.ic_section_empathy),
}

@Composable
fun AppNavigation() {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val tabs = Tab.entries.toList()

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = { if (tabs.any { it.route == route }) BottomBar(tabs, route, nav) },
    ) { padding ->
        NavHost(nav, EMOTIONS_ROUTE, Modifier.padding(padding).consumeWindowInsets(padding)) {
            emotionsGraph()
            regulationGraph()
            empathyGraph()
        }
    }
}

@Composable
private fun BottomBar(tabs: List<Tab>, current: String?, nav: NavHostController) {
    NavigationBar {
        tabs.forEach { tab ->
            NavigationBarItem(
                selected = tab.route == current,
                onClick = {
                    nav.navigate(tab.route) {
                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = { AppIcon(tab.icon, null) },
                label = { Text(stringResource(tab.title)) },
            )
        }
    }
}
