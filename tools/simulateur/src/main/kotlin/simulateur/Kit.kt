package simulateur

import best.spaghetcodes.kira.bot.BotMode
import net.minecraft.init.Blocks
import net.minecraft.init.Items
import net.minecraft.item.Item
import net.minecraft.item.ItemStack

/**
 * Ce que valent les armes et l'armure d'un mode. Retrouvé au centième dans les duels enregistrés : [sword] et [critical]
 * avant l'armure, [armor] la part que l'armure laisse passer, [shield] les points de protection tirés à chaque coup, qui
 * retirent 4 % chacun, et [arrow] les dégâts d'une flèche par bloc de vitesse.
 */
class Gear(val sword: Double, val critical: Double, val armor: Double, val shield: IntRange, val arrow: Double)

/**
 * Les affaires du mode simulé. Le kit d'UHC est celui des duels enregistrés, rangé pareil. « -Dplanks=false » lui
 * retire les planches et la hache, « -Dbuckets=false » l'eau et la lave. En OP, seule Kira a ses potions et son briquet en
 * main : l'adversaire reçoit les effets des siennes sans les jeter. Celui de Classic n'a que l'épée, la canne et l'arc. En Combo, il
 * reste l'épée et les pommes ; en NoDebuff et en Boxing, l'épée seule ; en Sumo, rien ;
 * en Blitz, les objets du kit choisi, voir [BlitzStock]. « -Drod=true » y ajoute une canne.
 */
object Kit {
    val mode = BotMode.valueOf(System.getProperty("mode") ?: "UHC")
    val isBlitz = mode == BotMode.BLITZ
    val isUhc = mode == BotMode.UHC
    val isOp = mode == BotMode.OP
    val isClassic = mode == BotMode.CLASSIC || mode == BotMode.CLASSIC_V2

    /** Les modes dont les potions et le feu comptent, voir [BlitzBody]. */
    val hasPotions = isBlitz || isOp

    /** Une vie remonte toute seule, pour les deux joueurs à la fois, toutes les huit secondes. En UHC, jamais. */
    val isHealing = isClassic || isOp
    private val isPlain = mode in setOf(BotMode.BOXING, BotMode.NODEBUFF, BotMode.BLITZ, BotMode.SUMO, BotMode.COMBO)
    private val hasApples = isUhc || isOp || mode == BotMode.COMBO
    private val arrows = System.getProperty("arrows")?.toInt() ?: if (isPlain) 0 else if (hasApples) 16 else 5

    /** UHC : épée en diamant Tranchant III et diamant Protection. Classic : tout en fer, Protection II. OP : Tranchant V, et le double de protection. */
    val gear = when {
        isClassic -> Gear(7.0, 10.5, 0.4, 4..8, 2.0)
        isOp -> Gear(14.25, 18.25, 0.2, 7..14, 3.0)
        else -> Gear(11.75, 15.75, 0.2, 3..6, 3.0)
    }

    /** Des planches et une hache, quatre seaux : tout ce qu'un vrai kit d'UHC contient, sauf si on les retire. */
    private val hasPlanks = isUhc && System.getProperty("planks") != "false"
    private val hasBuckets = isUhc && System.getProperty("buckets") != "false"

    /** Le premier à ce nombre de coups gagne, ou 0. */
    val hitsToWin = if (mode == BotMode.BOXING) 100 else 0

    /** Une plateforme ronde au-dessus du vide, au lieu d'un terrain entouré de murs. */
    val isPlatform = mode == BotMode.SUMO

    /** Niveau de la potion de vitesse que les deux joueurs gardent tout le duel. */
    val speed = if (mode == BotMode.BOXING || mode == BotMode.NODEBUFF) 2 else 0

    /**
     * Ticks pendant lesquels un joueur touché reste protégé. Huit ou neuf d'après les duels enregistrés, et non dix comme dans
     * le jeu d'origine. En Combo, presque aucun.
     */
    private val protection = if (mode == BotMode.COMBO) 2.0 else System.getProperty("protect")?.toDouble() ?: 8.5
    fun protectionNow(): Int = (protection + Chance.nextDouble()).toInt()

    /** Ce que valent tous les coups. « -Dharm=0.001 » : personne ne meurt. */
    val harm = (if (hitsToWin > 0 || isPlatform) 0.0 else if (mode == BotMode.NODEBUFF || mode == BotMode.COMBO) 0.5 else 1.0) * (System.getProperty("harm")?.toDouble() ?: 1.0)

    /** Part d'un coup que les enchantements laissent passer, au hasard à chaque fois. */
    fun shield() = 1 - 0.04 * (gear.shield.first + Chance.nextInt(gear.shield.last - gear.shield.first + 1))

    const val SWORD = 0
    const val ROD = 1
    const val LAVA = 2
    const val PLANKS = 3
    const val AXE = 4
    const val HEADS = 5
    const val WATER = 6
    const val APPLES = 7
    const val BOW = 8
    const val ARROWS = 9

    // En OP, à la place des seaux, des planches et des têtes
    const val FLINT = 2
    const val FLASKS = 3

    private const val RESERVE = 10
    private fun planks() = ItemStack(Item.getItemFromBlock(Blocks.planks), 64)

    fun items(name: String): Array<ItemStack?> = if (isBlitz) BlitzStock.items(name) else arrayOfNulls<ItemStack>(36).also {
        if (!isPlatform) it[SWORD] = ItemStack(Items.diamond_sword)
        if (!isPlain || System.getProperty("rod") == "true") it[ROD] = ItemStack(Items.fishing_rod)
        if (hasPlanks) { it[PLANKS] = planks(); it[AXE] = ItemStack(Items.diamond_axe); it[RESERVE] = planks() }
        if (hasBuckets) for ((slot, bucket) in listOf(LAVA to Items.lava_bucket, WATER to Items.water_bucket)) { it[slot] = ItemStack(bucket); it[RESERVE + slot / 2] = ItemStack(bucket) }
        if (isUhc) it[HEADS] = ItemStack(Items.skull, 3, 3)
        if (hasApples) it[APPLES] = ItemStack(Items.golden_apple, 6)
        if (isOp) it[FLINT] = ItemStack(Items.flint_and_steel)
        if (isOp && name == "Kira") for (i in 0..1) { it[FLASKS + i] = BlitzStock.speed(); it[FLASKS + 2 + i] = BlitzStock.regeneration() }
        if (!isPlain) it[BOW] = ItemStack(Items.bow)
        if (arrows > 0) it[ARROWS] = ItemStack(Items.arrow, arrows)
    }

    /** Case des flèches, ou -1 : chaque kit du Blitz range les siennes où il veut. */
    fun arrowSlot(items: Array<ItemStack?>): Int = items.indexOfFirst { it?.item === Items.arrow }
}
