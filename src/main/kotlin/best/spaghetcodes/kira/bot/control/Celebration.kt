package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.bot.player.FullTurn
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.RandomUtils
import best.spaghetcodes.kira.utils.Task
import best.spaghetcodes.kira.utils.Tasks
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.MathHelper

/** Petite danse après une victoire : accroupissements et tours sur soi-même. La recherche de partie attend qu'elle soit finie. */
object Celebration {

    private val steps = ArrayList<Task>()
    private var endsAt = 0L

    private val fullTurn = FullTurn()
    private var wantsToTurn = false

    /** Le regard au début des tours : ils y reviennent. */
    private var startYaw = 0f

    fun start(sneaks: Boolean, turns: Boolean) {
        cancel()
        var delay = 0
        if (sneaks) delay = sneak()
        if (turns && Whim.strikes(TURNS_CHANCE)) {
            wantsToTurn = true
            delay = maxOf(delay, TURNS_MS)
        }
        if (delay > 0) endsAt = Clock.now() + delay + 200
    }

    /** Prévoit les accroupissements, et rend le temps qu'ils prennent. */
    private fun sneak(): Int {
        var delay = 0
        val cycles = RandomUtils.randomIntInRange(4, 6)
        for (cycle in 1..cycles) {
            steps += Tasks.session.after(delay, Movement::startSneaking)
            delay += RandomUtils.randomIntInRange(70, 140)
            steps += Tasks.session.after(delay, Movement::stopSneaking)
            if (cycle < cycles) delay += RandomUtils.randomIntInRange(60, 110)
        }
        return delay
    }

    /** À appeler à chaque demi-tick. Vrai tant que les tours tiennent le regard. */
    fun turn(player: EntityPlayer): Boolean {
        if (wantsToTurn) {
            wantsToTurn = false
            startYaw = player.rotationYaw
            fullTurn.start(if (RandomUtils.randomBool()) 0f else -0.01f, turns = TURNS)
        }
        val step = fullTurn.step(MathHelper.wrapAngleTo180_float(startYaw - player.rotationYaw)) ?: return false
        player.rotationYaw += step
        return true
    }

    fun cancel() {
        wantsToTurn = false
        fullTurn.cancel()
        endsAt = 0L
        if (steps.isEmpty()) return
        steps.forEach(Task::cancel)
        steps.clear()
        Movement.stopSneaking()
    }

    fun remainingMs(): Int = (endsAt - Clock.now()).coerceAtLeast(0L).toInt()

    private const val TURNS = 2
    private const val TURNS_CHANCE = 50

    /** Un peu plus que ce que durent les tours. */
    private const val TURNS_MS = 1100
}
