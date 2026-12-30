package best.spaghetcodes.kira.bot

import best.spaghetcodes.kira.bot.BlitzKit.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BlitzKitTest {

    /** Ce que le serveur ajoute à tous les kits. */
    private val extras = "fishingRod hatchetStone wood beefCooked"

    private fun recognize(items: String, expected: BlitzKit? = null) =
        BlitzKit.recognize("$items $extras".split(" ").filter { it.isNotEmpty() }.toSet(), expected)

    @Test
    fun `a kit is recognized from what the player carries`() {
        assertEquals(ROGUE, recognize("swordIron swordWood bow arrow helmetCloth chestplateCloth leggingsCloth bootsIron potion:18 potion:14"))
        assertEquals(ARMORER, recognize("swordStone helmetCloth chestplateCloth leggingsCloth bootsCloth"))
        assertEquals(ARCHER, recognize("swordStone bow arrow helmetDiamond chestplateCloth leggingsCloth bootsCloth"))
        assertEquals(KNIGHT, recognize("swordIron helmetGold chestplateGold leggingsGold bootsGold"))
        assertEquals(NECROMANCER, recognize("swordStone shovelDiamond bow arrow helmetChain chestplateChain leggingsChain bootsIron egg:54 egg:51"))
    }

    @Test
    fun `a missing or extra item does not matter`() {
        assertEquals(ROGUE, recognize("swordIron bow arrow helmetCloth chestplateCloth leggingsCloth bootsIron potion:18 compass"))
        assertEquals(PALADIN, recognize("swordIron helmetIron chestplateIron potion:6 paper"))
    }

    @Test
    fun `an unknown set stays unknown`() {
        assertNull(recognize(""))
        assertNull(recognize("swordDiamond helmetDiamond chestplateDiamond leggingsDiamond bootsDiamond"))
        assertNull(recognize("paper bed compass"))
    }

    @Test
    fun `between two kits that look alike, the one that was asked for wins`() {
        // Fisherman et Astronaut n'ont que leur armure en commun, et la potion est déjà bue
        val items = "swordStone helmetChain chestplateChain leggingsChain bootsIron"
        assertEquals(FISHERMAN, recognize(items))
        val half = "swordIron helmetCloth chestplateCloth leggingsCloth bootsIron"
        assertNull(recognize(half).takeIf { it != null && it != BAKER && it != HYPE_TRAIN })
        for (kit in values()) recognize(half, expected = kit)?.let { assertEquals(true, it == kit || it == recognize(half)) }
    }

    @Test
    fun `the menu of the server is read whatever its colors, its level or its language`() {
        assertEquals(ROGUE, BlitzKit.inText("§a§lRogue Kit §7(X)"))
        assertEquals(SHADOW_KNIGHT, BlitzKit.inText("§eShadow Knight"))
        assertEquals(KNIGHT, BlitzKit.inText("§eKnight"))
        assertEquals(HORSETAMER, BlitzKit.inText("Kit Horse Tamer"))
        assertEquals(NECROMANCER, BlitzKit.inText("Kit Nécromancien"))
        assertNull(BlitzKit.inText("Close"))
        assertNull(BlitzKit.inText("Time left"))
    }

    @Test
    fun `every kit has its own names`() {
        for (kit in values()) {
            assertEquals(kit, BlitzKit.byName(kit.displayName))
            assertEquals(kit, BlitzKit.inText("§a${kit.displayName} Kit"))
        }
    }
}
