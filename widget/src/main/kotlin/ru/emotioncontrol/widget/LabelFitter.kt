package ru.emotioncontrol.widget

/** Подпись, разбитая на строки так, чтобы поместиться в кнопку целиком. */
data class FittedLabel(val text: String, val lines: Int)

data class FittedLabels(val size: Int, val labels: List<FittedLabel>)

/**
 * Подбирает общий размер шрифта для ряда кнопок. RemoteViews сам не переносит длинные слова по слогам,
 * поэтому перенос делается заранее.
 *
 * Размеры заданы в dp, то есть с уже учтённым системным масштабом шрифта. Меньше 11 dp шрифт не бывает:
 * при обычном масштабе это 11 sp, а при крупном подпись уменьшается, только если иначе не поместится.
 *
 * [measure]: ширина текста при заданном размере, в тех же единицах, что и [width].
 */
class LabelFitter(private val measure: (text: String, size: Int) -> Float, private val lineHeight: (size: Int) -> Float) {
    fun fit(texts: List<String>, width: Float, height: Float, maxSize: Int = 14): FittedLabels {
        for (size in maxSize downTo MIN_SIZE) {
            val lines = texts.map { wrap(it, size, width, hyphenate = false) }
            if (lines.all { it != null && it.size * lineHeight(size) <= height }) return result(size, lines.filterNotNull())
        }
        val maxLines = ((height + TOLERANCE) / lineHeight(MIN_SIZE)).toInt().coerceAtLeast(MIN_LINES)
        return result(MIN_SIZE, texts.map { text ->
            // Из двух способов переноса берётся тот, что даёт меньше строк.
            val lines = listOf(false, true).map { wrap(text, MIN_SIZE, width, hyphenate = true, fill = it)!! }.minBy { it.size }
            if (lines.size <= maxLines) lines else lines.take(maxLines - 1) + ellipsize(lines[maxLines - 1], width)
        })
    }

    /** Нужно только своим эмоциям: у них название может быть любым. */
    private fun ellipsize(line: String, width: Float): String {
        var text = line.trimEnd('-', ' ')
        while (text.length > 1 && measure("$text…", MIN_SIZE) > width) text = text.dropLast(1)
        return "$text…"
    }

    private fun result(size: Int, lines: List<List<String>>) = FittedLabels(size, lines.map { FittedLabel(it.joinToString("\n"), it.size) })

    /** null: какое-то слово шире строки, а переносить нельзя. [fill]: заполнять остаток строки началом следующего слова. */
    private fun wrap(text: String, size: Int, width: Float, hyphenate: Boolean, fill: Boolean = false): List<String>? {
        val lines = mutableListOf<String>()
        var line = ""
        for (word in text.split(' ')) {
            val joined = if (line.isEmpty()) word else "$line $word"
            if (measure(joined, size) <= width) {
                line = joined
                continue
            }
            val head = if (fill && line.isNotEmpty()) hyphenPoints(word).lastOrNull { measure("$line ${word.take(it)}-", size) <= width } else null
            if (head != null) lines += "$line ${word.take(head)}-" else if (line.isNotEmpty()) lines += line
            line = word.drop(head ?: 0)
            while (measure(line, size) > width) {
                if (!hyphenate) return null
                val at = hyphenPoints(line).lastOrNull { measure(line.take(it) + "-", size) <= width }
                    // Слогов нет или слог не помещается: делим по буквам.
                    ?: (1 until line.length).lastOrNull { !line[it].isLowSurrogate() && measure(line.take(it) + "-", size) <= width }
                    ?: break
                lines += line.take(at) + "-"
                line = line.drop(at)
            }
        }
        return lines + line
    }

    companion object {
        const val MIN_SIZE = 11
        private const val MIN_LINES = 2

        /** [lineHeight] взята с запасом, поэтому небольшое превышение высоты допустимо. */
        private const val TOLERANCE = 2f
        private const val VOWELS = "аеёиоуыэюя"

        /** Упрощённые правила русского переноса: в обеих частях есть гласная, вторая начинается с согласной перед гласной. */
        fun hyphenPoints(word: String): List<Int> = (2..word.length - 2).filter { at ->
            val left = word.substring(0, at).lowercase()
            val right = word.substring(at).lowercase()
            left.any { it in VOWELS } && right[0].isLetter() && right[0] !in VOWELS && right[0] !in "ьъй" && right[1] in VOWELS
        }
    }
}
