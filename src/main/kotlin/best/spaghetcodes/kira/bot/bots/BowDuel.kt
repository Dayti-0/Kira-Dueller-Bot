package best.spaghetcodes.kira.bot.bots

import best.spaghetcodes.kira.bot.Match
import best.spaghetcodes.kira.bot.Strategy
import best.spaghetcodes.kira.bot.features.ArrowDodge
import best.spaghetcodes.kira.bot.features.BowShooter
import best.spaghetcodes.kira.bot.features.Dash
import best.spaghetcodes.kira.bot.features.PearlEscape
import best.spaghetcodes.kira.bot.features.Side
import best.spaghetcodes.kira.bot.features.Strafe
import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.tuning.ParamValues
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.Extensions.rotateLeft
import best.spaghetcodes.kira.utils.RandomUtils
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.Vec3

/**
 * Bow : rien que l'arc.
 *
 * Bander l'arc ralentit cinq fois, sauf en l'air, où l'élan reste. Entre deux tirs, le bot se tourne donc sur le
 * côté, court, saute, et bande l'arc pendant le saut. Si l'adversaire arrive tout près, il s'échappe avec sa perle.
 */
class BowDuel(match: Match, values: ParamValues) : Strategy(match) {

    private val params = BowParams(values)
    private val bow = BowShooter()
    private val dash = Dash()
    private val arrowDodge = ArrowDodge(bow, dash)
    private val pearl = PearlEscape("bow", minRoom = 20.0)

    /** Côté du dernier élan. */
    private var side = Side.random()

    override fun onStart() {
        Aim.start()
        Movement.startSprinting()
        Inventory.select("bow")
    }

    override fun gestures() = ongoing(
        "arc" to bow.isBusy, "esquive-flèche" to arrowDodge.isActive, "élan-de-côté" to dash.isActive,
        "perle" to pearl.isActive
    )

    /** À l'arc, un coup donné de près sert à s'éloigner : pas de Z-tap. */
    override fun onHitLanded() {}

    override fun onSprintLost() {}

    /** Sur une grande carte, l'adversaire n'est visible qu'une fois assez près. */
    override fun onSearch(player: EntityPlayer) {
        dash.stop()
        Movement.startForward()
        Movement.startJumping()
    }

    override fun onOpponentFound() {
        Movement.stopForward()
        Movement.stopJumping()
    }

    override fun onTick(player: EntityPlayer, opponent: EntityPlayer, distance: Float) {
        if (!player.isSprinting) Movement.startSprinting()
        if (pearl.isActive || escape(player, opponent, distance)) return
        val isDodging = arrowDodge.tick(player, distance)
        if (!isDodging && !bow.isBusy && !Inventory.isHolding("bow")) Inventory.select("bow")
        val isHidden = !WorldUtils.isClear(eyes(player), torso(opponent))
        val canDraw = !player.onGround && !isHidden && canShoot(distance)
        when {
            // L'esquive garde le regard et les touches, mais son saut suffit pour rebander l'arc resté en main
            isDodging -> if (canDraw && dash.hasTakenOff && Inventory.isHolding("bow")) draw(player, opponent)
            bow.isDrawing -> Strafe.towards(openSide(player))
            canDraw -> shoot(player, opponent)
            dash.isActive && !dash.hasLanded(player) -> dash.tick(player)
            player.onGround -> move(player, opponent, distance, isHidden)
        }
    }

