package best.spaghetcodes.kira.gui.hud

import best.spaghetcodes.kira.gui.render.Box
import best.spaghetcodes.kira.gui.render.Canvas
import best.spaghetcodes.kira.gui.render.HeartLayer
import best.spaghetcodes.kira.gui.render.ScreenScale
import best.spaghetcodes.kira.gui.render.fade
import best.spaghetcodes.kira.gui.render.mix
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Les cœurs de la caméra cinématique, au milieu du bas de l'écran. [LifeMotion] les anime. */
object LifeBar {

    private const val SIZE = 20f
    private const val PITCH = 23f
    private const val GOLD_GAP = 9f
    private const val PADDING = 13f
    private const val HEIGHT = 38f
    private const val FROM_BOTTOM = 18f

    private const val BACKGROUND = 0x8C0A0D16.toInt()
    private const val BORDER = 0x1EFFFFFF

    private const val EMPTY_TOP = 0xE0252B3C.toInt()
    private const val EMPTY_BOTTOM = 0xE0181C29.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val BLACK = 0xFF000000.toInt()
    private const val LOST = 0xFFFFE3E1.toInt()

    /** Une matière : le haut, le bas et la lueur d'un cœur plein. */
    private class Tint(val top: Int, val bottom: Int, val glow: Int) {
        fun towards(other: Tint, amount: Double) = amount.toFloat().let {
            Tint(mix(top, other.top, it), mix(bottom, other.bottom, it), mix(glow, other.glow, it))
        }
    }

    private val RED = Tint(0xFFFF5B62.toInt(), 0xFFC8102E.toInt(), 0xFFFF2B3D.toInt())
    private val GOLD = Tint(0xFFFFE07A.toInt(), 0xFFF09A16.toInt(), 0xFFFFB52E.toInt())
    private val POISON = Tint(0xFFB6DB5A.toInt(), 0xFF5F8A1E.toInt(), 0xFF9CCB3B.toInt())
    private val WITHER = Tint(0xFF77708A.toInt(), 0xFF3B3549.toInt(), 0xFF8A7FA8.toInt())

    fun scale(pixelWidth: Int, pixelHeight: Int): Float = ScreenScale.of(pixelWidth, pixelHeight) * HudPanel.NORMAL_SCALE

    /** Place du panneau : il s'élargit quand des cœurs jaunes arrivent, et reste centré. */
    fun place(canvas: Canvas, motion: LifeMotion): Box {
        val pitch = pitch(canvas)
        val wanted = motion.hearts * pitch + goldWidth(motion, pitch) - (pitch - SIZE) + 2 * PADDING
        // Dans une toute petite fenêtre, une rangée énorme dépasserait de l'écran
        val width = minOf(wanted, canvas.width - 8f)
        return Box((canvas.width - width) / 2, canvas.height - FROM_BOTTOM - HEIGHT, width, HEIGHT)
    }

    /** Un nombre entier de pixels entre deux cœurs, pour qu'ils soient tous espacés pareil. */
    private fun pitch(canvas: Canvas) = (PITCH * canvas.scale).roundToInt() / canvas.scale

    private fun goldHearts(motion: LifeMotion) = ceil(motion.gold / motion.perHeart - 0.05).toInt().coerceIn(0, LifeMotion.MOST_HEARTS)

    private fun goldWidth(motion: LifeMotion, pitch: Float): Float {
        val hearts = (motion.gold / motion.perHeart).toFloat().coerceIn(0f, LifeMotion.MOST_HEARTS.toFloat())
        return hearts * pitch + GOLD_GAP * minOf(hearts, 1f)
    }

