package best.spaghetcodes.kira.gametest

import net.minecraft.block.Block
import net.minecraft.enchantment.Enchantment
import net.minecraft.entity.player.EntityPlayerMP
import net.minecraft.init.Blocks
import net.minecraft.init.Items
import net.minecraft.item.Item
import net.minecraft.item.ItemStack
import net.minecraft.util.BlockPos
import net.minecraft.util.Vec3
import net.minecraft.world.WorldServer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin

/**
 * Un duel d'Hypixel : son équipement, son terrain et sa façon de gagner.
 *
 * @property startDistance blocs entre les deux joueurs au début
 * @property isHarmless les coups repoussent mais n'enlèvent pas de vie
 * @property hitsToWin nombre de coups qui donne la victoire, 0 si elle se joue autrement
 * @property hurtTicks durée pendant laquelle un joueur touché ne peut pas l'être à nouveau
 */
enum class Rules(
    val title: String,
    val queue: String,
    private val hotbar: List<ItemStack>,
    private val armor: List<Item> = emptyList(),
    private val armorProtection: Int = 0,
    val startDistance: Double = 40.0,
    val isHarmless: Boolean = false,
    val hitsToWin: Int = 0,
    val hurtTicks: Int = 20
) {
    CLASSIC(
        "Classic Duel", "duels_classic_duel",
        listOf(stack(Items.iron_sword), stack(Items.fishing_rod), stack(Items.bow), stack(Items.arrow, 5)),
        IRON_ARMOR
    ),
    OP(
        "OP Duel", "duels_op_duel",
        listOf(
            stack(Items.diamond_sword).with(Enchantment.sharpness, 2), stack(Items.fishing_rod), stack(Items.bow),
            stack(Items.golden_apple, 6), potion(16385), potion(16385), potion(16386), potion(16386),
            stack(Items.flint_and_steel), stack(Items.arrow, 20)
        ),
        DIAMOND_ARMOR, armorProtection = 2
    ),
    COMBO(
        "Combo Duel", "duels_combo_duel",
        listOf(
            stack(Items.diamond_sword).with(Enchantment.sharpness, 2), potion(8233), potion(8233),
            ItemStack(Items.golden_apple, 32, ENCHANTED), stack(Items.ender_pearl, 5)
        ),
        DIAMOND_ARMOR, armorProtection = 4, hurtTicks = 4
    ),
    SUMO("Sumo Duel", "duels_sumo_duel", emptyList(), startDistance = 8.0, isHarmless = true),
    BOXING(
        "Boxing Duel", "duels_boxing_duel", listOf(stack(Items.diamond_sword)),
        startDistance = 20.0, isHarmless = true, hitsToWin = 40
    ),
    BOW(
        "Bow Duel", "duels_bow_duel",
        listOf(stack(Items.bow).with(Enchantment.infinity, 1), stack(Items.ender_pearl), stack(Items.arrow)), LEATHER_ARMOR
    ),
    BLITZ(
        "Blitz Duel", "duels_blitz_duel",
        listOf(
            stack(Items.iron_sword), stack(Items.stone_axe), stack(Items.bow), stack(Item.getItemFromBlock(Blocks.planks), 64),
            potion(16389), potion(8194), stack(Items.arrow, 16)
        ),
        IRON_ARMOR
    ),
    NODEBUFF(
        "NoDebuff Duel", "duels_potion_duel",
        listOf(
            stack(Items.diamond_sword).with(Enchantment.sharpness, 1).with(Enchantment.fireAspect, 1), stack(Items.ender_pearl, 12),
            potion(SPEED), potion(FIRE_RESISTANCE)
        ) + List(4) { potion(SPLASH_HEALING) } + stack(Items.cooked_beef, 16) + List(3) { potion(SPEED) } + List(24) { potion(SPLASH_HEALING) },
        DIAMOND_ARMOR
    ),

    /** La canne est rangée dans l'inventaire : le bot doit l'y prendre. */
    UHC(
        "UHC Duel", "duels_uhc_duel",
        listOf(
            stack(Items.diamond_sword).with(Enchantment.sharpness, 3), stack(Items.bow).with(Enchantment.power, 2),
            stack(Items.diamond_axe), stack(Items.golden_apple, 6), goldenHeads(3), stack(Items.lava_bucket), stack(Items.water_bucket),
            stack(Item.getItemFromBlock(Blocks.planks), 64), stack(Items.diamond_pickaxe).with(Enchantment.efficiency, 5),
            stack(Items.fishing_rod), stack(Item.getItemFromBlock(Blocks.planks), 64), stack(Items.lava_bucket), stack(Items.water_bucket),
            stack(Items.arrow, 24)
        ),
        DIAMOND_ARMOR
    ),
    BOW_SPLEEF(
        "Bow Spleef Duel", "duels_bowspleef_duel",
        listOf(stack(Items.bow).with(Enchantment.infinity, 1).with(Enchantment.flame, 1), stack(Items.arrow), stack(Items.feather)),
        startDistance = 27.0, isHarmless = true
    );

    /** En UHC, la vie ne remonte pas toute seule. */
    val healsWithTime: Boolean
        get() = this != UHC

    fun equip(player: EntityPlayerMP) {
        player.inventory.clear()
        hotbar.forEachIndexed { slot, item -> player.inventory.setInventorySlotContents(slot, item.copy()) }
        armor.forEachIndexed { slot, item ->
            val piece = stack(item)
            player.inventory.armorInventory[3 - slot] = if (armorProtection > 0) piece.with(Enchantment.protection, armorProtection) else piece
        }
        player.inventory.currentItem = 0
        player.maxHurtResistantTime = hurtTicks
        player.clearActivePotions()
        player.extinguish()
        player.health = player.maxHealth
        player.foodStats.addStats(20, 1f)
    }

    /** Milieu du terrain. Celui de Sumo est à l'origine du monde, comme sur Hypixel. */
    val center: BlockPos
        get() = when (this) {
            SUMO -> BlockPos(0, 60, 0)
            BOW_SPLEEF -> BlockPos(200 * (ordinal + 1), 60, 0)
            else -> BlockPos(200 * (ordinal + 1), 4, 0)
        }

    /** Là où commence le joueur. L'adversaire est en face, à [startDistance] blocs. */
    val start: Vec3
        get() = Vec3(center.x + 0.5, center.y.toDouble(), center.z + 0.5 - startDistance / 2)

    /** Là où commence l'adversaire, un peu au-dessus du sol. */
    val farStart: Vec3
        get() = start.addVector(0.0, 0.1, startDistance)

    /** Le bout du terrain le plus loin de [player]. */
    fun farEnd(player: EntityPlayerMP): Vec3 =
        Vec3(center.x + 0.5, center.y.toDouble(), center.z + 0.5 + if (player.posZ > center.z) -FAR_END else FAR_END)

    /** À [blocks] blocs de ce joueur, du côté où le terrain est le plus long. */
    fun near(player: EntityPlayerMP, blocks: Double): Vec3 =
        Vec3(player.posX, center.y.toDouble(), player.posZ + if (player.posZ > center.z) -blocks else blocks)

    /** Blocs libres jusqu'au mur depuis cet endroit, dans une direction en radians. */
    fun roomFrom(x: Double, z: Double, heading: Double): Double {
        fun toWall(offset: Double, half: Int, step: Double) = if (step == 0.0) Double.MAX_VALUE else (half - 1 - offset * sign(step)) / abs(step)
        return minOf(toWall(x - center.x - 0.5, HALF_WIDTH, cos(heading)), toWall(z - center.z - 0.5, HALF_LENGTH, sin(heading)))
    }

    /** Nombre de murs à moins de [distance] blocs de cet endroit : deux dans un coin. */
    fun wallsWithin(distance: Double, x: Double, z: Double): Int =
        listOf(HALF_WIDTH - 0.5 - abs(x - center.x - 0.5), HALF_LENGTH - 0.5 - abs(z - center.z - 0.5)).count { it < distance }

    /** Le bord de la marche de [setStep], du côté où commence le joueur. */
    val stepEdge: Int
        get() = center.z - STEP_HALF_LENGTH

    /** Relève le milieu du terrain d'un bloc, ou le remet à plat. */
    fun setStep(world: WorldServer, isRaised: Boolean) =
        fill(world, isRaised, 1 - HALF_WIDTH until HALF_WIDTH, 0..0, -STEP_HALF_LENGTH..STEP_HALF_LENGTH)

    /** La marche de [setStep], et une rangée de blocs sur son bord, en face du joueur. */
    fun setLedge(world: WorldServer, isRaised: Boolean) {
        setStep(world, isRaised)
        fill(world, isRaised, -2..2, 1..1, -STEP_HALF_LENGTH..-STEP_HALF_LENGTH)
    }

    /** Un muret d'un bloc de haut au milieu du terrain, ou rien. */
    fun setLowWall(world: WorldServer, isRaised: Boolean) = fill(world, isRaised, -WALL_HALF_WIDTH..WALL_HALF_WIDTH, 0..0, 0..0)

    /** Dresse au milieu du terrain un mur à contourner, ou l'enlève. */
    fun setWall(world: WorldServer, isRaised: Boolean) = fill(world, isRaised, -WALL_HALF_WIDTH..WALL_HALF_WIDTH, 0..2, 0..0)

    /** Barre le terrain d'un mur de planches, trop haut pour être sauté, ou l'enlève. */
    fun setPlanks(world: WorldServer, isRaised: Boolean) =
        fill(world, isRaised, 1 - HALF_WIDTH until HALF_WIDTH, 0..2, 0..0, Blocks.planks)

    /** Pose un plafond de planches à deux blocs du sol, sur toute la largeur du terrain, ou l'enlève. */
    fun setTunnel(world: WorldServer, isRaised: Boolean) =
        fill(world, isRaised, 1 - HALF_WIDTH until HALF_WIDTH, 2..2, -TUNNEL_HALF_LENGTH..TUNNEL_HALF_LENGTH, Blocks.planks)

    /** Entoure de pierre, sur deux blocs de haut, la case où le joueur commence, ou l'enlève. */
    fun setHole(world: WorldServer, isRaised: Boolean) {
        val z = -(startDistance / 2).toInt()
        for (x in -1..1) for (dz in -1..1) if (x != 0 || dz != 0) fill(world, isRaised, x..x, 0 until HOLE_DEPTH, z + dz..z + dz)
    }

    /** Dresse devant l'adversaire un mur de planches de trois blocs de haut et de sept de large, ou l'enlève. */
    fun setShield(world: WorldServer, isRaised: Boolean) =
        fill(world, isRaised, -SHIELD_HALF_WIDTH..SHIELD_HALF_WIDTH, 0..2, SHIELD_OFFSET..SHIELD_OFFSET, Blocks.planks)

    /** Planches qui restent du mur de [setShield]. */
    fun shieldLeft(world: WorldServer): Int = (-SHIELD_HALF_WIDTH..SHIELD_HALF_WIDTH).sumOf { x ->
        (0..2).count { y -> world.getBlockState(center.add(x, y, SHIELD_OFFSET)).block === Blocks.planks }
    }

    /** Le haut de l'escalier de [setStairs]. */
    val stairsTop: Vec3
        get() = Vec3(center.x + 0.5, center.y + 2.0, center.z + STAIRS_OFFSET + 0.5)

    /** Dresse l'escalier où l'adversaire se tient, puis une marche plus haute derrière lui, ou l'enlève. */
    fun setStairs(world: WorldServer, isRaised: Boolean) {
        for (step in 0..2) fill(world, isRaised, -1..1, 0..step, STAIRS_OFFSET + step - 1..STAIRS_OFFSET + step - 1, Blocks.planks)
    }

    /** La place de l'adversaire dans l'abri de [setShelter]. */
    val shelterInside: Vec3
        get() = Vec3(center.x + 0.5, center.y.toDouble(), center.z + SHELTER_OFFSET + 0.5)

    /** Dresse l'abri fermé où l'adversaire se cache, avec deux marches devant qui mènent sur le toit, ou l'enlève. */
    fun setShelter(world: WorldServer, isRaised: Boolean) {
        for (step in 0..1) fill(world, isRaised, -1..1, 0..step, SHELTER_OFFSET + step - 3..SHELTER_OFFSET + step - 3, Blocks.planks)
        fill(world, isRaised, -1..1, 0..2, SHELTER_OFFSET - 1..SHELTER_OFFSET + 1, Blocks.planks)
        for (y in 0..1) world.setBlockToAir(center.add(0, y, SHELTER_OFFSET))
    }

    /** Dresse le mur de pierre contre lequel l'adversaire a le dos, ou l'enlève. */
    fun setBackWall(world: WorldServer, isRaised: Boolean) =
        fill(world, isRaised, -2..2, 0..3, SHELTER_OFFSET + 1..SHELTER_OFFSET + 1)

    /** Un coin de deux murs, ouvert du côté du joueur et sur la droite. */
    fun setCorner(world: WorldServer, isRaised: Boolean) {
        fill(world, isRaised, -1..3, 0..3, SHELTER_OFFSET + 1..SHELTER_OFFSET + 1)
        fill(world, isRaised, -1..-1, 0..3, SHELTER_OFFSET - 3..SHELTER_OFFSET)
    }

    /** Le coin du vrai duel de [SPLEEF_CORNER] autour du départ du joueur, ou de nouveau le sol entier. */
    fun setSpleefCorner(world: WorldServer, isRaised: Boolean) {
        SPLEEF_CORNER.forEachIndexed { row, cells ->
            cells.forEachIndexed { column, cell ->
                val x = column - cells.length / 2
                val z = row - SPLEEF_CORNER.size / 2 - startDistance.toInt() / 2 - 1
                val hasFloor = if (isRaised) cell != '_' else x * x + z * z <= SPLEEF_RADIUS * SPLEEF_RADIUS
                fill(world, hasFloor, x..x, -1..-1, z..z, Blocks.tnt)
                fill(world, isRaised && cell == 'H', x..x, 0..3, z..z)
            }
        }
    }

    /** D'où l'adversaire attirait le bot au fond de ce coin. */
    val spleefCornerRival: Vec3
        get() = Vec3(center.x - 6.2, center.y + 0.1, center.z + 0.5)

    /** Au fond de ce coin. */
    val cornerSpot: Vec3
        get() = Vec3(center.x + 0.31, center.y.toDouble(), center.z + SHELTER_OFFSET + 0.69)

    /** Contre le mur de [setBackWall] : un joueur fait 0,6 bloc de large. */
    val againstWall: Vec3
        get() = Vec3(center.x + 0.5, center.y.toDouble(), center.z + SHELTER_OFFSET + 0.69)

    /** Le haut de la tour de [setTower]. */
    fun towerTop(scene: Scene?): Vec3 = Vec3(center.x + 0.5, center.y + towerHeight(scene).toDouble(), center.z + TOWER_OFFSET + 0.5)

    private fun towerHeight(scene: Scene?) = if (scene == Scene.TOWER_HOOK) HIGH_TOWER_HEIGHT else TOWER_HEIGHT

    /** À côté de cette tour, au sol, du côté opposé au joueur. */
    val towerFoot: Vec3
        get() = Vec3(center.x + 0.5, center.y.toDouble(), center.z + TOWER_OFFSET + 2.5)

    /** Dresse la tour où l'adversaire se réfugie, ou l'enlève. */
    fun setTower(world: WorldServer, isRaised: Boolean, scene: Scene? = null) =
        fill(world, isRaised, 0..0, 0 until towerHeight(scene), TOWER_OFFSET..TOWER_OFFSET, Blocks.planks)

    /** Verse des sources de lave à ces places, comptées depuis le milieu du terrain. Elles s'étalent ensuite toutes seules. */
    fun pourLava(world: WorldServer, vararg places: Pair<Int, Int>) {
        for ((x, z) in places) world.setBlockState(center.add(x, 0, z), Blocks.flowing_lava.defaultState)
    }

    /** De même pour l'eau, qui s'étale de sept blocs. */
    fun pourWater(world: WorldServer, vararg places: Pair<Int, Int>) {
        for ((x, z) in places) world.setBlockState(center.add(x, 0, z), Blocks.flowing_water.defaultState)
    }

    /** Creuse une source d'eau dans le sol, à deux blocs du milieu, ou rebouche le trou. */
    fun setSpring(world: WorldServer, isOpen: Boolean) {
        val place = center.add(2, -1, 0)
        world.setBlockState(place, if (isOpen) Blocks.water.defaultState else world.getBlockState(place.west()))
    }

    /** Enferme le joueur, là où il commence : un mur dans son dos, des planches devant et à gauche, une lave à ses pieds. */
    fun setLavaTrap(world: WorldServer) {
        val feet = BlockPos(start)
        fun put(x: Int, y: Int, z: Int) = world.setBlockState(feet.add(x, y, z), Blocks.planks.defaultState, NO_UPDATE)
        for (x in -3..3) for (y in 0..2) put(x, y, -2)
        for (z in -1..1) for (y in 0..1) put(2, y, z)
        put(1, 0, 2)
        put(0, 0, 3)
        world.setBlockState(feet, Blocks.flowing_lava.defaultState)
    }

    /** Vrai tant que la source de [setLavaTrap] est là. */
    fun isTrapFull(world: WorldServer): Boolean = world.getBlockState(BlockPos(start)).let {
        (it.block === Blocks.lava || it.block === Blocks.flowing_lava) && it.block.getMetaFromState(it) == 0
    }

    /** Verse une lave à [place], ou l'enlève. Ce qui en a coulé sèche ensuite tout seul. */
    fun setLava(world: WorldServer, place: BlockPos, isPoured: Boolean) {
        world.setBlockState(place, if (isPoured) Blocks.flowing_lava.defaultState else Blocks.air.defaultState)
    }

    /** Enlève tout ce que les joueurs ont posé ou versé. */
    fun clear(world: WorldServer) = fill(world, false, 1 - HALF_WIDTH until HALF_WIDTH, 0..4, 1 - HALF_LENGTH until HALF_LENGTH)

    private fun fill(world: WorldServer, isRaised: Boolean, xs: IntRange, ys: IntRange, zs: IntRange, material: Block = Blocks.stonebrick) {
        val block = if (isRaised) material.defaultState else Blocks.air.defaultState
        for (x in xs) for (y in ys) for (z in zs) world.setBlockState(center.add(x, y, z), block, NO_UPDATE)
    }

    fun build(world: WorldServer) {
        val stone = Blocks.stonebrick.defaultState
        if (this == SUMO) {
            for (x in -8..8) for (z in -8..8) for (y in 56..59) {
                if (x * x + z * z <= SUMO_RADIUS * SUMO_RADIUS) world.setBlockState(BlockPos(x, y, z), stone, NO_UPDATE)
            }
            return
        }
        if (this == BOW_SPLEEF) {
            for (x in -SPLEEF_RADIUS..SPLEEF_RADIUS) for (z in -SPLEEF_RADIUS..SPLEEF_RADIUS) {
                if (x * x + z * z <= SPLEEF_RADIUS * SPLEEF_RADIUS) world.setBlockState(center.add(x, -1, z), Blocks.tnt.defaultState, NO_UPDATE)
            }
            return
        }
        for (x in -HALF_WIDTH..HALF_WIDTH) for (z in -HALF_LENGTH..HALF_LENGTH) {
            if (abs(x) == HALF_WIDTH || abs(z) == HALF_LENGTH) for (y in 0..4) world.setBlockState(center.add(x, y, z), stone, NO_UPDATE)
        }
    }

    companion object {
        private const val HALF_WIDTH = 18
        private const val HALF_LENGTH = 30

        /** Donne la même plateforme que sur le serveur : 17 blocs de large, dont 5 à chaque bout. */
        private const val SUMO_RADIUS = 8.5

        /** Celui de la carte Courtyard, qui n'a qu'un étage. */
        const val SPLEEF_RADIUS = 20

        /** `.` du sol, `H` un mur sur du sol, `_` un trou. Le joueur est au milieu, du nord au sud. */
        private val SPLEEF_CORNER = listOf(
            "....HHHHHHHH___", ".....HHHHHHHH__", ".....HHHHHHHH__", "....._HHHHHHH__", "..____.HHHHHHH_",
            "______.HHHHHHH_", "__..__.HHHHHHH_", "........HHHHHHH", "._.____.HHHHHHH", "__.____.HHHHHHH",
            "__.____._HHHHHH", ".....__._HHHHHH", "....._...HH....", "...__....HH....", "...___...HH...."
        )
        private const val FAR_END = 26
        private const val STEP_HALF_LENGTH = 12
        private const val WALL_HALF_WIDTH = 9
        const val TUNNEL_HALF_LENGTH = 8
        const val HOLE_DEPTH = 2
        private const val SHIELD_HALF_WIDTH = 3
        private const val SHIELD_OFFSET = 17
        const val SHIELD_PLANKS = (2 * SHIELD_HALF_WIDTH + 1) * 3
        private const val STAIRS_OFFSET = 8
        private const val SHELTER_OFFSET = 8
        private const val TOWER_HEIGHT = 4
        private const val HIGH_TOWER_HEIGHT = 8
        private const val TOWER_OFFSET = 8

        /** Prévient les joueurs, mais pas les blocs voisins. */
        private const val NO_UPDATE = 2
    }
}

