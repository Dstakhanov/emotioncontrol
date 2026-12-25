package ru.emotioncontrol.empathy.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class Topic {
    @SerialName("work") WORK,
    @SerialName("family") FAMILY,
    @SerialName("friends") FRIENDS,
    @SerialName("strangers") STRANGERS,
}

@Serializable
data class Feelings(val likely: List<String>, val other: List<String>)

@Serializable
data class Need(val text: String, val likely: Boolean)

@Serializable
data class Reply(val text: String, val fits: Boolean, val effect: String)

@Serializable
data class Scenario(
    val id: String,
    val topic: Topic,
    val scene: String,
    val feelings: Feelings,
    val needs: List<Need>,
    val replies: List<Reply>,
)

@Serializable
data class Practice(val id: String, val text: String)

/** Ситуации и задания из ресурсов. Id хранятся в базе, поэтому после релиза не меняются. */
class EmpathyContent(val scenarios: List<Scenario>, val practices: List<Practice>) {
    fun scenario(id: String) = scenarios.find { it.id == id }
    fun practice(id: String) = practices.find { it.id == id }

    companion object {
        fun parse(scenarios: String, practices: String) =
            EmpathyContent(Json.decodeFromString(scenarios), Json.decodeFromString(practices))
    }
}

/** Сначала непройденные в исходном порядке, затем пройденные от самых давних. [completed]: id и время последнего прохождения. */
fun orderScenarios(scenarios: List<Scenario>, completed: Map<String, Long>): List<Scenario> =
    scenarios.sortedBy { completed[it.id] ?: Long.MIN_VALUE }

/** Задание, которого дольше всего не было. [lastUsed]: id и последний день. Среди равных выбор зависит только от дня. */
fun choosePractice(practices: List<Practice>, lastUsed: Map<String, String>, epochDay: Long): Practice {
    val oldest = practices.minOf { lastUsed[it.id].orEmpty() }
    val candidates = practices.filter { lastUsed[it.id].orEmpty() == oldest }
    return candidates[Math.floorMod(epochDay * 7, candidates.size)]
}
