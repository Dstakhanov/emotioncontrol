package ru.emotioncontrol.core

import ru.emotioncontrol.core.emotions.CustomEmotionStore
import ru.emotioncontrol.core.emotions.CustomEmotionFile
import ru.emotioncontrol.core.emotions.CustomEmotion
import org.junit.rules.TemporaryFolder
import org.junit.Rule
import kotlinx.coroutines.test.runTest
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.emotioncontrol.core.emotions.EmotionCatalog
import ru.emotioncontrol.core.emotions.EmotionGroup
import java.io.File

class EmotionCatalogTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val catalog = EmotionCatalog.parse(File("src/main/res/raw/emotions.json").readText())

    @Test
    fun `148 эмоций распределены по группам как в ТЗ`() {
        assertEquals(148, catalog.active.size)
        assertEquals(
            mapOf(EmotionGroup.JOY to 36, EmotionGroup.CALM to 23, EmotionGroup.SAD to 36, EmotionGroup.TENSE to 53),
            EmotionGroup.entries.associateWith { catalog.ofGroup(it).size },
        )
        assertEquals(listOf(6, 4, 6, 8), EmotionGroup.entries.map { catalog.familiesOf(it).size })
    }

    @Test
    fun `коды уникальны, семейства не больше 8 и лежат в своей группе`() {
        assertEquals(catalog.all.size, catalog.all.map { it.code }.toSet().size)
        catalog.families.forEach { family ->
            val emotions = catalog.ofFamily(family.code)
            assertTrue(family.code, emotions.size in 1..8)
            assertTrue(family.code, emotions.all { it.group == family.group })
        }
        assertEquals(148, catalog.families.sumOf { catalog.ofFamily(it.code).size })
    }

    @Test
    fun `в каждой группе 7 стартовых эмоций`() {
        EmotionGroup.entries.forEach { assertEquals(it.name, 7, catalog.starters(it).size) }
    }

    @Test
    fun `архивные эмоции видны по коду, но не выбираются`() {
        listOf("trust", "confidence", "focus", "overload", "coziness").forEach { code ->
            assertTrue(catalog.find(code)!!.archived)
            assertFalse(catalog.active.any { it.code == code })
        }
        assertTrue(catalog.search("Уют").none { it.code == "coziness" })
    }

    @Test
    fun `поиск не различает регистр и ё`() {
        assertTrue(catalog.search("увлечённость").any { it.code == "absorption" })
        assertTrue(catalog.search("ПЛЕНЕН").any { it.code == "charm" })
        assertTrue(catalog.search("  ").isEmpty())
    }

    @Test
    fun `частые дополняются стартовыми без повторов`() {
        val result = catalog.frequent(EmotionGroup.CALM, mapOf("respect" to 5, "calm" to 2, "joy" to 9))
        assertEquals(listOf("respect", "calm"), result.take(2).map { it.code })
        assertEquals(7, result.toSet().size)
        assertTrue(result.all { it.group == EmotionGroup.CALM })
        assertEquals(catalog.starters(EmotionGroup.CALM), catalog.frequent(EmotionGroup.CALM, emptyMap()))
    }

    private val file by lazy { File(folder.root, "custom.json") }
    private fun withFile() = EmotionCatalog.parse(File("src/main/res/raw/emotions.json").readText(), CustomEmotionFile(file))

    @Test
    fun `своя эмоция попадает в словарь и остаётся после перезапуска`() = runTest {
        val added = withFile().add("  лёгкий   азарт ", EmotionGroup.JOY)
        assertEquals("Лёгкий азарт", added.title)
        val restarted = withFile()
        assertEquals(added, restarted.find(added.code))
        assertEquals(149, restarted.active.size)
        assertTrue(added in restarted.ofGroup(EmotionGroup.JOY))
        assertEquals(listOf(added), restarted.search("легкий"))
        assertEquals(listOf(added), restarted.ofFamily(restarted.familiesOf(EmotionGroup.JOY).first().code))
        assertEquals(4, restarted.familiesOf(EmotionGroup.CALM).size)
        assertEquals(added, restarted.frequent(EmotionGroup.JOY, mapOf(added.code to 1)).first())
    }

    @Test
    fun `вторая такая же эмоция не появляется`() = runTest {
        val catalog = withFile()
        assertEquals("anxiety", catalog.add(" тревога", EmotionGroup.JOY).code)
        val first = catalog.add("Ёрзание", EmotionGroup.TENSE)
        assertEquals(first, catalog.add("ерзание", EmotionGroup.SAD))
        assertEquals(1, catalog.custom.size)
    }

    @Test
    fun `пустое и слишком длинное название не принимается`() = runTest {
        listOf("  ", "а".repeat(31)).forEach { assertTrue(runCatching { catalog.add(it, EmotionGroup.JOY) }.isFailure) }
        assertTrue(catalog.custom.isEmpty())
    }

    @Test
    fun `сбой записи не меняет словарь`() = runTest {
        val broken = EmotionCatalog.parse(File("src/main/res/raw/emotions.json").readText(), object : CustomEmotionStore {
            override fun load() = emptyList<CustomEmotion>()
            override fun save(emotions: List<CustomEmotion>) = throw IOException("нет места")
        })
        assertTrue(runCatching { broken.add("Моя", EmotionGroup.JOY) }.exceptionOrNull() is IOException)
        assertTrue(broken.custom.isEmpty())
    }
}