private val IRON_ARMOR = listOf(Items.iron_helmet, Items.iron_chestplate, Items.iron_leggings, Items.iron_boots)
private val DIAMOND_ARMOR = listOf(Items.diamond_helmet, Items.diamond_chestplate, Items.diamond_leggings, Items.diamond_boots)
private val LEATHER_ARMOR = listOf(Items.leather_helmet, Items.leather_chestplate, Items.leather_leggings, Items.leather_boots)

/** Une pomme en or enchantée est une pomme en or avec cette valeur de dégâts. */
private const val ENCHANTED = 1

/** Vitesse II, résistance au feu longue, et soin II à jeter. */
private const val SPEED = 8226
private const val FIRE_RESISTANCE = 8259
private const val SPLASH_HEALING = 16421

private fun stack(item: Item, count: Int = 1) = ItemStack(item, count)

/** Comme sur Hypixel : des têtes de joueur qui portent ce nom, et que le serveur fait manger d'un clic. */
private fun goldenHeads(count: Int) = ItemStack(Items.skull, count, PLAYER_HEAD).setStackDisplayName("§6Golden Head")

private const val PLAYER_HEAD = 3

private fun potion(kind: Int) = ItemStack(Items.potionitem, 1, kind)

private fun ItemStack.with(enchantment: Enchantment, level: Int) = apply { addEnchantment(enchantment, level) }
