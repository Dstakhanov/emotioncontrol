package ru.emotioncontrol.regulation.data

import androidx.annotation.StringRes
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import ru.emotioncontrol.regulation.R

/** Коды хранятся в базе и в файле экспорта, поэтому после релиза не меняются. */
@Serializable
enum class Technique(val code: String, @param:StringRes val title: Int, @param:StringRes val summary: Int) {
    @SerialName("breathing")
    BREATHING("breathing", R.string.breathing_title, R.string.breathing_summary),

    @SerialName("grounding")
    GROUNDING("grounding", R.string.grounding_title, R.string.grounding_summary),

    @SerialName("pause")
    PAUSE("pause", R.string.pause_title, R.string.pause_summary),

    @SerialName("muscles")
    MUSCLES("muscles", R.string.muscles_title, R.string.muscles_summary),

    @SerialName("reframe")
    REFRAME("reframe", R.string.reframe_title, R.string.reframe_summary),

    @SerialName("defusion")
    DEFUSION("defusion", R.string.defusion_title, R.string.defusion_summary),
}
