package ru.emotioncontrol.core.emotions

import android.util.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/** Эмоция, которую добавил пользователь. */
@Serializable
data class CustomEmotion(val code: String, val title: String, val group: EmotionGroup)

/** Где лежат эмоции пользователя. */
interface CustomEmotionStore {
    fun load(): List<CustomEmotion>

    @Throws(IOException::class)
    fun save(emotions: List<CustomEmotion>)
}

/** Небольшой файл рядом с базами. Читается вместе со справочником, поэтому свои эмоции видны сразу при запуске. */
class CustomEmotionFile(private val file: File) : CustomEmotionStore {
    private val serializer = ListSerializer(CustomEmotion.serializer())

    override fun load(): List<CustomEmotion> {
        if (!file.exists()) return emptyList()
        return try {
            Json.decodeFromString(serializer, file.readText())
        } catch (e: Exception) {
            // Приложение должно запускаться, а файл остаётся рядом и не перезаписывается.
            Log.e("CustomEmotionFile", "Не удалось прочитать свои эмоции", e)
            file.renameTo(File(file.path + ".failed"))
            emptyList()
        }
    }

    override fun save(emotions: List<CustomEmotion>) {
        // Сначала временный файл: прерванная запись не должна испортить словарь.
        val temp = File(file.path + ".tmp")
        temp.outputStream().use {
            it.write(Json.encodeToString(serializer, emotions).toByteArray())
            it.fd.sync()
        }
        if (!temp.renameTo(file)) throw IOException("Не удалось сохранить свои эмоции")
    }
}
