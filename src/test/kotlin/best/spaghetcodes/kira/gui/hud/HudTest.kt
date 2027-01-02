package best.spaghetcodes.kira.gui.hud

import best.spaghetcodes.kira.bot.BlitzKit
import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.core.DefaultSettings
import best.spaghetcodes.kira.gui.ReadableCanvas
import best.spaghetcodes.kira.gui.TestTexts
import best.spaghetcodes.kira.gui.menu.MenuRobot
import best.spaghetcodes.kira.gui.render.Atlas
import best.spaghetcodes.kira.gui.render.Box
import best.spaghetcodes.kira.gui.render.ScreenScale
import best.spaghetcodes.kira.gui.ui.Ui
import best.spaghetcodes.kira.stats.WinLoss
import best.spaghetcodes.kira.utils.Format
import best.spaghetcodes.kira.utils.tr
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HudTest {

    private val settings = DefaultSettings()
    private val width = 1920
    private val height = 1080

    @BeforeTest
    fun useFrench() = TestTexts.use("fr_FR")

    private fun content(runningMs: Long, hasDetails: Boolean = true) =
        HudContent.of(true, BotMode.CLASSIC_V2, WinLoss(12, 8), runningMs, 16, hasDetails)

    /** Place du panneau à l'écran, en pixels. */
    private fun shown(): Box {
        val scale = HudPanel.scale(width, height, settings)
        val box = HudPanel.place(width / scale, height / scale, settings)
        return Box(box.x * scale, box.y * scale, box.width * scale, box.height * scale)
    }

    @Test
    fun `the size follows the screen and the setting`() {
        assertEquals(1.2f, HudPanel.scale(854, 480, settings))
        assertEquals(1.5f, HudPanel.scale(width, height, settings))
        settings.hudScale = 2f
        assertEquals(3f, HudPanel.scale(width, height, settings))
    }

    @Test
    fun `the panel never leaves the screen`() {
        for (screenWidth in listOf(300f, 854f, 1536f)) for (x in listOf(-1f, 0f, 0.4f, 1f, 7f)) {
            settings.hudX = x
            settings.hudY = x
            val box = HudPanel.place(screenWidth, 480f, settings)
            assertTrue(box.x >= 0f && box.right <= screenWidth && box.y >= 0f && box.bottom <= 480f, "$x sur $screenWidth : $box")
        }
    }

    @Test
    fun `the panel stays where it is put`() {
        HudPanel.moveTo(200f, 90f, 1536f, 864f, settings)
        val box = HudPanel.place(1536f, 864f, settings)
        assertEquals(200f, box.x, 0.01f)
        assertEquals(90f, box.y, 0.01f)

        // Dans un coin, il y reste quand la fenêtre change de taille
        HudPanel.moveTo(5000f, 5000f, 1536f, 864f, settings)
        val small = HudPanel.place(854f, 480f, settings)
        assertEquals(854f - 6f, small.right, 0.01f)
        assertEquals(480f - 6f, small.bottom, 0.01f)
    }

    @Test
    fun `wins per hour wait until they mean something`() {
        fun pace(runningMs: Long) = content(runningMs).cells.first { it.label == "Par heure" }.value
        assertEquals("–", pace(4 * 60_000))
        assertEquals("24", pace(30 * 60_000))
    }

    @Test
    fun `every text fits in the panel`() {
        for (language in TestTexts.LANGUAGES) {
            TestTexts.use(language)
            val canvas = ReadableCanvas(Atlas())
            val reasons = TestTexts.read(language).filterKeys { it.startsWith("kira.stop.") }.values
            for (hasDetails in listOf(true, false)) for (reason in reasons + null) {
                canvas.begin(width, height, HudPanel.scale(width, height, settings))
                settings.hudDetails = hasDetails
                val record = WinLoss(1234, 987)
                val content = HudContent.of(reason == null, BotMode.CLASSIC_V2, record, 36_000_000, 19, hasDetails, reason)
                val box = HudPanel.place(canvas.width, canvas.height, settings, content.extraLines)
                HudPanel.draw(canvas, box, content)
                assertEquals(emptyList(), canvas.texts.filter { it.isCut }.map { it.text }, language)
                assertTrue(canvas.texts.all { it.area.x >= box.x && it.area.right <= box.right && it.area.bottom <= box.bottom }, language)
            }
        }
    }

    @Test
    fun `the ping is written between the mode and the time, once it is measured`() {
        val canvas = ReadableCanvas(Atlas())
        val time = Format.duration(45_240_000)
        fun header(mode: BotMode, isRunning: Boolean, pingMs: Long?): List<Pair<String, Box>> {
            canvas.begin(width, height, HudPanel.scale(width, height, settings))
            val content = HudContent.of(isRunning, mode, WinLoss(12, 8), 45_240_000, 16, hasDetails = false, pingMs = pingMs)
            HudPanel.draw(canvas, HudPanel.place(canvas.width, canvas.height, settings), content)
            return canvas.texts.sortedBy { it.area.centerY }.take(if (pingMs != null && isRunning) 3 else 2).sortedBy { it.area.x }.map { it.text to it.area }
        }
        for (mode in BotMode.values()) {
            val texts = header(mode, isRunning = true, pingMs = 488)
            assertEquals(listOf(mode.displayName, tr("kira.hud.ping", 488), time), texts.map { it.first })
            texts.zipWithNext { a, b -> assertTrue(b.second.x - a.second.right >= 5f, "${a.first} touche ${b.first}") }
        }
        assertEquals(listOf("Classic", time), header(BotMode.CLASSIC, isRunning = true, pingMs = null).map { it.first })
        assertEquals(listOf("Classic", "À l'arrêt"), header(BotMode.CLASSIC, isRunning = false, pingMs = 160).map { it.first })
    }

    @Test
    fun `the panel says why the bot stopped, right under its state`() {
        fun texts(reason: String?): List<String> {
            val canvas = ReadableCanvas(Atlas())
            canvas.begin(width, height, HudPanel.scale(width, height, settings))
            val content = HudContent.of(false, BotMode.CLASSIC, WinLoss(12, 8), 3_600_000, 0, hasDetails = true, stopReason = reason)
            HudPanel.draw(canvas, HudPanel.place(canvas.width, canvas.height, settings, content.extraLines), content)
            return canvas.texts.sortedBy { it.area.centerY }.map { it.text }
        }
        assertEquals(setOf("Classic", "À l'arrêt"), texts("15 défaites de suite").take(2).toSet())
        assertEquals("15 défaites de suite", texts("15 défaites de suite")[2])
        assertEquals(texts(null), texts("15 défaites de suite") - "15 défaites de suite")
    }

    @Test
    fun `in Blitz, the panel names the kit under the mode`() {
        fun lines(mode: BotMode, kit: BlitzKit?, isRunning: Boolean = true): List<String> {
            val canvas = ReadableCanvas(Atlas())
            canvas.begin(width, height, HudPanel.scale(width, height, settings))
            val content = HudContent.of(isRunning, mode, WinLoss(4, 0), 120_000, 0, hasDetails = true, pingMs = 193, kit = kit)
            val box = HudPanel.place(canvas.width, canvas.height, settings, content.extraLines)
            HudPanel.draw(canvas, box, content)
            assertTrue(canvas.texts.all { it.area.bottom <= box.bottom })
            return canvas.texts.sortedBy { it.area.centerY }.map { it.text }
        }
        assertEquals(setOf("Kit", "Pêcheur"), lines(BotMode.BLITZ, BlitzKit.FISHERMAN).subList(3, 5).toSet())
        assertEquals(setOf("Kit", "–"), lines(BotMode.BLITZ, null).subList(3, 5).toSet())
        assertFalse("Kit" in lines(BotMode.CLASSIC, null))
        assertFalse("Kit" in lines(BotMode.BLITZ, null, isRunning = false))
    }

    @Test
    fun `every kit name fits next to its label`() {
        for (language in TestTexts.LANGUAGES) {
            TestTexts.use(language)
            val canvas = ReadableCanvas(Atlas())
            for (kit in BlitzKit.values()) {
                canvas.begin(width, height, HudPanel.scale(width, height, settings))
                val content = HudContent.of(true, BotMode.BLITZ, WinLoss(4, 0), 120_000, 0, hasDetails = true, kit = kit)
                HudPanel.draw(canvas, HudPanel.place(canvas.width, canvas.height, settings, content.extraLines), content)
                val (label, name) = listOf(tr("kira.hud.kit"), tr("kira.kit.${kit.key}")).map { text -> canvas.texts.first { it.text == text }.area }
                assertTrue(name.x - label.right >= 5f, "$language : $kit")
            }
        }
    }

    @Test
    fun `at the bottom of the screen, the panel grows upwards`() {
        settings.hudY = 1f
        val (plain, longer) = listOf(0, 1).map { HudPanel.place(854f, 480f, settings, extraLines = it) }
        assertTrue(longer.height > plain.height)
        assertEquals(plain.bottom, longer.bottom, 0.01f)
    }

    // --- Éditeur

    private inner class Editor {
        val scale = ScreenScale.of(width, height)
        var isClosed = false
        val canvas = ReadableCanvas(Atlas())
        val ui = Ui(canvas, MenuRobot.MemoryClipboard).apply { isAnimated = false }
        val editor = HudEditor(ui, settings) { isClosed = true }
        private var now = 0L
        private var mouseX = -1f
        private var mouseY = -1f

        fun frame() {
            now += 16
            ui.input.beginFrame(mouseX, mouseY)
            ui.begin(width, height, scale, now)
            editor.draw(width, height)
            ui.end()
        }

        fun moveTo(x: Float, y: Float) {
            mouseX = x
            mouseY = y
            frame()
        }

        fun drag(fromX: Float, fromY: Float, toX: Float, toY: Float) {
            moveTo(fromX, fromY)
            ui.input.onButton(mouseX, mouseY, isDown = true)
            frame()
            moveTo(toX, toY)
            ui.input.onButton(mouseX, mouseY, isDown = false)
            frame()
        }

        fun click(text: String) {
            frame()
            val area = canvas.texts.first { it.text == text }.area
            drag(area.centerX, area.centerY, area.centerX, area.centerY)
        }
    }

    @Test
    fun `the panel follows the mouse`() {
        val before = shown()
        val editor = Editor()
        editor.drag(20f, 20f, 320f, 140f)
        assertEquals(before.x + 300f * editor.scale, shown().x, 0.5f)
        assertEquals(before.y + 120f * editor.scale, shown().y, 0.5f)
    }

    @Test
    fun `the panel snaps to the middle of the screen`() {
        // À quatre unités du milieu, il s'y place de lui-même
        val editor = Editor()
        editor.drag(20f, 20f, 20f + (width / 2f - shown().centerX) / editor.scale + 4f, 140f)
        assertEquals(width / 2f, shown().centerX, 0.1f)
    }

    @Test
    fun `the wheel changes the size, within limits`() {
        val editor = Editor()
        fun wheel(notches: Float) {
            editor.moveTo(20f, 20f)
            editor.ui.input.wheel = notches
            editor.frame()
        }
        wheel(1f)
        assertEquals(1.1f, settings.hudScale, 0.001f)
        repeat(20) { wheel(1f) }
        assertEquals(2f, settings.hudScale)
        repeat(30) { wheel(-1f) }
        assertEquals(0.5f, settings.hudScale)
    }

    @Test
    fun `the editor resets the panel and closes`() {
        settings.hudX = 0.5f
        settings.hudScale = 1.6f
        val editor = Editor()
        editor.click("Réinitialiser")
        assertEquals(listOf(0f, 0f, 1f), listOf(settings.hudX, settings.hudY, settings.hudScale))
        assertFalse(editor.isClosed)
        editor.click("Terminé")
        assertTrue(editor.isClosed)
    }
}
