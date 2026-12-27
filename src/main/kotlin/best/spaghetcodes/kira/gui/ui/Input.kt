package best.spaghetcodes.kira.gui.ui

/** Une touche enfoncée. [code] est celui de LWJGL, [char] le caractère tapé s'il y en a un. */
class KeyPress(val code: Int, val char: Char, val isCtrlDown: Boolean = false, val isShiftDown: Boolean = false) {

    /** Vrai pour une lettre, un chiffre ou un signe qui s'écrit. Le « § » sert à Minecraft pour les couleurs. */
    val isPrintable: Boolean
        get() = char >= ' ' && char != '\u007F' && char != '§' && !isCtrlDown
}

/** Ce que le joueur a fait depuis l'image précédente. Les positions sont dans l'unité de l'interface. */
class Input {

    private class Button(val x: Float, val y: Float, val isDown: Boolean)

    /** Les boutons enfoncés et relâchés que l'interface n'a pas encore vus. */
    private val waiting = ArrayDeque<Button>()

    var mouseX = -1f
        private set
    var mouseY = -1f
        private set

    /** Bouton gauche tenu, puis enfoncé ou relâché depuis l'image précédente. */
    var isDown = false
        private set
    var isPressed = false
        private set
    var isReleased = false
        private set

    /** Crans de molette, positifs vers le haut. */
    var wheel = 0f

    val keys = ArrayList<KeyPress>()

    /** Le bouton gauche vient d'être enfoncé, ou relâché, en [x], [y]. */
    fun onButton(x: Float, y: Float, isDown: Boolean) {
        waiting += Button(x, y, isDown)
    }

    /**
     * Début d'une image, la souris est en [x], [y].
     *
     * Un seul clic par image, vu là où il a eu lieu : quand le jeu rame, plusieurs arrivent d'un coup, et la souris
     * est déjà ailleurs.
     */
    fun beginFrame(x: Float, y: Float) {
        mouseX = x
        mouseY = y
        val first = waiting.removeFirstOrNull() ?: return
        see(first)
        val next = waiting.firstOrNull() ?: return
        if (first.isDown && !next.isDown && next.x == first.x && next.y == first.y) see(waiting.removeFirst())
    }

    private fun see(button: Button) {
        mouseX = button.x
        mouseY = button.y
        if (button.isDown) isPressed = true else if (isDown) isReleased = true
        isDown = button.isDown
    }

    /** Le clic a été traité : personne d'autre ne doit le voir. */
    fun consumePress() {
        isPressed = false
    }

    /** L'écran se ferme : un bouton encore enfoncé ne doit pas l'être à la prochaine ouverture. */
    fun reset() {
        waiting.clear()
        isDown = false
        endFrame()
    }

    fun endFrame() {
        isPressed = false
        isReleased = false
        wheel = 0f
        keys.clear()
    }
}
