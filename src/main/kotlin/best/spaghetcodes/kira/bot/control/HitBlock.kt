package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.Match
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.core.HitBlockMode
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.Extensions.getVelocity
import best.spaghetcodes.kira.utils.RandomUtils
import best.spaghetcodes.kira.utils.Tasks
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.item.ItemSword
import net.minecraft.util.Vec3

/** « Hit & Block » : bloque brièvement à l'épée juste après avoir touché. Un objet par partie. */
class HitBlock(private val match: Match) {

    private var blockingUntil = 0L
    private var hitsSinceBlock = 0
    private var hitsWanted = 0
    private var previousHitAt = 0L

    val isActive: Boolean
        get() = Clock.now() < blockingUntil

    fun onHitLanded(player: EntityPlayer) {
        val opponent = match.opponent ?: return
        if (!Kira.settings.hitBlock || !match.mode.hasSwordBlock) return
        if (player.heldItem?.item !is ItemSword) return
        val distance = EntityUtils.getDistanceNoY(player, opponent)
        if (distance > MAX_DISTANCE) return

        when (Kira.settings.blockMode) {
            HitBlockMode.CHANCE -> if (!isActive && isLucky()) block()
            HitBlockMode.HITS -> countHit()
            HitBlockMode.PREDICTION -> if (!isActive && isTradeLikely(player, opponent, distance) && isLucky()) {
                block((Kira.settings.hitBlockDurationTicks * TICK_MS).coerceAtLeast(10), 0)
            }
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

    private fun block(
        durationMs: Int = RandomUtils.randomIntInRange(40, 80),
        delayMs: Int = RandomUtils.randomIntInRange(0, 20)
    ) {
        blockingUntil = Clock.now() + delayMs + durationMs
        Tasks.match.after(delayMs) {
            // Le coup peut avoir été suivi d'un changement d'objet.
            if (mc.thePlayer?.heldItem?.item is ItemSword && !Mouse.isRightDown) Mouse.rightClick(durationMs)
        }
    }

    /** Bloquer ne sert que si l'adversaire peut rendre le coup, pas quand il est en train de reculer. */
    private fun isTradeLikely(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean {
        val settings = Kira.settings
        if (distance >= settings.hitBlockTradeDistance) return false

        val now = Clock.now()
        val sinceLanded = now - match.lastHitLandedAt
        if (sinceLanded > settings.recentHitTargetTicks * TICK_MS) return false

        val towards = Vec3(opponent.posX - player.posX, 0.0, opponent.posZ - player.posZ).normalize()
        val retreat = opponent.getVelocity().dotProduct(towards)
        val sinceTaken = now - match.lastHitTakenAt
        val recentTrade = match.lastHitTakenAt > 0 && sinceTaken <= settings.recentHitSelfTicks * TICK_MS
        // Une esquive latérale ne crée pas de distance. Seul le recul dans l'axe du coup compte.
        val movingAway = retreat > 0.06 && distance > match.previousDistance && match.previousDistance > 0
        if (movingAway && sinceLanded <= settings.hitBlockComboTicks * TICK_MS) return false
        if (player.hurtTime > settings.hitBlockDurationTicks + 1 || opponent.isUsingItem && !opponent.isBlocking) return false
        if (!isFacing(opponent, player)) return false
        val closing = player.getVelocity().dotProduct(towards) - retreat
        val expected = distance - closing.coerceIn(-0.4, 0.4) * minOf(settings.hitBlockDurationTicks, 3)
        return expected <= settings.hitBlockTradeDistance && (recentTrade || expected < 3.3)
    }

    private fun isFacing(from: EntityPlayer, to: EntityPlayer): Boolean {
        val look = Vec3(from.lookVec.xCoord, 0.0, from.lookVec.zCoord).normalize()
        val direction = Vec3(to.posX - from.posX, 0.0, to.posZ - from.posZ).normalize()
        return look.dotProduct(direction) > 0.7
    }

    private companion object {
        const val MAX_DISTANCE = 4f
        const val FORGET_HITS_MS = 2000L
        const val TICK_MS = 50
    }
}
