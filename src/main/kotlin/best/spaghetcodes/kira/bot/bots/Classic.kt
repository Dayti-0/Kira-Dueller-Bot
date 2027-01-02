package best.spaghetcodes.kira.bot.bots

import best.spaghetcodes.kira.bot.Match
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.tuning.ParamValues
import best.spaghetcodes.kira.utils.EntityUtils
import best.spaghetcodes.kira.utils.RandomUtils
import net.minecraft.entity.player.EntityPlayer

/** Classic, première version : fonce en sautant dès le début, jusqu'au premier tir à l'arc. */
class Classic(match: Match, values: ParamValues) : RodBowFighter(match, values, ClassicParams.chase()) {

    private var isRushing = true
    private var jumpedAt = 0L

    override fun onStart() {
        super.onStart()
        startFight()
        Movement.startSprinting()
    }

    /** Un duel se finit en une quinzaine de secondes : une flèche gardée est une flèche perdue. */
    override val freeShotDistance: ClosedFloatingPointRange<Float>
        get() = EARLY_SHOT_DISTANCE

    override fun onSearch(player: EntityPlayer) = updateJump(player, Float.MAX_VALUE)

    override fun updateJump(player: EntityPlayer, distance: Float) {
        if (isRushing) Movement.startJumping() else Movement.stopJumping()
    }

    override fun onBowDrawn() {
        isRushing = false
    }

    override fun jumpToClose(player: EntityPlayer, opponent: EntityPlayer, distance: Float) {
        if (isRushing || !player.onGround) return
        val pause = when {
            distance > 8f -> 520
            distance >= 4.5f && (opponentWatch.stillFor >= 6 || EntityUtils.entityFacingAway(player, opponent)) -> 720
            else -> return
        }
        if (now() - jumpedAt >= pause) hop(150..230)
    }

    private fun hop(holdMs: IntRange) {
        Movement.singleJump(RandomUtils.randomIntInRange(holdMs))
        jumpedAt = now()
    }
}
