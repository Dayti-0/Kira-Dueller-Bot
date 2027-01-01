package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.abs

/**
 * Tient tête à un adversaire perché sur ses blocs, hors de portée de l'épée.
 *
 * Tant qu'il a des flèches, le bot reste au loin et lui tire dessus, mais seulement quand il voit son corps : de trop
 * près, toutes les flèches se plantent sous ses blocs. Sans flèche, ou s'il ne voit rien à viser, il vient au pied de la
 * tour et l'en fait tomber d'un coup de canne. Si rien ne peut l'atteindre, il attend au loin qu'il redescende. Il ne
 * s'arrête jamais de bouger : le serveur le croirait parti.
 */
class Standoff(private val bow: BowShooter, private val rod: RodTactics, private val watch: OpponentWatch) {

    private var since = 0L

    /** Depuis quand ses blocs le cachent aux flèches. */
    private var hiddenSince = 0L

    // --- L'assaut à la canne

    /** D'où l'hameçon l'atteindrait, ou null. */
    private var spot: HookPath.Spot? = null
    private var lookAgainAt = 0L
    private var casts = 0
    private var lifeAtStart = 0f
    private var restUntil = 0L

    /** Le bot vient au pied de sa tour, ou y est déjà. */
    var isBesieging = false
        private set

    /** À appeler à chaque passage tant que l'adversaire est perché, une fois les flèches esquivées. */
    fun tick(player: EntityPlayer, opponent: EntityPlayer, distance: Float) {
        val now = Clock.now()
        if (since == 0L) {
            since = now
            hiddenSince = now
            Movement.stopJumping()
            Aim.heldYaw = null
        }
        Mouse.stopClicking()
        val hasArrows = Inventory.has("bow") && Inventory.count("arrow") > 0
        val isInView = isInView(player, opponent)
        if (isInView || distance > SHOT_DISTANCE.endInclusive) hiddenSince = now
        val areArrowsUseless = !hasArrows || isBesieging || now - hiddenSince >= HIDDEN_MS
        isBesieging = areArrowsUseless && canBesiege(player, opponent, distance)
        if (isBesieging) return besiege(player, opponent, distance)
        Aim.heldShot = null
        // L'adversaire attend peut-être lui aussi : se montrer de temps en temps lui donne envie de descendre
        val isLuring = (now - since) % (WAIT_MS + LURE_MS) >= WAIT_MS
        keepAt(distance, if (isLuring) LURE_DISTANCE else if (hasArrows) VIEW_DISTANCE else WAIT_DISTANCE, SLACK)
        Strafe.wander()
        if (bow.isBusy || Mouse.isRightDown) return
        if (hasArrows && distance in SHOT_DISTANCE && isInView) bow.shoot()
        else if (!rod.isBusy && !Inventory.isHolding("sword")) Inventory.select("sword")
    }

    fun stop() {
        if (since == 0L) return
        since = 0L
        isBesieging = false
        Aim.heldShot = null
        casts = 0
        restUntil = 0L
        Strafe.stop()
        Movement.stopBackward()
        Movement.startForward()
    }

    /** Rien entre les yeux du bot et le milieu de son corps, là où vont les flèches. */
    fun isInView(player: EntityPlayer, opponent: EntityPlayer): Boolean {
        val eyes = Vec3(player.posX, player.posY + player.eyeHeight, player.posZ)
        val body = Vec3(opponent.posX, opponent.posY + BODY_CENTER, opponent.posZ)
        return mc.theWorld.rayTraceBlocks(eyes, body, false, true, false) == null
    }

    /** Faux aussi devant un archer qui a encore tout son temps pour viser le bot pendant qu'il approche. */
    private fun canBesiege(player: EntityPlayer, opponent: EntityPlayer, distance: Float): Boolean {
        val now = Clock.now()
        if (now < restUntil || !Inventory.has("rod")) return false
        if (distance > NEAR && watch.usedBowWithin(ARCHER_MS)) return false
        val life = player.health + player.absorptionAmount
        if (!isBesieging) {
            casts = 0
            lifeAtStart = life
        } else if (casts >= MAX_CASTS && !rod.isBusy || life <= lifeAtStart - MAX_LOSS) {
            restUntil = now + REST_MS
            return false
        }
        if (now >= lookAgainAt) {
            lookAgainAt = now + LOOK_AGAIN_MS
            spot = HookPath.bestSpot(player, opponent)
        }
        return spot != null
    }

    private fun besiege(player: EntityPlayer, opponent: EntityPlayer, distance: Float) {
        val spot = spot ?: return
        keepAt(distance, spot.distance - HOOK_SLACK, 2 * HOOK_SLACK)
        // Face à lui, aller à gauche augmente l'angle
        val turn = Math.toDegrees(spot.heading - HookPath.headingOf(player, opponent)).let { MathHelper.wrapAngleTo180_double(it) }
        if (abs(turn) > SAME_SIDE) Strafe.towards(Side.left(turn > 0)) else Strafe.wander()
        val way = if (distance <= NEAR) HookPath.find(opponent, Vec3(player.posX, player.posY, player.posZ)) else null
        Aim.heldShot = way?.shot
        if (rod.isBusy || bow.isBusy || Mouse.isRightDown) return
        // Déjà touché, il tombe peut-être
        if (way != null && rod.isReady && opponent.hurtTime == 0) {
            casts++
            rod.cast(opponent, distance)
        } else if (!Inventory.isHolding("sword")) Inventory.select("sword")
    }

    private fun keepAt(distance: Float, wanted: Float, slack: Float) {
        if (distance < wanted) Movement.startBackward() else Movement.stopBackward()
        if (distance > wanted + slack) Movement.startForward() else Movement.stopForward()
    }

    private companion object {
        const val BODY_CENTER = 0.9

        /** D'où l'on voit par-dessus le bord de ses blocs, et portée où une flèche touche encore souvent. */
        const val VIEW_DISTANCE = 20f
        val SHOT_DISTANCE = 6f..30f

        /** Assez loin pour voir venir ses flèches. */
        const val WAIT_DISTANCE = 26f
        const val SLACK = 4f
        const val HIDDEN_MS = 3000L

        const val LURE_DISTANCE = 10f
        const val WAIT_MS = 40_000L
        const val LURE_MS = 10_000L

        /** Écart permis avec la place d'où lancer la canne, en blocs puis en degrés. */
        const val HOOK_SLACK = 0.5f
        const val SAME_SIDE = 20.0
        const val LOOK_AGAIN_MS = 500L

        /** Assez près pour que la canne parte avant sa flèche. */
        const val NEAR = 8f
        const val ARCHER_MS = 4000L

        /** L'assaut ne donne rien, ou coûte trop cher : le bot repart au loin un moment. */
        const val MAX_CASTS = 8
        const val MAX_LOSS = 5f
        const val REST_MS = 20_000L
    }
}
