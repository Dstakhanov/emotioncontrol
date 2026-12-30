package ru.emotioncontrol.core

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.emotioncontrol.core.backup.BackupException
import ru.emotioncontrol.core.backup.BackupException.Reason
import ru.emotioncontrol.core.backup.BackupManager
import ru.emotioncontrol.core.backup.ImportMode
import ru.emotioncontrol.core.backup.ParsedSection
import ru.emotioncontrol.core.backup.SectionBackup
import ru.emotioncontrol.core.backup.damaged
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.emotions.EmotionGroup
import ru.emotioncontrol.core.time.AppClock
import java.io.File
import java.time.ZonedDateTime

class BackupManagerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private class Fake(override val key: String, var value: String) : SectionBackup {
        var failOn: String? = null
        override suspend fun export(): JsonElement = JsonPrimitive(value)
        override fun parse(data: JsonElement, emotions: Set<String>): ParsedSection {
            val text = data.jsonPrimitive.content
            if (text == "плохо") damaged("плохо")
            return ParsedSection {
                // Хуже всего, когда раздел успел измениться и только потом упал.
                value = text
                if (text == failOn) {
                    failOn = null
                    error("сбой записи")
                }
            }
        }
    }

    private val catalog = EmotionCatalog.parse(File("src/main/res/raw/emotions.json").readText())
    private val a = Fake("a", "1")
    private val b = Fake("b", "2")
    private val snapshot by lazy { File(folder.root, "snapshot.json") }
    private val manager by lazy { BackupManager(listOf(a, b), catalog, snapshot, AppClock { ZonedDateTime.parse("2026-12-24T10:00:00+03:00") }) }

    private suspend fun reason(text: String): Reason = try {
        manager.parse(text)
        error("Файл принят")
    } catch (e: BackupException) {
        e.reason
    }

    @Test
    fun `ошибка в одном разделе возвращает все разделы`() = runTest {
        val file = manager.parse(manager.export().replace("\"1\"", "\"новое\"").replace("\"2\"", "\"сломается\""))
        b.failOn = "сломается"
        assertTrue(runCatching { manager.import(file, ImportMode.REPLACE) }.isFailure)
        assertEquals("1" to "2", a.value to b.value)
        assertFalse(snapshot.exists())
    }

    @Test
    fun `прерванный импорт откатывается при следующем запуске`() = runTest {
        snapshot.writeText(manager.export())
        a.value = "половина импорта"
        assertTrue(manager.needsRecovery)
        manager.recover()
        assertEquals("1", a.value)
        assertFalse(manager.needsRecovery)
    }

    @Test
    fun `свои эмоции возвращаются вместе с разделами`() = runTest {
        catalog.add("Азарт перед стартом", EmotionGroup.JOY)
        val file = manager.parse(manager.export())
        val saved = catalog.custom
        catalog.updateCustom { emptyList() }
        catalog.add("Другая", EmotionGroup.SAD)
        manager.import(file, ImportMode.MERGE)
        assertEquals(listOf("Другая", "Азарт перед стартом"), catalog.custom.map { it.title })
        b.failOn = "2"
        assertTrue(runCatching { manager.import(file, ImportMode.REPLACE) }.isFailure)
        assertEquals(2, catalog.custom.size)
        manager.import(file, ImportMode.REPLACE)
        assertEquals(saved, catalog.custom)
    }

    @Test
    fun `файл первой версии читается`() = runTest {
        val old = manager.export().replace("\"version\":2", "\"version\":1").replace("\"custom_emotions\":[],", "")
        assertFalse("custom_emotions" in old)
        a.value = "другое"
        manager.import(manager.parse(old), ImportMode.REPLACE)
        assertEquals("1", a.value)
    }

    @Test
    fun `неверные свои эмоции отклоняются`() = runTest {
        catalog.add("Моя", EmotionGroup.JOY)
        val good = manager.export()
        listOf(
            good.replace("custom-", "joy-"),
            good.replace("\"Моя\"", "\"\""),
            good.replace("\"Моя\"", "\"${"М".repeat(31)}\""),
            good.replace("\"JOY\"", "\"НЕТ\""),
        ).forEach { assertEquals(Reason.DAMAGED, reason(it)) }
    }

    @Test
    fun `чужие, новые и повреждённые файлы отклоняются`() = runTest {
        val good = manager.export()
        assertEquals(Reason.NOT_A_BACKUP, reason(""))
        assertEquals(Reason.NOT_A_BACKUP, reason("[1, 2]"))
        assertEquals(Reason.NOT_A_BACKUP, reason("{\"format\":\"other\"}"))
        assertEquals(Reason.NOT_A_BACKUP, reason(good.dropLast(10)))
        assertEquals(Reason.NEWER_VERSION, reason(good.replace("\"version\":2", "\"version\":3,\"new\":true")))
        assertEquals(Reason.DAMAGED, reason(good.replace("\"version\":2", "\"version\":2,\"extra\":true")))
        assertEquals(Reason.DAMAGED, reason(good.replace("\"b\":\"2\"", "\"c\":\"2\"")))
        assertEquals(Reason.DAMAGED, reason(good.replace("\"2\"", "\"плохо\"")))
        assertEquals("1" to "2", a.value to b.value)
    }
}
