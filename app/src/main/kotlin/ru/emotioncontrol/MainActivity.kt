package ru.emotioncontrol

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import ru.emotioncontrol.core.time.RuDates
import ru.emotioncontrol.core.ui.EmotionControlTheme
import ru.emotioncontrol.core.ui.isDark
import ru.emotioncontrol.reminders.ReminderScheduler
import ru.emotioncontrol.settings.SettingsRepository
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var settings: SettingsRepository

    @Inject
    lateinit var reminders: ReminderScheduler

    private val openEditor = Channel<Unit>(Channel.CONFLATED)
    private val openEditorFlow = openEditor.receiveAsFlow()

    override fun attachBaseContext(base: Context) {
        // Интерфейс на русском при любом языке телефона, включая системные тексты календаря и часов.
        val config = Configuration(base.resources.configuration).apply { setLocale(RuDates.locale) }
        super.attachBaseContext(base.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleIntent(intent)
            // Принудительная остановка приложения снимает будильник, поэтому при открытии он ставится снова.
            lifecycleScope.launch { reminders.apply(settings.current()) }
        }
        setContent {
            // Пока настройки читаются, видно только фон: так тема не мигает при запуске.
            val current by settings.settings.collectAsStateWithLifecycle(null)
            current?.let { value ->
                val dark = isDark(value.theme)
                LaunchedEffect(dark) {
                    val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                    enableEdgeToEdge(style, style)
                }
                EmotionControlTheme(value.theme) { AppNavigation(value, openEditorFlow) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (intent.action == ACTION_OPEN_EDITOR && !fromRecents) openEditor.trySend(Unit)
    }

    companion object {
        private const val ACTION_OPEN_EDITOR = "ru.emotioncontrol.OPEN_EDITOR"

        /** Открывает главный экран с панелью записи. */
        fun openEditorIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java).setAction(ACTION_OPEN_EDITOR).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