    fun draw(canvas: Canvas, motion: LifeMotion) {
        val box = place(canvas, motion)
        val danger = (motion.danger * (0.35 + 0.65 * motion.beat)).toFloat()
        if (danger > 0) canvas.glow(box, HEIGHT / 2, 16f, RED.glow.fade(0.55f * danger))
        canvas.roundRect(box, HEIGHT / 2, BACKGROUND)
        canvas.outline(box, HEIGHT / 2, mix(BORDER, RED.glow.fade(0.8f), danger))

        val tint = RED.towards(POISON, motion.poison).towards(WITHER, motion.wither)
        val pitch = pitch(canvas)
        // Tous partent du même pixel, sinon leur écart changerait quand le panneau s'élargit
        val first = ((box.x + PADDING + SIZE / 2 + 2f * motion.shake.toFloat()) * canvas.scale).roundToInt() / canvas.scale
        for (i in 0 until motion.hearts) {
            val y = box.centerY + 0.5f - 2.5f * motion.wave(i).toFloat()
            heart(canvas, first + i * pitch, y, motion, i, tint)
        }
        val firstGold = first + motion.hearts * pitch + GOLD_GAP
        for (i in 0 until goldHearts(motion)) {
            val filled = part(motion.gold, i, motion.perHeart)
            shape(canvas, firstGold + i * pitch, box.centerY + 0.5f, GOLD, zoom = 0.6f + 0.4f * filled, filled = maxOf(filled, 0.5f), shine = 0.35f)
        }
    }

    /** Part de ce cœur que couvrent [points] points de vie, de 0 à 1. */
    private fun part(points: Double, heart: Int, perHeart: Double): Float = (points / perHeart - heart).toFloat().coerceIn(0f, 1f)

    private fun heart(canvas: Canvas, x: Float, y: Float, motion: LifeMotion, i: Int, tint: Tint) {
        val pop = motion.pop(i).toFloat()
        var filled = part(motion.health, i, motion.perHeart)
        // Vivant, il en reste toujours un bout de visible
        if (i == 0 && motion.health > 0) filled = maxOf(filled, 0.25f)
        val beat = if (filled > 0) 0.14f * motion.beat.toFloat() else 0f
        shape(
            canvas, x, y, tint, zoom = 1f + beat + 0.24f * pop * pop, filled = filled, lost = part(motion.trail, i, motion.perHeart),
            shine = if (motion.isGain(i)) 0.9f * pop else 0f, flash = if (motion.isGain(i)) 0.35f * pop else 0f
        )
    }

    /**
     * Un cœur : son ombre, son creux, la part claire qui vient d'être perdue jusqu'à [lost], puis la part pleine jusqu'à
     * [filled] avec ses reflets. [shine] l'entoure d'une lueur, et [flash] le blanchit.
     */
    private fun shape(
        canvas: Canvas, x: Float, y: Float, tint: Tint, zoom: Float, filled: Float, lost: Float = 0f, shine: Float = 0f, flash: Float = 0f
    ) {
        canvas.heart(HeartLayer.GLOW, x, y + 1.5f, SIZE, BLACK.fade(0.45f), zoom = zoom)
        if (shine > 0) canvas.heart(HeartLayer.GLOW, x, y, SIZE, tint.glow.fade(shine), zoom = zoom * 1.15f)
        if (maxOf(filled, lost) < 1) {
            canvas.heart(HeartLayer.BODY, x, y, SIZE, EMPTY_TOP, EMPTY_BOTTOM, zoom)
            canvas.heart(HeartLayer.SHADE, x, y, SIZE, WHITE.fade(0.07f), zoom = zoom)
        }
        if (lost > filled) canvas.heart(HeartLayer.BODY, x, y, SIZE, LOST, zoom = zoom, from = filled, to = lost)
        if (filled <= 0) return
        canvas.heart(HeartLayer.BODY, x, y, SIZE, mix(tint.top, WHITE, flash), mix(tint.bottom, WHITE, flash), zoom, to = filled)
        canvas.heart(HeartLayer.SHADE, x, y, SIZE, BLACK.fade(0.16f), zoom = zoom, to = filled)
        canvas.heart(HeartLayer.RIM, x, y, SIZE, WHITE.fade(0.45f), WHITE.fade(0.05f), zoom, to = filled)
        canvas.heart(HeartLayer.GLOSS, x, y, SIZE, WHITE.fade(0.62f), WHITE.fade(0.25f), zoom, to = filled)
    }
}
