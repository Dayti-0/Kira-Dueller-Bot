package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.bot.Match
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.core.HitBlockMode
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.RandomUtils
import best.spaghetcodes.kira.utils.Task
import best.spaghetcodes.kira.utils.Tasks
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.item.ItemSword

/**
 * « Hit & Block » : bloque à l'épée pour prendre moins de dégâts. Un objet par partie.
 *
 * Au hasard ou par coups, le blocage est bref et suit un coup qui a touché. En mode Prédiction, [SwordGuard] lève l'épée
 * un tick après le clic et décide quand la baisser.
 *
 * Parer sans avoir frappé est une attitude à part, qui ne dépend pas du « Hit & Block ».
 */
class HitBlock(private val match: Match, delay: HitDelay) {

    /** En NoDebuff, on s'écarte sans cesse pour se soigner : lever l'épée plus longtemps y fait perdre. */
    private val guard = SwordGuard(delay, expectsChain = match.mode != BotMode.NODEBUFF)
    private val sight = GuardSight()

    /** Le clic droit qui tient l'épée levée : le bot ne relâche que celui-là, jamais celui d'une stratégie. */
    private var hold: Task? = null
    private var loweredAt = 0L

    private var blockingUntil = 0L
    private var hitsSinceBlock = 0
    private var hitsWanted = 0
    private var previousHitAt = 0L

    val isActive: Boolean
        get() = isGuarding || Clock.now() < blockingUntil

    private val isGuarding: Boolean
        get() = Mouse.isHolding(hold)

    /** En Combo, les coups s'enchaînent sans protection : c'est toujours au bot de frapper. */
    private val canGuard: Boolean
        get() = match.mode.hasSwordBlock && match.mode != BotMode.COMBO

    private val predicts: Boolean
        get() = canGuard && Kira.settings.hitBlock && Kira.settings.blockMode == HitBlockMode.PREDICTION

    private val parries: Boolean
        get() = canGuard && Kira.settings.idleGuard

    /** Lever l'épée arrête la course, la baisser la relance : le prochain coup repoussera fort, sans autre geste. */
    val hasResetSprint: Boolean
        get() = (predicts || parries) && (isGuarding || Clock.now() - loweredAt < SPRINT_RESET_MS)

    // --- Prédiction, et parade sans frapper

    /**
     * À appeler au début de chaque tick, avant les clics.
     *
     * @param areHandsFree la stratégie ne se sert ni de la canne, ni de l'arc, ni d'un autre objet
     */
    fun tick(player: EntityPlayer, opponent: EntityPlayer, areHandsFree: Boolean) {
        sight.observe(player, opponent)
        // Mort ou devenu spectateur, il ne menace plus personne
        if (!predicts && !parries || !opponent.isEntityAlive || EntityUtils.isOutOfPlay(opponent)) return lower()
        val parriesNow = parries && sight.isThreatened(player, opponent)
        val wantsGuard = guard.update(Clock.now(), parriesNow, sight.canStrike(player, opponent))
        if (wantsGuard && areHandsFree && isHoldingSword(player)) raise() else lower()
    }

    /**
     * Le bot clique sur l'adversaire. S'il doit toucher, [tick] lèvera l'épée au tick suivant, et pas avant : lever l'épée
     * arrête la course, et un serveur qui reçoit les deux dans le même tick retire son élan au coup. Dans de vrais duels,
     * un coup sur dix le gardait alors, contre trois sur quatre quand l'épée ne montait pas dans le même tick.
     */
    fun onAttack(player: EntityPlayer, opponent: EntityPlayer) {
        if (!predicts && !parries || !isHoldingSword(player)) return
        guard.onClick(Clock.now(), predicts && sight.canHitBack(player, opponent))
    }

    fun onOpponentHurt() = guard.onOpponentHurt(Clock.now())

    fun onHurt() = guard.onHurt(Clock.now())

    private fun raise() {
        if (!isGuarding && Mouse.isRightSeen) hold = Mouse.rightClick(MAX_HOLD_MS)
    }

    private fun lower() {
        if (isGuarding) {
            Mouse.releaseRight()
            loweredAt = Clock.now()
        }
        hold = null
    }

    private fun isHoldingSword(player: EntityPlayer) = player.heldItem?.item is ItemSword

    // --- Au hasard, ou par coups

    fun onHitLanded(player: EntityPlayer) {
        val opponent = match.opponent ?: return
        if (!Kira.settings.hitBlock || !match.mode.hasSwordBlock) return
        if (!isHoldingSword(player) || EntityUtils.getDistanceNoY(player, opponent) > MAX_DISTANCE) return

        when (Kira.settings.blockMode) {
            HitBlockMode.CHANCE -> if (!isActive && isLucky()) block()
            HitBlockMode.HITS -> countHit()
            HitBlockMode.PREDICTION -> {}
        }
        previousHitAt = Clock.now()
    }

    private fun countHit() {
        if (Clock.now() - previousHitAt > FORGET_HITS_MS) {
            hitsSinceBlock = 0
            hitsWanted = 0
        }
        hitsSinceBlock++
        if (isActive) return
        if (hitsWanted == 0) {
            val range = Kira.settings.hitsBeforeBlock
            hitsWanted = RandomUtils.randomIntInRange(range.first, range.last)
        }
        if (hitsSinceBlock >= hitsWanted) {
            block()
            hitsSinceBlock = 0
            hitsWanted = 0
        }
    }

    private fun isLucky(): Boolean {
        val chance = Kira.settings.hitBlockChance
        return chance > 0 && RandomUtils.randomIntInRange(1, 100) <= chance
    }

    private fun block() {
        val durationMs = RandomUtils.randomIntInRange(40, 80)
        val delayMs = RandomUtils.randomIntInRange(0, 20)
        blockingUntil = Clock.now() + delayMs + durationMs
        Tasks.match.after(delayMs) { Mouse.rightClick(durationMs) }
    }

    private companion object {
        const val MAX_DISTANCE = 4f
        const val FORGET_HITS_MS = 2000L
        const val SPRINT_RESET_MS = 150L

        /** Quoi qu'il arrive, le bouton est relâché au bout de ce temps. */
        const val MAX_HOLD_MS = 800
    }
}
