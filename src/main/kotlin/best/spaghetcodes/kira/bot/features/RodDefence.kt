package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.Match
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.RandomUtils
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.potion.Potion
import net.minecraft.util.Vec3

/**
 * En dernier recours, tient l'adversaire à distance à coups de canne, le temps de regagner de la vie.
 *
 * Chaque hameçon qui touche lui fait perdre quatre blocs : un sur deux suffit à le garder hors de portée. Entre les
 * lancers, le bot va là où il garde de la place derrière lui, voir [Retreat]. Si l'adversaire passe quand même,
 * l'épée prend le relais.
 */
class RodDefence(private val match: Match, private val rod: RodTactics, private val opponentWatch: OpponentWatch) {

    private val opponentLife = OpponentLife()
    private val recovery = Recovery()

    /** Le bot se tient à l'écart en ce moment. */
    var isHolding = false
        private set

    private val retreat = Retreat()

    /** Sens dans lequel tourner quand les deux se valent. Il change souvent : le bot est plus dur à suivre. */
    private var side = Side.random()
    private var turnAt = 0L

    private var space: OpenSpace? = null
    private var seenAt = 0L

    /** À appeler à chaque passage. Vrai si la stratégie ne doit rien faire d'autre. */
    fun tick(player: EntityPlayer, opponent: EntityPlayer, distance: Float, allowed: Boolean = true): Boolean {
        if (!allowed || !isWanted(player, opponent) || distance < SWORD_DISTANCE || !Kira.settings.rodDefence || !Inventory.has("rod")) {
            stop()
            return false
        }
        isHolding = true
        Movement.stopJumping()
        val hisSpeed = speed(opponent)
        move(player, opponent, hisSpeed)
        val range = if (opponentWatch.isDrawingBow) LONG_CAST else CAST + (hisSpeed - 1).toFloat() * 4
        if (!rod.isBusy && distance <= range && canPush(opponent, distance)) rod.cast(opponent, distance)
        return true
    }

    private fun isWanted(player: EntityPlayer, opponent: EntityPlayer): Boolean {
        opponentLife.update(player.health, opponent.health, match.hitsLanded)
        val board = DuelBoard.read()
        return recovery.update(
            mine = player.health + player.absorptionAmount,
            his = board.lifeOf(opponent.name) ?: (opponentLife.value + opponent.absorptionAmount),
            targetHearts = Kira.settings.recoveryHearts,
            timeLeftMs = board.timeLeftMs ?: (match.startedAt + USUAL_DURATION_MS - Clock.now())
        )
    }

    private fun stop() {
        if (!isHolding) return
        isHolding = false
        Movement.stopBackward()
        Strafe.stop()
    }

    /** Un coup de plus ne repousse pas l'adversaire tant qu'il recule du précédent : l'hameçon doit arriver après. */
    private fun canPush(opponent: EntityPlayer, distance: Float): Boolean =
        opponent.hurtTime <= distance / HOOK_SPEED + 1

    private fun speed(player: EntityPlayer): Double =
        player.getActivePotionEffect(Potion.moveSpeed)?.let { 1.0 + 0.2 * (it.amplifier + 1) } ?: 1.0

    private fun move(player: EntityPlayer, opponent: EntityPlayer, hisSpeed: Double) {
        val now = Clock.now()
        if (now >= turnAt) {
            side = side.opposite
            turnAt = now + RandomUtils.randomIntInRange(1000, 2000)
        }
        val look = EntityUtils.get2dLookVec(player)
        val way = retreat.choose(
            player.posX, player.posZ, look.xCoord, look.zCoord, opponent.posX, opponent.posZ, spaceAround(player), side,
            speed(player), hisSpeed
        )
        if (way.forward > 0) Movement.startForward() else Movement.stopForward()
        if (way.forward < 0) Movement.startBackward() else Movement.stopBackward()
        if (way.left == 0) Strafe.stop() else Strafe.towards(Side.left(way.left > 0))
    }

    /** Les murs ne bougent pas : inutile de les relever à chaque passage. */
    private fun spaceAround(player: EntityPlayer): OpenSpace {
        val now = Clock.now()
        val known = space
        if (known != null && now - seenAt < LOOK_AGAIN_MS) return known
        seenAt = now
        return OpenSpace(player.posX, player.posZ) { dx, dz -> WorldUtils.roomTowards(player, Vec3(dx, 0.0, dz), SIGHT) }.also { space = it }
    }

    private companion object {
        /** De plus près, un coup d'épée repousse mieux que la canne. */
        const val SWORD_DISTANCE = 3.3f

        /** Plus loin, un hameçon manque souvent sa cible. */
        const val CAST = 9f

        /** Celui qui bande son arc ne bouge presque plus, et l'hameçon dévie son tir. */
        const val LONG_CAST = 11f

        /** En blocs par tick. */
        const val HOOK_SPEED = 1.4f

        /** Durée d'un duel, quand le serveur ne montre pas le temps restant. */
        const val USUAL_DURATION_MS = 300_000L

        /** Les murs sont relevés à cette fréquence, jusqu'à ce nombre de blocs. */
        const val LOOK_AGAIN_MS = 250L
        const val SIGHT = 20
    }
}
