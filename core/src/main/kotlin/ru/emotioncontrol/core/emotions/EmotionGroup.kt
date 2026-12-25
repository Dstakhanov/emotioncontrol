package ru.emotioncontrol.core.emotions

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import ru.emotioncontrol.core.R

/** Группы эмоций. Порядок важен: так группы идут в справочнике и на экране. Цвета одинаковы в обеих темах. */
enum class EmotionGroup(
    @param:StringRes val title: Int,
    @param:StringRes val shortTitle: Int,
    val background: Int,
    val content: Int,
    @param:DrawableRes val icon: Int,
) {
    JOY(R.string.group_joy, R.string.group_joy_short, 0xFFFAC775.toInt(), 0xFF412402.toInt(), R.drawable.ic_group_joy),
    CALM(R.string.group_calm, R.string.group_calm_short, 0xFF9FE1CB.toInt(), 0xFF04342C.toInt(), R.drawable.ic_group_calm),
    SAD(R.string.group_sad, R.string.group_sad_short, 0xFF85B7EB.toInt(), 0xFF042C53.toInt(), R.drawable.ic_group_sad),
    TENSE(R.string.group_tense, R.string.group_tense_short, 0xFFF0997B.toInt(), 0xFF4A1B0C.toInt(), R.drawable.ic_group_tense),
}
