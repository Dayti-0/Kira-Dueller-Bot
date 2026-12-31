package best.spaghetcodes.kira.gui.render

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/** Ce qui se superpose pour donner du relief à un cœur. Chaque couche est blanche : [Canvas.heart] la colore. */
enum class HeartLayer {
    /** Le cœur entier, uni. */
    BODY,

    /** Un liseré le long du haut, là où vient la lumière. */
    RIM,

    /** Un croissant le long du bas, dans l'ombre. */
    SHADE,

    /** Un reflet sur le lobe de gauche. */
    GLOSS,

    /** Le cœur flouté, plus large que lui : une ombre ou une lueur selon la couleur. */
    GLOW;

    /** Dessine cette couche pour un cœur large de [size] pixels, et l'entoure de la place qu'il lui faut. */
    internal fun sprite(atlas: Atlas, size: Int): Sprite {
        val margin = if (this == GLOW) maxOf(2, (size * GLOW_SPREAD).roundToInt()) else 1
        val height = (size * HEIGHT).roundToInt()
        val image = Image(size + 2 * margin, height + 2 * margin)
        val body = image.body(size, margin)
        val alpha = when (this) {
            BODY -> body
            RIM -> image.crescent(body, -maxOf(1, (size * 0.055f).roundToInt()))
            SHADE -> image.crescent(body, maxOf(1, (size * 0.13f).roundToInt()))
            GLOSS -> image.gloss(body, size, margin)
            GLOW -> image.blur(body, margin)
        }
        return atlas.addMask(image.width, image.height, -margin, -margin, ByteArray(alpha.size) { (alpha[it] * 255 + 0.5f).toInt().toByte() })
    }

    private class Image(val width: Int, val height: Int) {

        /** Le contour, en deux moitiés symétriques, dans un carré de 20 de côté. */
        fun body(size: Int, margin: Int): FloatArray {
            val scale = size / SIDE
            val rasterizer = Rasterizer(width, height, scale, scale, margin.toFloat(), margin.toFloat())
            rasterizer.moveTo(CURVES[0], CURVES[1])
            for (i in 0 until CURVES.size - 2 step 6) for (step in 1..STEPS) {
                val t = step.toFloat() / STEPS
                val s = 1 - t
                fun at(axis: Int) = s * s * s * CURVES[i + axis] + 3 * s * s * t * CURVES[i + 2 + axis] +
                    3 * s * t * t * CURVES[i + 4 + axis] + t * t * t * CURVES[i + 6 + axis]
                rasterizer.lineTo(at(0), at(1))
            }
            val coverage = rasterizer.coverage()
            return FloatArray(coverage.size) { (coverage[it].toInt() and 0xFF) / 255f }
        }

        /** Ce que [body] ne recouvre plus quand on le décale de [shift] lignes vers le haut, ou vers le bas s'il est négatif. */
        fun crescent(body: FloatArray, shift: Int) = FloatArray(body.size) { i ->
            (body[i] - body.getOrElse(i + shift * width) { 0f }).coerceAtLeast(0f)
        }

        fun gloss(body: FloatArray, size: Int, margin: Int) = FloatArray(body.size) { i ->
            val x = (i % width + 0.5f - margin) / size - 0.255f
            val y = (i / width + 0.5f - margin) / size - 0.225f
            val along = (x * cos(TILT) - y * sin(TILT)) / 0.15f
            val across = (x * sin(TILT) + y * cos(TILT)) / 0.085f
            body[i] * ((1 - along * along - across * across) * 1.6f).coerceIn(0f, 1f)
        }

        fun blur(body: FloatArray, radius: Int): FloatArray {
            val weights = FloatArray(2 * radius + 1) { exp(-2f * (it - radius) * (it - radius) / (radius * radius) * 1.4f) }
            val total = weights.sum()
            fun pass(source: FloatArray, stepX: Int, stepY: Int) = FloatArray(source.size) { i ->
                var sum = 0f
                for (k in -radius..radius) {
                    val x = i % width + k * stepX
                    val y = i / width + k * stepY
                    if (x in 0 until width && y in 0 until height) sum += weights[k + radius] * source[y * width + x]
                }
                sum / total
            }
            return pass(pass(body, 1, 0), 0, 1)
        }
    }

    companion object {
        /** Hauteur d'un cœur dont la largeur vaut 1. */
        const val HEIGHT = 0.92f

        private const val SIDE = 20f
        private const val STEPS = 16
        private const val GLOW_SPREAD = 0.45f
        private const val TILT = 0.6f

        /** Un point de départ, puis deux points de contrôle et un point d'arrivée par courbe. */
        private val CURVES = floatArrayOf(
            10f, 18.35f, 9.2f, 18.35f, 8.6f, 17.4f, 7.2f, 16.1f,
            2.9f, 12.2f, 0f, 9.4f, 0f, 5.5f,
            0f, 2.42f, 2.42f, 0f, 5.5f, 0f,
            7.24f, 0f, 8.91f, 0.81f, 10f, 2.3f,
            11.09f, 0.81f, 12.76f, 0f, 14.5f, 0f,
            17.58f, 0f, 20f, 2.42f, 20f, 5.5f,
            20f, 9.4f, 17.1f, 12.2f, 12.8f, 16.1f,
            11.4f, 17.4f, 10.8f, 18.35f, 10f, 18.35f
        )
    }
}
