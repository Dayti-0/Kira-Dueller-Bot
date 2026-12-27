package best.spaghetcodes.kira.gametest

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.gui.ReadableCanvas
import best.spaghetcodes.kira.gui.menu.GameMenuHost
import best.spaghetcodes.kira.gui.menu.MenuWindow
import best.spaghetcodes.kira.gui.render.Atlas
import best.spaghetcodes.kira.gui.render.Box
import best.spaghetcodes.kira.gui.render.ScreenScale
import best.spaghetcodes.kira.gui.ui.Clipboard
import best.spaghetcodes.kira.gui.ui.Ui
import best.spaghetcodes.kira.utils.Clock

/** Une copie invisible du menu ouvert, dont on peut lire les textes : elle indique où cliquer dans le vrai. */
class MenuMirror {

    private object NoClipboard : Clipboard {
        override fun read() = ""
        override fun write(text: String) {}
    }

    private val canvas = ReadableCanvas(Atlas())
    private val ui = Ui(canvas, NoClipboard).also { it.isAnimated = false }
    private val window = MenuWindow(ui, GameMenuHost)

    private val scale get() = ScreenScale.of(mc.displayWidth, mc.displayHeight, Kira.settings.interfaceScale)

    /** Clique sur [text] dans le vrai menu, ouvert à la page [page]. */
    fun click(page: String, text: String) {
        draw(page)
        find(text).let { click(it.centerX, it.centerY) }
    }

    /** Clique sur le rond d'un mode, en haut à droite de sa tuile, sur la page d'accueil. */
    fun tick(mode: BotMode) {
        draw("home")
        val step = find(BotMode.OP.displayName).x - find(BotMode.CLASSIC_V2.displayName).x
        find(mode.displayName).let { click(it.x + step - 79f, it.centerY - 7f) }
    }

    private fun draw(page: String) {
        if (window.page.id != page) window.open(window.pages.first { it.id == page })
        repeat(2) {
            ui.begin(mc.displayWidth, mc.displayHeight, scale, Clock.now())
            window.draw()
            ui.end()
        }
    }

    private fun find(text: String): Box {
        val shown = canvas.texts.lastOrNull { it.isVisible && it.text == text }
        return checkNotNull(shown) { "« $text » n'est pas à l'écran : ${canvas.texts.map { it.text }}" }.area
    }

    private fun click(x: Float, y: Float) = RealInput.click((x * scale).toInt(), (y * scale).toInt())
}
