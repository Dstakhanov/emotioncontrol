package ru.emotioncontrol.widget

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import ru.emotioncontrol.core.emotions.EmotionGroup

enum class WidgetScreen { GROUPS, EMOTIONS, FAMILIES, FAMILY, SAVED }

/** Состояние одного экземпляра виджета. Хранится на диске, поэтому переживает остановку процесса и перезагрузку. */
@Serializable
data class WidgetState(
    val screen: WidgetScreen = WidgetScreen.GROUPS,
    val group: EmotionGroup? = null,
    val family: String? = null,
    /** Страница списка, если он не помещается целиком. */
    val page: Int = 0,
    val saved: SavedEntry? = null,
    val lastTap: Tap? = null,
)

@Serializable
data class SavedEntry(val entryId: String, val code: String, val time: String, val intensity: Int)

@Serializable
data class Tap(val code: String, val at: Long)

@Serializable
sealed interface WidgetAction {
    @Serializable
    data class OpenGroup(val group: EmotionGroup) : WidgetAction

    @Serializable
    data object ShowFamilies : WidgetAction

    @Serializable
    data class OpenFamily(val family: String) : WidgetAction

    @Serializable
    data object NextPage : WidgetAction

    /** Страница семейств или эмоций семейства, когда их больше, чем кнопок. */
    @Serializable
    data class OpenPage(val page: Int) : WidgetAction

    @Serializable
    data class Pick(val code: String) : WidgetAction

    @Serializable
    data class SetIntensity(val entryId: String, val intensity: Int) : WidgetAction

    @Serializable
    data class Undo(val entryId: String) : WidgetAction

    @Serializable
    data object Back : WidgetAction

    @Serializable
    data object Done : WidgetAction

    /** Автоматический возврат. [entryId] нужен, чтобы опоздавшая задача не закрыла более новую запись. */
    @Serializable
    data class Timeout(val entryId: String) : WidgetAction
}

internal val STATE_KEY = stringPreferencesKey("state")

/** Меняется, когда надо перерисовать виджет без смены экрана: новые записи, новый день. */
internal val REFRESH_KEY = longPreferencesKey("refresh")

internal val WidgetJson = Json { ignoreUnknownKeys = true }

internal fun Preferences.widgetState(): WidgetState =
    this[STATE_KEY]?.let { runCatching { WidgetJson.decodeFromString<WidgetState>(it) }.getOrNull() } ?: WidgetState()
