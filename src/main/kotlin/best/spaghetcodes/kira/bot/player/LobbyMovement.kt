package best.spaghetcodes.kira.bot.player

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.LobbyWalk
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.Extensions.rotateLeft
import best.spaghetcodes.kira.utils.RandomUtils
import best.spaghetcodes.kira.utils.WorldUtils
import net.minecraft.entity.player.EntityPlayer
import kotlin.math.abs

/** Choisit un chemin dégagé dans la salle d'attente et tourne progressivement pour le suivre. */
object LobbyMovement {
    private var kind: LobbyWalk? = null
    private var turnLeft = 0f
    private var turnSpeed = 0f
    private var nextTurn = 0
    private var nextJump = 0

    fun start(wanted: LobbyWalk) {
        if (!Kira.settings.lobbyMovement || wanted == kind) return
        stop()
        kind = wanted
        turnLeft = 0f
        turnSpeed = 0f
        nextTurn = 0
        nextJump = RandomUtils.randomIntInRange(3, 14)
    }

    fun stop() {
        if (kind == null) return
        kind = null
        Movement.clearAll()
    }

    fun tick(player: EntityPlayer) {
        val small = (kind ?: return) == LobbyWalk.SUMO
        if (!Kira.settings.lobbyMovement) return stop()
        val look = EntityUtils.get2dLookVec(player)
        val room = WorldUtils.roomTowards(player, look, 6)
        if (--nextTurn <= 0 || (room < 4 && abs(turnLeft) < 20 && nextTurn > 5)) {
            val sign = if (RandomUtils.randomBool()) 1 else -1
            val offset = RandomUtils.randomIntInRange(15, 40)
            // À place égale, préférer une courbe à un demi-tour sur place.
            val candidates = listOf(offset, -offset, 60, -60, 90, -90, 125, -125, 160, -160, 180)
            turnLeft = (candidates.maxByOrNull {
                WorldUtils.roomTowards(player, look.rotateLeft(it * sign.toDouble()), if (small) 6 else 10) - abs(it) / 100.0
            } ?: 0) * sign.toFloat()
            nextTurn = if (small) RandomUtils.randomIntInRange(16, 32) else RandomUtils.randomIntInRange(24, 70)
        }
        val wanted = (turnLeft * 0.3f).coerceIn(-12f, 12f)
        turnSpeed += (wanted - turnSpeed).coerceIn(-3f, 3f)
        val step = turnSpeed.coerceIn(minOf(0f, turnLeft), maxOf(0f, turnLeft))
        player.rotationYaw -= step
        turnLeft -= step
        player.rotationPitch *= 0.85f

        if (room < 1.5) Movement.stopForward() else {
            Movement.startSprinting()
            Movement.startForward()
        }
        if (--nextJump <= 0 && player.onGround && room >= 5 && abs(turnLeft) < 35) {
            Movement.singleJump(100)
            nextJump = if (small) RandomUtils.randomIntInRange(16, 44) else 1
        }
    }
}
