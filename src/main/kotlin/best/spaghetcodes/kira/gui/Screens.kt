package best.spaghetcodes.kira.gui

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.Bot
import best.spaghetcodes.kira.core.KeyBindings
import best.spaghetcodes.kira.core.KiraLog
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.gui.hud.Hud
import best.spaghetcodes.kira.gui.hud.HudEditor
import best.spaghetcodes.kira.gui.menu.GameMenuHost
import best.spaghetcodes.kira.gui.menu.MenuWindow
import best.spaghetcodes.kira.gui.render.Atlas
import best.spaghetcodes.kira.gui.render.Canvas
import best.spaghetcodes.kira.gui.render.GlRenderer
import best.spaghetcodes.kira.gui.render.ScreenScale
import best.spaghetcodes.kira.gui.ui.Clipboard
import best.spaghetcodes.kira.gui.ui.KeyPress
import best.spaghetcodes.kira.gui.ui.Ui
import best.spaghetcodes.kira.utils.Chat
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.Tasks
import net.minecraft.client.audio.PositionedSoundRecord
import net.minecraft.client.gui.GuiScreen
import net.minecraft.util.ResourceLocation
import org.lwjgl.input.Keyboard
import org.lwjgl.input.Mouse

/** Ouvre les écrans du mod. */
object Screens {

    /** Les textes, les icônes et les formes de toute l'interface, partagés par le menu et l'affichage en jeu. */
    val atlas = Atlas()

    /** Le même d'une ouverture à l'autre : on retrouve la page où l'on était. */
    private val menu by lazy { MenuScreen() }

    /** L'éditeur montre lui-même le panneau qu'il déplace. */
    val isEditingHud: Boolean
        get() = mc.currentScreen is HudEditorScreen

    fun openMenu() = open { menu }

    /** L'éditeur ramène ensuite là d'où il a été ouvert : le menu, ou le jeu. */
    fun openHudEditor() {
        val parent = mc.currentScreen as? MenuScreen
        open { HudEditorScreen(parent) }
    }

    /** Attend l'image suivante : le chat se ferme tout seul après une commande, et fermerait le menu avec lui. */
    private fun open(screen: () -> GuiScreen) {
        Tasks.client.post { mc.displayGuiScreen(screen()) }
    }
}

/** Relie un écran de Minecraft à l'interface du mod : souris, clavier, affichage. */
private abstract class KiraScreen : GuiScreen() {

    protected val ui = Ui(Canvas(Screens.atlas), GameClipboard).also { it.clickSound = ::playClick }

    private val scale: Float
        get() = ScreenScale.of(mc.displayWidth, mc.displayHeight, Kira.settings.interfaceScale)

    protected abstract fun drawUi()

    protected abstract fun onKey(key: KeyPress)

    override fun initGui() {
        Keyboard.enableRepeatEvents(true)
    }

    override fun onGuiClosed() {
        Keyboard.enableRepeatEvents(false)
        ui.input.reset()
    }

    /** Le bot continue de jouer pendant qu'on règle quelque chose. */
    override fun doesGuiPauseGame() = false

    override fun drawScreen(mouseX: Int, mouseY: Int, partialTicks: Float) {
        ui.input.beginFrame(toUiX(Mouse.getX()), toUiY(Mouse.getY()))
        ui.isAnimated = Kira.settings.interfaceAnimations
        try {
            ui.begin(mc.displayWidth, mc.displayHeight, scale, Clock.now())
            drawUi()
            ui.end()
        } catch (e: Exception) {
            // Mieux vaut perdre le menu que la partie en cours
            KiraLog.error("Erreur d'affichage, écran fermé", e)
            Chat.warn("kira.msg.screenError")
            mc.displayGuiScreen(null)
            return
        }
        GlRenderer.draw(ui.canvas.list, Screens.atlas)
    }

    override fun handleMouseInput() {
        ui.input.wheel += Mouse.getEventDWheel() / WHEEL_NOTCH
        if (Mouse.getEventButton() != LEFT_BUTTON) return
        ui.input.onButton(toUiX(Mouse.getEventX()), toUiY(Mouse.getEventY()), Mouse.getEventButtonState())
    }

    private fun toUiX(x: Int): Float = (x + 0.5f) / scale

    /** LWJGL compte la hauteur depuis le bas de la fenêtre. */
    private fun toUiY(y: Int): Float = (mc.displayHeight - y - 0.5f) / scale

    override fun handleKeyboardInput() {
        val char = Keyboard.getEventCharacter()
        val code = Keyboard.getEventKey()
        // Certaines lettres accentuées arrivent sans touche associée
        if (Keyboard.getEventKeyState() || (code == Keyboard.KEY_NONE && char >= ' ')) {
            // Sous Windows, Alt Gr est vu comme Ctrl + Alt : il sert à écrire « @ » ou « # »
            onKey(KeyPress(code, char, isCtrlKeyDown() && !isAltKeyDown(), isShiftKeyDown()))
        }
        mc.dispatchKeypresses()
    }

    private fun playClick() =
        mc.soundHandler.playSound(PositionedSoundRecord.create(ResourceLocation("gui.button.press"), 1f))

    private companion object {
        const val LEFT_BUTTON = 0
        const val WHEEL_NOTCH = 120f
    }
}

private class MenuScreen : KiraScreen() {
    private val window = MenuWindow(ui, GameMenuHost)

    override fun initGui() {
        super.initGui()
        window.onOpen()
    }

    override fun onGuiClosed() {
        super.onGuiClosed()
        window.onClose()
    }

    override fun drawUi() = window.draw()

    override fun onKey(key: KeyPress) {
        val isMenuKey = key.code == KeyBindings.openMenu.keyCode && key.code != Keyboard.KEY_NONE
        if (isMenuKey && ui.editor == null) GameMenuHost.close() else window.onKey(key)
    }
}

private class HudEditorScreen(private val parent: GuiScreen?) : KiraScreen() {
    private val editor = HudEditor(ui, Kira.settings, ::close)

    override fun onGuiClosed() {
        super.onGuiClosed()
        Kira.settings.save()
    }

    override fun drawUi() {
        Hud.draw()
        editor.draw(mc.displayWidth, mc.displayHeight, hasReason = Bot.stopReason != null)
    }

    override fun onKey(key: KeyPress) {
        if (key.code == Keyboard.KEY_ESCAPE) close()
    }

    private fun close() = mc.displayGuiScreen(parent)
}

private object GameClipboard : Clipboard {
    override fun read(): String = GuiScreen.getClipboardString()
    override fun write(text: String) = GuiScreen.setClipboardString(text)
}
