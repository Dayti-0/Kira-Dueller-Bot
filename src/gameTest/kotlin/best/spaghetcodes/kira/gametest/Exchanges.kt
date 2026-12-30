package best.spaghetcodes.kira.gametest

import best.spaghetcodes.kira.bot.Bot
import best.spaghetcodes.kira.core.mc
import net.minecraft.util.Vec3
import kotlin.math.abs

/** Ce que fait le joueur juste après chaque coup d'épée, donné ou reçu, vu depuis son propre jeu. */
class Exchanges {

    /** Un coup reçu : où était le joueur, et dans quel sens le coup le pousse. */
    private class Blow(val tick: Int, val x: Double, val z: Double, val away: Vec3)

    /** Coups reçus en courant vers l'adversaire, les pieds au sol. */
    var blows = 0
        private set

    /** Parmi eux, ceux où il a sauté dans le même tick. */
    var jumps = 0
        private set

    var given = 0
        private set
    var taken = 0
        private set

    /** Coups donnés après lesquels il a reculé. */
    var stepsBack = 0
        private set

    /** Blocs perdus en moyenne une demi-seconde après un coup reçu en courant. */
    val push: Double
        get() = if (pushes.isEmpty()) 0.0 else pushes.average()

    private val pushes = ArrayList<Double>()
    private val pending = ArrayList<Blow>()
    private var ticks = 0
    private var wasOnGround = false
    private var lastX = 0.0
    private var lastZ = 0.0
    private var gaveAt = Int.MIN_VALUE / 2

    /** À appeler à la fin de chaque tick. Vrai juste avant que l'un des deux n'ait donné assez de coups pour gagner. */
    fun isOver(duel: Duel): Boolean {
        tick(duel)
        return maxOf(given, taken) >= duel.rules.hitsToWin - 3
    }

    private fun tick(duel: Duel) {
        val player = mc.thePlayer ?: return
        val opponent = Bot.match?.opponent ?: return
        ticks++
        taken = duel.hitsTaken
        if (duel.swordHits > given) {
            given = duel.swordHits
            gaveAt = ticks
        }
        val forward = player.movementInput.moveForward
        if (forward < 0 && ticks - gaveAt <= STEP_BACK_TICKS) {
            stepsBack++
            gaveAt = Int.MIN_VALUE / 2
        }
        // Le jeu a donné 10 au moment du coup, puis le tick qui vient de finir en a retiré un
        if (player.hurtTime == 9 && wasOnGround && forward > 0) {
            blows++
            if (abs(player.motionY - JUMP_SPEED) < 0.002) jumps++
            pending += Blow(ticks, lastX, lastZ, Vec3(lastX - opponent.posX, 0.0, lastZ - opponent.posZ).normalize())
        }
        pending.removeAll {
            val isOver = ticks - it.tick >= PUSH_TICKS
            if (isOver) pushes += (player.posX - it.x) * it.away.xCoord + (player.posZ - it.z) * it.away.zCoord
            isOver
        }
        wasOnGround = player.onGround
        lastX = player.posX
        lastZ = player.posZ
    }

    private companion object {
        /** Vitesse vers le haut à la fin du tick où un saut commence. Un coup d'épée en donne une autre. */
        const val JUMP_SPEED = 0.3332

        const val PUSH_TICKS = 10

        /** Le jeu du joueur apprend un coup donné un ou deux ticks après le serveur. */
        const val STEP_BACK_TICKS = 6
    }
}
