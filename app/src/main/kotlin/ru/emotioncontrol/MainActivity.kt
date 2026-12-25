package ru.emotioncontrol

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import ru.emotioncontrol.core.time.RuDates
import ru.emotioncontrol.core.ui.EmotionControlTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) {
        // Интерфейс на русском при любом языке телефона, включая системные тексты календаря и часов.
        val config = Configuration(base.resources.configuration).apply { setLocale(RuDates.locale) }
        super.attachBaseContext(base.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            EmotionControlTheme { AppNavigation() }
        }
    }
}