    /** De près, chacun touche presque à chaque tir : une perle ramène à la distance qui avantage le bot. */
    private fun escape(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean {
        val isShooting = if (bow.isDrawing) bow.remainingMs <= FINISH_SHOT_MS else bow.isBusy
        if (distance > ESCAPE_DISTANCE || isShooting) return false
        val way = pearl.findWay(player, opponent) ?: return false
        bow.giveUp()
        arrowDodge.stop()
        dash.stop()
        pearl.start(way)
        return true
    }

    private fun canShoot(distance: Float): Boolean = distance <= MAX_SHOT_DISTANCE && Inventory.count("arrow") > 0

    private fun shoot(player: EntityPlayer, opponent: EntityPlayer) {
        dash.stop()
        draw(player, opponent)
    }

    private fun draw(player: EntityPlayer, opponent: EntityPlayer) =
        bow.shoot(isClear = { player.canEntityBeSeen(opponent) })

    /** Le côté du dernier élan, ou l'autre s'il mène dans un mur ou dans le vide : bander l'arc prend une seconde. */
    private fun openSide(player: EntityPlayer): Side {
        if (!isOpen(player, side) && isOpen(player, side.opposite)) side = side.opposite
        return side
    }

    private fun isOpen(player: EntityPlayer, side: Side): Boolean {
        val direction = EntityUtils.get2dLookVec(player).rotateLeft(if (side == Side.LEFT) 90.0 else -90.0)
        return WorldUtils.hasRoom(player, direction, 1)
    }

    private fun move(player: EntityPlayer, opponent: EntityPlayer, distance: Float, isHidden: Boolean) {
        val towards = Vec3(opponent.posX - player.posX, 0.0, opponent.posZ - player.posZ).normalize()
        val direction = if (isHidden) wayAround(player, opponent, towards) else circle(player, towards, distance)
        if (direction != null) dash.start(player, direction) else shoot(player, opponent)
    }

    /** De côté à la bonne distance, plutôt en avant de loin, plutôt en arrière de près. */
    private fun circle(player: EntityPlayer, towards: Vec3, distance: Float): Vec3? {
        if (RandomUtils.randomBool()) side = side.opposite
        val angle = (90 - (distance - params.fightDistance) * DEGREES_PER_BLOCK).coerceIn(30.0, 130.0)
        val varied = angle + RandomUtils.randomDoubleInRange(-12.0, 12.0)
        return findDirection(towards, listOf(varied) + CIRCLE_ANGLES) { Dash.hasRoom(player, it) }
    }

    /** Un mur cache l'adversaire : va à l'endroit le plus proche d'où le tirer ou, à défaut, vers lui. */
    private fun wayAround(player: EntityPlayer, opponent: EntityPlayer, towards: Vec3): Vec3? {
        for (length in SEARCH_LENGTHS) {
            val way = findDirection(towards, SEARCH_ANGLES) {
                val there = eyes(player).addVector(it.xCoord * length, 0.0, it.zCoord * length)
                WorldUtils.isClear(there, torso(opponent)) && WorldUtils.hasRoom(player, it, length)
            }
            if (way != null) return way
        }
        return findDirection(towards, SEARCH_ANGLES) { Dash.hasRoom(player, it) }
    }

    /**
     * Première direction qui convient parmi [angles], comptés depuis l'adversaire. À angle égal, garde le même
     * côté : hésiter devant un mur ne mènerait nulle part.
     */
    private fun findDirection(towards: Vec3, angles: List<Double>, isGood: (Vec3) -> Boolean): Vec3? {
        for (angle in angles) for (choice in listOf(side, side.opposite)) {
            val direction = towards.rotateLeft(if (choice == Side.LEFT) angle else -angle)
            if (isGood(direction)) {
                side = choice
                return direction
            }
        }
        return null
    }

    private fun eyes(player: EntityPlayer) = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)

    private fun torso(player: EntityPlayer) = Vec3(player.posX, player.posY + 1.0, player.posZ)

    private companion object {
        /** De plus loin, une flèche met trop longtemps à arriver pour toucher : autant se rapprocher d'abord. */
        const val MAX_SHOT_DISTANCE = 40f

        /** Plus près, l'adversaire touche presque à chaque tir ; à plus de vingt blocs, une fois sur dix. */
        const val ESCAPE_DISTANCE = 12f

        /** Le tir est presque prêt : autant le finir avant de s'échapper. */
        const val FINISH_SHOT_MS = 400L

        const val DEGREES_PER_BLOCK = 6.0
        val CIRCLE_ANGLES = listOf(90.0, 60.0, 30.0, 120.0, 150.0)

        /** Chemins essayés pour contourner un mur : longueurs en blocs, et angles depuis l'adversaire. */
        val SEARCH_LENGTHS = listOf(3, 6, 9, 12)
        val SEARCH_ANGLES = (0..180 step 15).map { it.toDouble() }
    }
}
