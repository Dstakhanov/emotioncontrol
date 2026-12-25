package ru.emotioncontrol

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.emotioncontrol.emotions.data.EntrySource
import java.io.File
import java.time.LocalDateTime
import kotlin.random.Random

/** Запускает настоящее приложение и умеет сохранять снимки экрана в app/build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ru-w390dp-h844dp-xhdpi")
abstract class AppTestBase {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    protected val access: AppEntryPoint
        get() = AppEntryPoint.get(ApplicationProvider.getApplicationContext())

    /** Ждёт в реальном времени и прокручивает главный поток: rule.waitUntil этого в Robolectric не делает. */
    protected fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000
        while (true) {
            rule.waitForIdle()
            if (condition()) return
            check(System.nanoTime() < deadline) { "Условие не выполнилось за 10 секунд" }
            Thread.sleep(20)
        }
    }

    protected fun awaitText(text: String, substring: Boolean = false) = await { rule.onAllNodesWithText(text, substring).fetchSemanticsNodes().isNotEmpty() }

    protected fun shot(name: String, root: Int = 0) {
        rule.waitForIdle()
        // Рисуем окно сами: captureToImage в Robolectric не видит панели и диалоги.
        val view = (rule.onAllNodes(isRoot())[root].fetchSemanticsNode().root as ViewRootForTest).view.rootView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Правдоподобные записи за два месяца, часть дней пустая. */
    protected fun demoEntries() = runBlocking {
        val random = Random(7)
        val now = LocalDateTime.now()
        for (back in 0L..50L) {
            if (back > 0 && random.nextInt(6) == 0) continue
            repeat(random.nextInt(1, 5)) { index ->
                val emotions = List(random.nextInt(1, 3)) { access.catalog().active.random(random).code to random.nextInt(1, 4) }.toMap()
                val note = if (index == 0) "Созвон с заказчиком, потом прогулка" else null
                access.entries().add(emotions, EntrySource.APP, note, now.minusDays(back).minusMinutes(index * 47L))
            }
        }
    }
}
