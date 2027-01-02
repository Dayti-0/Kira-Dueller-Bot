package best.spaghetcodes.kira.gui.hud

import best.spaghetcodes.kira.bot.BlitzKit
import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.core.Settings
import best.spaghetcodes.kira.gui.icon
import best.spaghetcodes.kira.gui.render.Align
import best.spaghetcodes.kira.gui.render.Box
import best.spaghetcodes.kira.gui.render.Canvas
import best.spaghetcodes.kira.gui.render.FontFace
import best.spaghetcodes.kira.gui.render.Icon
import best.spaghetcodes.kira.gui.render.ScreenScale
import best.spaghetcodes.kira.gui.render.TextStyle
import best.spaghetcodes.kira.gui.render.fade
import best.spaghetcodes.kira.gui.ui.Theme
import best.spaghetcodes.kira.stats.WinLoss
import best.spaghetcodes.kira.utils.Format
import best.spaghetcodes.kira.utils.tr

/** Un chiffre et ce qu'il mesure. */
data class HudCell(val value: String, val label: String)

/** Tout ce qu'affiche le panneau : deux contenus égaux donnent la même image. */
data class HudContent(
    val isRunning: Boolean, val mode: BotMode, val time: String, val cells: List<HudCell>,
    /** Pourquoi le bot s'est arrêté, quand ce n'est pas le joueur qui l'a fait. */
    val stopReason: String?,
    /** Temps de réponse du serveur, ou null tant que le bot ne l'a pas mesuré. */
    val ping: String? = null,
    /** Le kit joué en Blitz, ou un tiret tant qu'il n'est pas choisi. Null dans les autres modes, et à l'arrêt. */
    val kit: String? = null
) {

    /** Lignes en plus entre l'en-tête et les chiffres. */
    val extraLines: Int
        get() = listOfNotNull(kit, stopReason).size

    companion object {
        private const val HOUR_MS = 3_600_000f

        /** Un chiffre ou un nom que le bot ne connaît pas encore. */
        private const val UNKNOWN = "–"

        /** Avant, le nombre de victoires par heure n'a pas de sens. */
        private const val MIN_TIME_FOR_PACE_MS = 5 * 60_000L

        fun of(
            isRunning: Boolean, mode: BotMode, record: WinLoss, runningMs: Long, clicksPerSecond: Int, hasDetails: Boolean,
            stopReason: String? = null, pingMs: Long? = null, kit: BlitzKit? = null
        ): HudContent {
            val cells = arrayListOf(
                HudCell(record.wins.toString(), tr("kira.stats.wins")),
                HudCell(record.losses.toString(), tr("kira.stats.losses")),
                HudCell(Format.percent(record.winRate), tr("kira.hud.winRate"))
            )
            if (hasDetails) {
                val pace = if (runningMs < MIN_TIME_FOR_PACE_MS) UNKNOWN else Format.number(record.wins * HOUR_MS / runningMs)
                cells += HudCell(Format.ratio(record.ratio), tr("kira.hud.ratio"))
                cells += HudCell(pace, tr("kira.hud.winsPerHour"))
                cells += HudCell(clicksPerSecond.toString(), tr("kira.hud.clicks"))
            }
            val ping = pingMs?.takeIf { isRunning }?.let { tr("kira.hud.ping", it) }
            val kitName = if (isRunning && mode == BotMode.BLITZ) kit?.let { tr("kira.kit.${it.key}") } ?: UNKNOWN else null
            return HudContent(isRunning, mode, Format.duration(runningMs), cells, stopReason, ping, kitName)
        }
    }
}

/** Le panneau affiché en jeu : l'état du bot et la session, trois chiffres par ligne. */
object HudPanel {

    private const val WIDTH = 198f
    private const val HEADER_HEIGHT = 27f
    private const val LINE_HEIGHT = 18f
    private const val ROW_HEIGHT = 35f
    private const val BOTTOM = 4f
    private const val CELLS_PER_ROW = 3
    private const val SCREEN_MARGIN = 6f
    private const val BACKGROUND = 0xC20A0D16.toInt()
    private const val BORDER = 0x22FFFFFF
    private const val PING_GAP = 6f

    /** Plus discret que la durée, à côté. */
    private val PING = Theme.TEXT_FAINT.fade(0.8f)

    /** Échelle du panneau quand « Taille de l'affichage » est à 100 %. À 1, il était trop petit. */
    const val NORMAL_SCALE = 1.2f

    private val VALUE = TextStyle(FontFace.SEMIBOLD, 14f)
    private val LABEL = TextStyle(FontFace.MEDIUM, 10f)

