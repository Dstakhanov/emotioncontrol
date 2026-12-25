package ru.emotioncontrol.empathy.data

import android.content.Context
import androidx.annotation.RawRes
import androidx.room.Room
import androidx.room.withTransaction
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonElement
import ru.emotioncontrol.core.backup.BackupJson
import ru.emotioncontrol.core.backup.ImportMode
import ru.emotioncontrol.core.backup.ParsedSection
import ru.emotioncontrol.core.backup.SectionBackup
import ru.emotioncontrol.core.backup.checkBackup
import ru.emotioncontrol.core.backup.checkUnique
import ru.emotioncontrol.core.backup.parseBackupDate
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.time.AppClock
import ru.emotioncontrol.empathy.R
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EmpathyRepository @Inject constructor(private val db: EmpathyDatabase, private val content: EmpathyContent, private val clock: AppClock) {
    private val dao = db.dao()

    val results: Flow<List<ScenarioResult>> = dao.observeResults()
    val conversations: Flow<List<Conversation>> = dao.observeConversations()

    suspend fun saveResult(scenario: Scenario, feelings: Collection<String>, needIndex: Int, replyIndex: Int) =
        dao.insertResult(ScenarioResult(newId(), scenario.id, feelings.toList(), needIndex, replyIndex, millis()))

    fun practice(day: LocalDate): Flow<DailyPractice?> = dao.observePractice(day.toString())

    /** Закрепляет задание за днём. Повторный вызов в тот же день ничего не меняет. */
    suspend fun ensurePractice(day: LocalDate) = db.withTransaction {
        if (dao.practice(day.toString()) == null) dao.upsertPractice(DailyPractice(day.toString(), choose(day, content.practices).id))
    }

    /** Заменяет задание. За день можно один раз и только до отметки «Сделал». */
    suspend fun replacePractice(day: LocalDate) = db.withTransaction {
        val current = dao.practice(day.toString()) ?: return@withTransaction
        if (current.wasReplaced || current.doneAt != null) return@withTransaction
        dao.upsertPractice(current.copy(practiceId = choose(day, content.practices.filter { it.id != current.practiceId }).id, wasReplaced = true))
    }

    private suspend fun choose(day: LocalDate, from: List<Practice>): Practice =
        choosePractice(from, dao.allPractices().associate { it.practiceId to it.localDate }, day.toEpochDay())

    suspend fun setPracticeDone(day: LocalDate, done: Boolean) = db.withTransaction {
        dao.practice(day.toString())?.let { dao.upsertPractice(it.copy(doneAt = if (done) millis() else null)) }
    }

    suspend fun setPracticeNote(day: LocalDate, note: String) = db.withTransaction {
        dao.practice(day.toString())?.let { dao.upsertPractice(it.copy(note = note.ifBlank { null })) }
    }

    suspend fun conversation(id: String) = dao.conversation(id)

    fun newConversation(id: String) = millis().let { Conversation(id, clock.now().toLocalDate().toString(), createdAt = it, updatedAt = it) }

    suspend fun saveConversation(conversation: Conversation) = dao.upsertConversation(conversation.copy(updatedAt = millis()))
    suspend fun deleteConversation(id: String) = dao.deleteConversation(id)

    private fun millis() = clock.now().toInstant().toEpochMilli()
    private fun newId() = UUID.randomUUID().toString()
}

class EmpathyBackup @Inject constructor(
    private val db: EmpathyDatabase,
    private val content: EmpathyContent,
    private val catalog: EmotionCatalog,
) : SectionBackup {
    override val key = "empathy"

    override suspend fun export(): JsonElement = BackupJson.encodeToJsonElement(EmpathyData.serializer(), db.dao().exportAll())

    override fun parse(data: JsonElement): ParsedSection {
        val parsed = BackupJson.decodeFromJsonElement(EmpathyData.serializer(), data)
        validate(parsed)
        return ParsedSection { mode ->
            when (mode) {
                ImportMode.REPLACE -> db.dao().replaceAll(parsed)
                ImportMode.MERGE -> db.dao().mergeAll(parsed)
            }
        }
    }

    private fun validate(data: EmpathyData) {
        checkUnique(data.results.map { it.id }, "ситуации")
        checkUnique(data.practices.map { it.localDate }, "дни практики")
        checkUnique(data.conversations.map { it.id }, "разговоры")
        data.results.forEach { result ->
            val scenario = content.scenario(result.scenarioId)
            checkBackup(scenario != null) { "Неизвестная ситуация ${result.scenarioId}" }
            checkBackup(result.needIndex in scenario!!.needs.indices && result.replyIndex in scenario.replies.indices) { "Неверный вариант в ${result.id}" }
            checkBackup(result.feelings.all { catalog.find(it) != null }) { "Неизвестная эмоция в ${result.id}" }
        }
        data.practices.forEach {
            parseBackupDate(it.localDate)
            checkBackup(content.practice(it.practiceId) != null) { "Неизвестное задание ${it.practiceId}" }
        }
        data.conversations.forEach { parseBackupDate(it.localDate) }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class EmpathyModule {
    @Binds
    @IntoSet
    abstract fun backup(impl: EmpathyBackup): SectionBackup

    companion object {
        @Provides
        @Singleton
        fun database(@ApplicationContext context: Context): EmpathyDatabase =
            Room.databaseBuilder(context, EmpathyDatabase::class.java, "empathy.db").build()

        @Provides
        @Singleton
        fun content(@ApplicationContext context: Context): EmpathyContent = loadContent(context)
    }
}

internal fun loadContent(context: Context): EmpathyContent {
    fun read(@RawRes id: Int) = context.resources.openRawResource(id).use { it.readBytes().decodeToString() }
    return EmpathyContent.parse(read(R.raw.scenarios), read(R.raw.practices))
}
