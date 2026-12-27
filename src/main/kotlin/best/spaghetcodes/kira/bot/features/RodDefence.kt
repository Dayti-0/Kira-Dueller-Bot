package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.Match
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer

/**
 * En dernier recours, tient l'adversaire à distance à coups de canne, le temps de regagner de la vie.
 *
 * Chaque hameçon qui touche lui fait perdre quatre blocs. Le bot recule à petits pas et enchaîne les lancers : un
 * sur deux suffit à le garder hors de portée. S'il passe quand même, l'épée prend le relais.
 */
class RodDefence(private val match: Match, private val rod: RodTactics, private val opponentWatch: OpponentWatch) {

    private val opponentLife = OpponentLife()
    private val recovery = Recovery()

    /** Le bot se tient à l'écart en ce moment. */
    var isHolding = false
        private set
    private var side = Side.random()

    /** À appeler à chaque passage. Vrai si la stratégie ne doit rien faire d'autre. */
    fun tick(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean {
        if (!isWanted(player, opponent) || distance < SWORD_DISTANCE || !Kira.settings.rodDefence || !Inventory.has("rod")) {
            stop()
            return false
        }
        isHolding = true
        Movement.stopForward()
        Movement.stopJumping()
        if (distance < COMFORT_DISTANCE) {
            backOff(player)
        } else {
            Movement.stopBackward()
            Strafe.wander()
        }
        val range = if (opponentWatch.isDrawingBow) LONG_CAST else CAST
        if (!rod.isBusy && distance <= range && canPush(opponent, distance)) rod.cast(opponent, distance)
        return true
    }

    private fun isWanted(player: EntityPlayer, opponent: EntityPlayer): Boolean {
        opponentLife.update(player.health, opponent.health, match.hitsLanded)
        val board = DuelBoard.read()
        return recovery.update(
            mine = player.health + player.absorptionAmount,
            his = board.lifeOf(opponent.name) ?: (opponentLife.value + opponent.absorptionAmount),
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

    /** Recule tout droit, ou le long du mur s'il y en a un derrière. */
    private fun backOff(player: EntityPlayer) {
        val left = if (side == Side.LEFT) 1 else -1
        val ways = listOf(BACK to 0, BACK to left, 0 to left, BACK to -left, 0 to -left)
        val (forward, sideways) = ways.firstOrNull { hasRoom(player, it.first, it.second) } ?: ways.first()
        if (sideways == -left) side = side.opposite
        if (forward == BACK) Movement.startBackward() else Movement.stopBackward()
        if (sideways == 0) Strafe.stop() else Strafe.towards(side)
    }

    private fun hasRoom(player: EntityPlayer, forward: Int, left: Int): Boolean {
        val direction = Movement.direction(player, forward, left) ?: return true
        return WorldUtils.hasRoom(player, direction, ROOM)
    }

    private companion object {
        /** De plus près, un coup d'épée repousse mieux que la canne. */
        const val SWORD_DISTANCE = 3.3f
        const val COMFORT_DISTANCE = 6f

        /** Plus loin, un hameçon manque souvent sa cible. */
        const val CAST = 9f

        /** Celui qui bande son arc ne bouge presque plus, et l'hameçon dévie son tir. */
        const val LONG_CAST = 11f

        /** En blocs par tick. */
        const val HOOK_SPEED = 1.4f

        /** Durée d'un duel, quand le serveur ne montre pas le temps restant. */
        const val USUAL_DURATION_MS = 300_000L

        const val BACK = -1
        const val ROOM = 3
    }
}
