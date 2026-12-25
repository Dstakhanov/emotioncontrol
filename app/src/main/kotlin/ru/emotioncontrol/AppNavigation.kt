package ru.emotioncontrol

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import ru.emotioncontrol.core.ui.AppIcon
import ru.emotioncontrol.crisis.CrisisScreen
import ru.emotioncontrol.emotions.EMOTIONS_ROUTE
import ru.emotioncontrol.emotions.emotionsGraph
import ru.emotioncontrol.empathy.EMPATHY_ROUTE
import ru.emotioncontrol.empathy.empathyGraph
import ru.emotioncontrol.regulation.REGULATION_ROUTE
import ru.emotioncontrol.regulation.regulationGraph
import ru.emotioncontrol.settings.Settings
import ru.emotioncontrol.settings.SettingsScreen
import ru.emotioncontrol.core.R as CoreR

private const val SETTINGS_ROUTE = "settings"
private const val CRISIS_ROUTE = "crisis"

private enum class Tab(val route: String, @param:StringRes val title: Int, @param:DrawableRes val icon: Int) {
    EMOTIONS(EMOTIONS_ROUTE, R.string.tab_emotions, CoreR.drawable.ic_section_emotions),
    REGULATION(REGULATION_ROUTE, R.string.tab_regulation, CoreR.drawable.ic_section_regulation),
    EMPATHY(EMPATHY_ROUTE, R.string.tab_empathy, CoreR.drawable.ic_section_empathy),
}

@Composable
fun AppNavigation(settings: Settings, openEditor: Flow<Unit>) {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val tabs = Tab.entries.filter {
        when (it) {
            Tab.EMOTIONS -> true
            Tab.REGULATION -> settings.showRegulation
            Tab.EMPATHY -> settings.showEmpathy
        }
    }
    // Сигнал из напоминания сначала возвращает на главный экран, затем открывает панель.
    val editorSignal = remember { Channel<Unit>(Channel.CONFLATED) }
    val editorFlow = remember { editorSignal.receiveAsFlow() }
    LaunchedEffect(openEditor) {
        openEditor.collect {
            nav.popBackStack(EMOTIONS_ROUTE, inclusive = false)
            editorSignal.send(Unit)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = { if (tabs.size > 1 && tabs.any { it.route == route }) BottomBar(tabs, route, nav) },
    ) { padding ->
        NavHost(nav, EMOTIONS_ROUTE, Modifier.padding(padding).consumeWindowInsets(padding)) {
            emotionsGraph(onOpenSettings = { nav.navigate(SETTINGS_ROUTE) }, openEditor = editorFlow)
            regulationGraph(nav, onOpenCrisis = { nav.navigate(CRISIS_ROUTE) })
            empathyGraph(nav)
            composable(SETTINGS_ROUTE) { SettingsScreen(onBack = { nav.popBackStack() }, onOpenCrisis = { nav.navigate(CRISIS_ROUTE) }) }
            composable(CRISIS_ROUTE) { CrisisScreen(onBack = { nav.popBackStack() }) }
        }
    }
}

@Composable
private fun BottomBar(tabs: List<Tab>, current: String?, nav: NavHostController) {
    // Подписи вкладок короткие и стоят в ряд: крупнее 130 % они уже не помещаются.
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))) {
        NavigationBar { Tabs(tabs, current, nav) }
    }
}

@Composable
private fun RowScope.Tabs(tabs: List<Tab>, current: String?, nav: NavHostController) {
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
