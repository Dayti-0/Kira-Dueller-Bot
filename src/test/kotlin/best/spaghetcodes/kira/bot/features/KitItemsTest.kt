package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.BlitzKit
import best.spaghetcodes.kira.bot.BlitzPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KitItemsTest {

    @Test
    fun `every item of every kit has a known use`() {
        val unknown = BlitzKit.values().flatMap { kit -> kit.signature.filter { KitItems.useOf(it) == null }.map { "${kit.displayName} : $it" } }
        assertEquals(emptyList(), unknown)
    }

    @Test
    fun `what the server adds to every kit has a known use`() {
        for (item in listOf("fishingRod", "hatchetStone", "swordStone", "wood", "beefCooked", "arrow", "glassBottle")) assertTrue(KitItems.useOf(item) != null, item)
    }

    @Test
    fun `an item no kit has stays unknown`() {
        assertNull(KitItems.useOf("compass"))
        assertNull(KitItems.useOf("potion:16"))
        assertNull(KitItems.useOf("egg:120"))
    }

    @Test
    fun `every kit has its own plan`() {
        val plans = BlitzKit.values().map { BlitzPlan.of(it).strategy }
        assertEquals(42, plans.toSet().size)
        assertTrue(plans.none { it == BlitzPlan.DEFAULT.strategy })
        assertEquals(BlitzPlan.DEFAULT, BlitzPlan.of(null))
    }

    @Test
    fun `only the kit that resists explosions stands next to its TNT`() {
        assertEquals(listOf(BlitzKit.CREEPERTAMER), BlitzKit.values().filter { BlitzPlan.of(it).trapDistance != null })
    }
}
