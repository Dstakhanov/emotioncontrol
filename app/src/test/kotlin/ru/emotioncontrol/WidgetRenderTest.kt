package ru.emotioncontrol

import ru.emotioncontrol.core.emotions.EmotionGroup
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.appwidget.compose
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.emotioncontrol.emotions.data.EntrySource
import ru.emotioncontrol.widget.EmotionWidget
import java.io.File
import java.time.LocalDateTime
import kotlin.random.Random

/** Рисует настоящий виджет во всех состояниях и проверяет, что подписи не обрезаны. Снимки: app/build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ru-w390dp-h844dp-xhdpi")
class WidgetRenderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val groups = listOf("JOY", "CALM", "SAD", "TENSE")

    private fun render(name: String, width: Int, height: Int, state: String = "{}"): View = runBlocking {
        val preferences = mutablePreferencesOf(stringPreferencesKey("state") to state)
        val views = EmotionWidget().compose(context, size = DpSize(width.dp, height.dp), state = preferences)
        val parent = FrameLayout(context)
        val view = views.apply(context, parent)
        parent.addView(view, ViewGroup.LayoutParams(-1, -1))
        val density = context.resources.displayMetrics.density
        val w = (width * density).toInt()
        val h = (height * density).toInt()
        parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { parent.draw(Canvas(it)) }
        File("build/screens/widget-$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        parent
    }

    private fun texts(view: View): List<TextView> = when (view) {
        is TextView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun assertNotClipped(name: String, view: View) = texts(view).filter { it.visibility == View.VISIBLE && it.text.isNotEmpty() }.forEach { text ->
        val layout = text.layout
        val label = "$name: «${text.text}»"
        assertTrue("$label сокращена", "custom" in name || "…" !in text.text)
        assertTrue("$label шире кнопки", (0 until layout.lineCount).all { layout.getEllipsisCount(it) == 0 })
        assertTrue("$label перенесена не там", layout.lineCount == text.text.lines().size)
        assertTrue("$label выше кнопки: ${layout.height} > ${text.height}", layout.height <= text.height + 4)
        val parent = text.parent as View
        assertTrue("$label выходит за кнопку", text.top >= 0 && text.bottom <= parent.height && text.left >= 0 && text.right <= parent.width)
    }

    private fun fill() = runBlocking {
        val random = Random(3)
        val deps = AppEntryPoint.get(context)
        for (back in 0L..13L) {
            if (back in listOf(4L, 9L)) continue
            repeat(3) { deps.entries().add(mapOf(deps.catalog().active.random(random).code to random.nextInt(1, 4)), EntrySource.WIDGET, at = LocalDateTime.now().minusDays(back)) }
        }
    }

    private fun states(): Map<String, String> = buildMap {
        put("groups", "{}")
        put("saved", """{"screen":"SAVED","group":"JOY","saved":{"entryId":"x","code":"engagement","time":"15:30","intensity":2}}""")
        groups.forEach { group ->
            put("emotions-$group", """{"screen":"EMOTIONS","group":"$group"}""")
            put("families-$group", """{"screen":"FAMILIES","group":"$group"}""")
        }
        AppEntryPoint.get(context).catalog().families.forEach { put("family-${it.code}", """{"screen":"FAMILY","group":"${it.group}","family":"${it.code}"}""") }
    }

    @Test
    fun `подписи целы при 4 на 2`() {
        fill()
        states().forEach { (name, state) -> assertNotClipped(name, render(name, 320, 150, state)) }
        render("tall-groups", 320, 220)
    }

    @Test
    fun `подписи целы на самом узком виджете`() {
        fill()
        states().forEach { (name, state) -> assertNotClipped("min-$name", render("min-$name", 250, 110, state)) }
    }

    @Test
    fun `подписи целы при высоте в одну ячейку`() {
        fill()
        listOf(320 to 64, 250 to 48).forEach { (width, height) ->
            val prefix = "row$width"
            assertNotClipped(prefix, render("$prefix-groups", width, height))
            states().filterKeys { it == "saved" }.forEach { (name, state) -> assertNotClipped(prefix, render("$prefix-$name", width, height, state)) }
            groups.forEach { group ->
                (0..17).forEach { page -> assertNotClipped("$prefix-$group-$page", render("$prefix-$group-$page", width, height, """{"screen":"EMOTIONS","group":"$group","page":$page}""")) }
            }
        }
    }

    @Test
    fun `подписи целы при шрифте 200 процентов`() {
        RuntimeEnvironment.setFontScale(2f)
        fill()
        states().forEach { (name, state) -> assertNotClipped("big-$name", render("big-$name", 320, 150, state)) }
    }

    @Test
    fun `тёмная тема`() {
        RuntimeEnvironment.setQualifiers("+night")
        fill()
        states().filterKeys { it in listOf("groups", "saved", "emotions-TENSE") }.forEach { (name, state) -> render("night-$name", 320, 150, state) }
    }

    @Test
    fun `свои эмоции в виджете`() {
        fill()
        val catalog = AppEntryPoint.get(context).catalog()
        val names = listOf("Мандраж перед выступлением", "Щ".repeat(30), "Предпраздничная суета", "Ёрзание") + List(6) { "Своя эмоция ${it + 1}" }
        val code = runBlocking { names.map { catalog.add(it, EmotionGroup.TENSE) }.first().code }
        for ((prefix, size) in mapOf("custom" to (320 to 150), "custom-min" to (250 to 110))) {
            for (page in 0..1) {
                listOf("FAMILIES" to "null", "FAMILY" to "\"custom-TENSE\"").forEach { (screen, family) ->
                    val name = "$prefix-$screen-$page"
                    assertNotClipped(name, render(name, size.first, size.second, """{"screen":"$screen","group":"TENSE","family":$family,"page":$page}"""))
                }
            }
        }
        val saved = """{"screen":"SAVED","group":"TENSE","saved":{"entryId":"x","code":"$code","time":"15:30","intensity":2}}"""
        render("custom-saved", 320, 150, saved)
        // Эмоция исчезла после «Заменить всё»: виджет возвращается к группам.
        runBlocking { catalog.updateCustom { emptyList() } }
        assertTrue(texts(render("custom-gone", 320, 150, saved)).any { it.text.toString() == "Покой" })
    }
}