    /** Pixels par unité du panneau. */
    fun scale(pixelWidth: Int, pixelHeight: Int, settings: Settings): Float =
        ScreenScale.of(pixelWidth, pixelHeight) * NORMAL_SCALE * settings.hudScale

    private fun height(hasDetails: Boolean, extraLines: Int) =
        HEADER_HEIGHT + extraLines * LINE_HEIGHT + (if (hasDetails) 2 else 1) * ROW_HEIGHT + BOTTOM

    /**
     * Place du panneau sur un écran de cette taille, dans ses propres unités. `hudX` et `hudY` partagent
     * l'espace libre : 0 à gauche ou en haut, 1 à droite ou en bas. Il ne sort donc jamais de l'écran.
     *
     * @param extraLines celles de [HudContent.extraLines], qui agrandissent le panneau
     */
    fun place(width: Float, height: Float, settings: Settings, extraLines: Int = 0): Box {
        val panelHeight = height(settings.hudDetails, extraLines)
        return Box(
            SCREEN_MARGIN + settings.hudX.coerceIn(0f, 1f) * freeSpace(width, WIDTH),
            SCREEN_MARGIN + settings.hudY.coerceIn(0f, 1f) * freeSpace(height, panelHeight),
            WIDTH, panelHeight
        )
    }

    /** Déplace le panneau pour que son coin en haut à gauche soit à ce point, ou au plus près. */
    fun moveTo(x: Float, y: Float, width: Float, height: Float, settings: Settings, extraLines: Int = 0) {
        settings.hudX = share(x, freeSpace(width, WIDTH))
        settings.hudY = share(y, freeSpace(height, height(settings.hudDetails, extraLines)))
    }

    private fun freeSpace(screen: Float, panel: Float) = maxOf(0f, screen - panel - 2 * SCREEN_MARGIN)

    private fun share(position: Float, free: Float) = if (free == 0f) 0f else ((position - SCREEN_MARGIN) / free).coerceIn(0f, 1f)

    fun draw(canvas: Canvas, box: Box, content: HudContent) {
        canvas.roundRect(box, 9f, BACKGROUND)
        canvas.outline(box, 9f, BORDER)

        val headerY = box.y + HEADER_HEIGHT / 2 + 2f
        canvas.icon(content.mode.icon, box.x + 17f, headerY, 13f, if (content.isRunning) Theme.ACCENT else Theme.TEXT_FAINT)
        canvas.text(content.mode.displayName, box.x + 29f, headerY, Theme.SMALL, Theme.TEXT)
        val time = if (content.isRunning) content.time else tr("kira.status.stopped")
        canvas.text(time, box.right - 11f, headerY, Theme.SMALL, Theme.TEXT_SOFT, Align.RIGHT)
        if (content.ping != null) {
            val pingX = box.right - 11f - canvas.textWidth(time, Theme.SMALL) - PING_GAP
            canvas.text(content.ping, pingX, headerY, LABEL, PING, Align.RIGHT)
        }

        var cellsY = box.y + HEADER_HEIGHT
        if (content.kit != null) {
            val kitY = cellsY + LINE_HEIGHT / 2 - 2f
            canvas.text(tr("kira.hud.kit"), box.x + 29f, kitY, Theme.SMALL, Theme.TEXT_SOFT)
            canvas.text(content.kit, box.right - 11f, kitY, Theme.SMALL, Theme.TEXT, Align.RIGHT)
            cellsY += LINE_HEIGHT
        }
        if (content.stopReason != null) {
            val reasonY = cellsY + LINE_HEIGHT / 2 - 2f
            canvas.icon(Icon.INFO, box.x + 17f, reasonY, 12f, Theme.WARNING)
            canvas.text(content.stopReason, box.x + 29f, reasonY, LABEL, Theme.WARNING, maxWidth = box.width - 40f)
            cellsY += LINE_HEIGHT
        }

        val cellWidth = (box.width - 12f) / CELLS_PER_ROW
        content.cells.forEachIndexed { i, cell ->
            val centerX = box.x + 6f + (i % CELLS_PER_ROW + 0.5f) * cellWidth
            val y = cellsY + i / CELLS_PER_ROW * ROW_HEIGHT
            canvas.text(cell.value, centerX, y + 11f, VALUE, Theme.TEXT, Align.CENTER, cellWidth)
            canvas.text(cell.label, centerX, y + 25f, LABEL, Theme.TEXT_SOFT, Align.CENTER, cellWidth - 2f)
        }
    }
}
