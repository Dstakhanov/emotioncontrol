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
import ru.emotioncontrol.core.time.AppClock
import java.io.File
import java.time.ZonedDateTime

class BackupManagerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private class Fake(override val key: String, var value: String) : SectionBackup {
        var failOn: String? = null
        override suspend fun export(): JsonElement = JsonPrimitive(value)
        override fun parse(data: JsonElement): ParsedSection {
            val text = data.jsonPrimitive.content
            if (text == "плохо") damaged("плохо")
            return ParsedSection {
                // Хуже всего, когда раздел успел измениться и только потом упал.
                value = text
                if (text == failOn) error("сбой записи")
            }
        }
    }

    private val a = Fake("a", "1")
    private val b = Fake("b", "2")
    private val snapshot by lazy { File(folder.root, "snapshot.json") }
    private val manager by lazy { BackupManager(listOf(a, b), snapshot, AppClock { ZonedDateTime.parse("2026-12-24T10:00:00+03:00") }) }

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
    fun `чужие, новые и повреждённые файлы отклоняются`() = runTest {
        val good = manager.export()
        assertEquals(Reason.NOT_A_BACKUP, reason(""))
        assertEquals(Reason.NOT_A_BACKUP, reason("[1, 2]"))
        assertEquals(Reason.NOT_A_BACKUP, reason("{\"format\":\"other\"}"))
        assertEquals(Reason.NOT_A_BACKUP, reason(good.dropLast(10)))
        assertEquals(Reason.NEWER_VERSION, reason(good.replace("\"version\":1", "\"version\":2,\"new\":true")))
        assertEquals(Reason.DAMAGED, reason(good.replace("\"version\":1", "\"version\":1,\"extra\":true")))
        assertEquals(Reason.DAMAGED, reason(good.replace("\"b\":\"2\"", "\"c\":\"2\"")))
        assertEquals(Reason.DAMAGED, reason(good.replace("\"2\"", "\"плохо\"")))
        assertEquals("1" to "2", a.value to b.value)
    }
}
