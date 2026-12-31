package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.features.PotionSwirls.effectsOf
import kotlin.test.Test
import kotlin.test.assertEquals

class PotionSwirlsTest {

    /** Le calcul du jeu : la moyenne des couleurs, chacune comptée autant de fois que le niveau de sa potion. */
    private fun mix(vararg colors: Int): Int {
        fun channel(shift: Int): Int {
            var sum = 0f
            for (color in colors) sum += (color shr shift and 255) / 255f
            return (sum / colors.size * 255f).toInt()
        }
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    @Test
    fun `no swirls, no potion`() = assertEquals(emptySet(), effectsOf(0))

    @Test
    fun `a single potion shows its own color`() {
        assertEquals(setOf(PotionSwirls.STRENGTH), effectsOf(0x932423))
        assertEquals(setOf(PotionSwirls.POISON), effectsOf(mix(0x4E9331, 0x4E9331)))
        assertEquals(setOf(PotionSwirls.WITHER), effectsOf(0x352A27))
    }

    @Test
    fun `the potion of the Warlock mixes strength and slowness, in any order`() {
        val expected = setOf(PotionSwirls.STRENGTH, PotionSwirls.SLOWNESS)
        assertEquals(expected, effectsOf(mix(0x932423, 0x5A6C81)))
        assertEquals(expected, effectsOf(mix(0x5A6C81, 0x932423)))
    }

    @Test
    fun `a strong Warlock who was poisoned is still a strong Warlock`() {
        val effects = effectsOf(mix(0x4E9331, 0x932423, 0x5A6C81, 0x4E9331))
        assertEquals(setOf(PotionSwirls.STRENGTH, PotionSwirls.SLOWNESS, PotionSwirls.POISON), effects)
    }

    @Test
    fun `an unknown color tells nothing`() = assertEquals(emptySet(), effectsOf(0x00FF00))
}
