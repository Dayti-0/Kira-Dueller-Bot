package simulateur

import best.spaghetcodes.kira.bot.features.PotionSwirls
import net.minecraft.client.multiplayer.WorldClient
import net.minecraft.potion.Potion
import net.minecraft.util.MathHelper
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/** Façon de jouer d'un adversaire. Distances en blocs et durées en ticks, telles qu'il les voit sur son écran. */
data class Style(
    val name: String,
    val delayMs: Double = 55.0,

    /** Chance, à chaque décision à portée de canne, de la lancer plutôt que d'avancer. */
    val rodShare: Double = 0.3,

    /** Chance de relancer aussitôt, sans attendre de voir si l'hameçon a touché. */
    val chain: Double = 0.2,
    val castDistance: ClosedFloatingPointRange<Double> = 3.6..8.5,

    /** Chance de foncer à l'épée après un lancer de près, et de lancer la canne dès qu'un coup l'a repoussé. */
    val rush: Double = 0.5,
    val counter: Double = 0.3,

    /** Temps qu'il laisse à l'hameçon après son arrivée, avant de reprendre l'épée. */
    val patience: Double = 1.0,

    /** Écart type de sa visée, en degrés. */
    val aim: Double = 4.0,

    /** Ce qu'il prévoit de la course de Kira quand il lance : 1 pour viser juste là où Kira sera s'il ne tourne pas. */
    val lead: Double = 0.7,
    val cps: Double = 9.0,

    /** Ce qu'il fait de ses jambes à portée de canne : part du temps à avancer, puis à reculer. Le reste, il tourne sur place. */
    val advance: Double = 0.7,
    val retreat: Double = 0.1,

    /** Chance de relâcher « avancer » après un coup, pour repousser plus fort le suivant. */
    val tap: Double = 0.5,

    /** Il tire à l'arc au-delà de cette distance. */
    val bowFrom: Double = 99.0,
    val headAt: Double = 12.0,
    val appleAt: Double = 11.0,

    /** Chance de s'enfuir en courant avant de manger une pomme, au lieu de reculer devant Kira. */
    val flee: Double = 0.0,

    /** Il refuse le combat : il reste à huit blocs de Kira, et ne fait que lancer sa canne. */
    val refuses: Boolean = false,

    /** Il passe le duel en haut d'une tour de cette hauteur, au milieu du terrain. */
    val tower: Int = 0,

    /** Blocs de chaque côté de lui, là-haut. */
    val towerReach: Int = 0,

    /** Ce que valent ses coups par rapport à ceux de Kira : pour comparer deux façons de jouer, rien ne vaut un duel serré. */
    val strength: Double = 1.0
) {
    /** Le même, avec d'autres valeurs : « aim=3,advance=0.8 ». */
    fun with(changes: String): Style = changes.split(",").filter { it.isNotBlank() }.fold(this) { style, change ->
        val (key, text) = change.split("=")
        val value = text.toDouble()
        when (key) {
            "delay" -> style.copy(delayMs = value)
            "rod" -> style.copy(rodShare = value)
            "chain" -> style.copy(chain = value)
            "rush" -> style.copy(rush = value)
            "counter" -> style.copy(counter = value)
            "near" -> style.copy(castDistance = value..style.castDistance.endInclusive)
            "far" -> style.copy(castDistance = style.castDistance.start..value)
            "aim" -> style.copy(aim = value)
            "lead" -> style.copy(lead = value)
            "patience" -> style.copy(patience = value)
            "cps" -> style.copy(cps = value)
            "advance" -> style.copy(advance = value)
            "retreat" -> style.copy(retreat = value)
            "tap" -> style.copy(tap = value)
            "tower" -> style.copy(tower = value.toInt())
            "reach" -> style.copy(towerReach = value.toInt())
            "bow" -> style.copy(bowFrom = value)
            "flee" -> style.copy(flee = value)
            "strength" -> style.copy(strength = value)
            else -> error("Réglage inconnu : $key")
        }
    }
}

object Styles {
    /** Celui qui bat Kira dans les duels enregistrés : 45 à 60 lancers par minute, et il avance. */
    val rodder = Style("canne", rodShare = 1.0, chain = 0.85, castDistance = 3.0..9.5, aim = 2.0, lead = 0.9, cps = 11.0, advance = 0.55, retreat = 0.2, tap = 0.9)
    val standard = Style("normal", rodShare = 0.35, chain = 0.15, castDistance = 3.8..7.5, aim = 5.0, cps = 9.0, advance = 0.75, retreat = 0.05, bowFrom = 16.0)
    val kiter = Style("fuyard", rodShare = 0.8, chain = 0.4, castDistance = 3.4..9.0, aim = 5.0, cps = 9.0, advance = 0.1, retreat = 0.65, bowFrom = 12.0)
    val rusher = Style("fonceur", rodShare = 0.05, chain = 0.0, aim = 3.5, cps = 12.0, advance = 0.95, retreat = 0.0, tap = 0.8)
    val archer = Style("archer", rodShare = 0.3, chain = 0.2, castDistance = 3.8..7.0, aim = 4.5, cps = 8.0, advance = 0.3, retreat = 0.4, bowFrom = 9.0)

    val dodger = Style("esquiveur", rodShare = 1.0, chain = 1.0, rush = 0.0, counter = 0.0, castDistance = 0.0..9.5, aim = 1.5, lead = 1.0, refuses = true)

    /** Celui qui attend sur sa tour que la bordure fasse le travail. */
    val percher = Style("tour", rodShare = 0.5, aim = 4.0, tower = 9)
    val all = listOf(rodder, standard, kiter, rusher, archer, dodger, percher)
}

/** Un adversaire qui joue comme un humain : il vise un peu à côté, réagit en retard et voit Kira là où il était. */
class Rival(server: Server, self: ServerPlayer, world: WorldClient, private val style: Style) : Client(server, self, world) {

    private enum class Act { FREE, CAST, FLY, HEAD, FLEE, APPLE, BOW }

    private var act = Act.FREE
    private var step = 0
    private var ends = 0
    private var ticks = 0
    private var holdsUse = false

    private var nextDecision = 0
    private var fightsUntil = 0
    private var mealAfter = 0
    private var hasOpened = false

    private var errorYaw = 0.0
    private var errorPitch = 0.0
    private var lead = 0.7
    private var speedX = 0.0
    private var speedZ = 0.0

    private var drive = 1
    private var driveUntil = 0
    private var side = 1
    private var sideUntil = 0
    private var tapFrom = 0
    private var tapUntil = 0
    private var isHopping = true
    private var retreatTo = 0.0

    /** Encore en haut de sa tour. Une fois tombé, il se bat comme les autres. */
    private val isUp get() = style.tower > 0 && me.posY - him.posY > 2.4 && me.onGround

    private val life get() = me.health + me.absorptionAmount
    private fun count(slot: Int) = me.inventory.mainInventory[slot]?.stackSize ?: 0
    private fun hold(slot: Int) { me.inventory.currentItem = slot }
    private fun between(a: Int, b: Int) = a + Chance.nextInt(b - a + 1)

    override fun tick() {
        ticks++
        val distance = hypot(him.posX - me.posX, him.posZ - me.posZ)
        speedX += (him.posX - him.prevPosX - speedX) * 0.35
        speedZ += (him.posZ - him.prevPosZ - speedZ) * 0.35
        look(distance)
        act(distance)
        if (act == Act.FREE || act == Act.FLY && me.inventory.currentItem == Kit.SWORD) strikeIfAimed()
        val (forward, strafe) = steer(distance)
        if (distance > 9 && ticks % 30 == 0) isHopping = Chance.nextDouble() < 0.5
        val hops = act == Act.FLEE || isHopping && distance > 9 && forward > 0 && act == Act.FREE
        play(holdsUse, holdsSprint = true) { moveForward = forward.toFloat(); moveStrafe = strafe.toFloat(); jump = hops }
    }

    // --- Regard

    private fun flight(distance: Double) = -ln((1 - distance * 0.08 / 1.5).coerceAtLeast(0.05)) / 0.0834

    private fun look(distance: Double) {
        // Aveuglé, ou face à un joueur invisible, il ne vise plus qu'à peu près
        val aim = style.aim * if (me.isPotionActive(Potion.blindness)) BLIND_AIM else if (PotionSwirls.INVISIBILITY in PotionSwirls.of(him)) UNSEEN_AIM else 1.0
        errorYaw = errorYaw * SWAY + Chance.nextGaussian() * aim * sqrt(1 - SWAY * SWAY)
        errorPitch = errorPitch * SWAY + Chance.nextGaussian() * aim * 0.6 * sqrt(1 - SWAY * SWAY)
        val isThrowing = act == Act.CAST
        val isShooting = act == Act.BOW
        val ahead = when {
            isThrowing -> (flight(distance) + style.delayMs * 2 / 50 + 2) * lead
            isShooting -> (distance / 2.8 + style.delayMs * 2 / 50 + 2) * lead
            else -> 1.0
        }
        val x = him.posX + speedX * ahead - me.posX
        val z = him.posZ + speedZ * ahead - me.posZ
        val drop = if (isThrowing) 0.018 * flight(distance).let { it * it } else if (isShooting) 0.0035 * distance * distance else 0.0
        val y = him.posY + 1.1 + drop - (me.posY + 1.62)
        // De près, la même erreur de main vise encore le corps : il est plus large à l'écran
        val yaw = Math.toDegrees(atan2(z, x)) - 90 + errorYaw
        val pitch = -Math.toDegrees(atan2(y, hypot(x, z))) + errorPitch
        val turn = MathHelper.wrapAngleTo180_double((if (act == Act.FLEE) awayYaw() else yaw) - me.rotationYaw)
        me.rotationYaw += (turn * FOLLOW).coerceIn(-MAX_TURN, MAX_TURN).toFloat()
        me.rotationPitch += ((pitch - me.rotationPitch) * FOLLOW).coerceIn(-MAX_TURN, MAX_TURN).toFloat()
    }

    /** Le dos tourné à Kira, ou de côté quand le bord du terrain est juste derrière. */
    private fun awayYaw(): Double {
        val yaw = Math.toDegrees(atan2(me.posZ - him.posZ, me.posX - him.posX))
        val turned = listOf(0.0, 50.0, -50.0, 100.0, -100.0).firstOrNull {
            val way = Math.toRadians(yaw + it)
            abs(me.posX + cos(way) * 8) + abs(me.posZ + sin(way) * 8) <= EDGE
        } ?: 0.0
        return yaw + turned - 90
    }

    // --- Gestes

    private fun start(next: Act) { act = next; step = 0 }

    private fun act(distance: Double) {
        holdsUse = false
        step++
        when (act) {
            Act.FREE -> decide(distance)
            Act.CAST -> if (step == 1) hold(Kit.ROD) else {
                rightClick()
                start(Act.FLY)
                ends = (ceil(flight((distance - 0.5).coerceAtLeast(1.0))) + Chance.nextDouble() * style.patience * 2).toInt().coerceIn(2, 11)
            }
            Act.FLY -> if (step == ends) {
                hold(Kit.SWORD)
                act = Act.FREE
                // De près, l'hameçon ouvre la porte au coup d'épée ; de plus loin, mieux vaut relancer
                val chains = Chance.nextDouble() < if (distance < RUSH_RANGE) style.chain * (1 - style.rush) else style.chain
                fightsUntil = ticks + if (chains) 0 else between(12, 24)
                nextDecision = ticks + between(1, 3)
            }
            Act.HEAD -> when (step) {
                1 -> hold(Kit.HEADS)
                2 -> rightClick()
                in 4..9 -> { hold(Kit.SWORD); act = Act.FREE; mealAfter = ticks + between(70, 110) }
            }
            Act.FLEE -> if (distance >= SAFE_RANGE || step > 60) start(Act.APPLE)
            Act.APPLE -> {
                hold(Kit.APPLES)
                if (step == 1) ends = count(Kit.APPLES)
                holdsUse = step > 1
                if (count(Kit.APPLES) < ends || step > 60) { holdsUse = false; hold(Kit.SWORD); act = Act.FREE; mealAfter = ticks + between(70, 110) }
            }
            Act.BOW -> {
                hold(Kit.BOW)
                holdsUse = step in 2..23
                if (step >= 25 || distance < 6) { hold(Kit.SWORD); act = Act.FREE; nextDecision = ticks + between(5, 20) }
            }
        }
    }

    private fun decide(distance: Double) {
        if (!hasOpened && distance > 20 && count(Kit.APPLES) > 0) { hasOpened = true; return start(Act.APPLE) }
        if (ticks >= mealAfter) {
            if (life <= style.headAt && count(Kit.HEADS) > 0) return start(Act.HEAD)
            val isCalm = distance > 5.5 || him.hurtTime > 5
            if (count(Kit.APPLES) > 0 && (life <= style.appleAt && isCalm || life <= 5)) return start(if (Chance.nextDouble() < style.flee) Act.FLEE else Act.APPLE)
        }
        // Touché, il casse l'enchaînement d'un coup de canne avant que Kira ne revienne
        val hasRod = count(Kit.ROD) > 0
        if (hasRod && me.hurtTime == COUNTER_TIME && distance > COUNTER_RANGE && Chance.nextDouble() < style.counter) { lead = 0.5; return start(Act.CAST) }
        if (distance < SWORD_RANGE && !style.refuses) { fightsUntil = maxOf(fightsUntil, ticks + 8); return }
        if (ticks < nextDecision || ticks < fightsUntil && distance < 4.5) return
        nextDecision = ticks + between(2, 6)
        if (hasRod && distance in style.castDistance && Chance.nextDouble() < style.rodShare) {
            lead = style.lead + Chance.nextGaussian() * 0.25
            return start(Act.CAST)
        }
        if (distance > style.bowFrom && count(Kit.ARROWS) > 0 && Chance.nextDouble() < 0.3) { lead = 0.9 + Chance.nextGaussian() * 0.2; start(Act.BOW) }
    }

    private fun strikeIfAimed() {
        if (me.inventory.currentItem != Kit.SWORD || Chance.nextDouble() > style.cps / 20) return
        me.swingItem()
        if (lookedAt(me, him, 1f)?.entityHit !== him) return
        val wasFresh = him.hurtResistantTime <= 10
        strike()
        // Pas dans le même tick : le serveur lui enlèverait l'élan de ce coup, comme à Kira
        if (wasFresh && Chance.nextDouble() < style.tap) { tapFrom = ticks + between(2, 4); tapUntil = tapFrom + between(1, 3) }
    }

    // --- Jambes

    private fun steer(distance: Double): Pair<Double, Double> {
        if (isUp) return 0.0 to 0.0
        if (style.refuses) return keepAway(distance)
        if (ticks >= sideUntil) { side = between(-1, 1); sideUntil = ticks + between(6, 18) }
        if (act == Act.FLEE) return 1.0 to 0.0
        // Au bord du vide, il revient vers le milieu, sauf si Kira est de l'autre côté
        if (Kit.isPlatform && hypot(me.posX, me.posZ) > NEAR_VOID) return (if (me.posX * (him.posX - me.posX) + me.posZ * (him.posZ - me.posZ) < 0) 1.0 else -1.0) to 0.0
        if (act == Act.APPLE) return -1.0 to side.toDouble()
        if (ticks in tapFrom until tapUntil) return 0.0 to side.toDouble()
        if (distance > 9.5 || distance < 3.6 || ticks < fightsUntil) return 1.0 to side.toDouble()
        if (ticks >= driveUntil) {
            val luck = Chance.nextDouble()
            drive = if (luck < style.advance) 1 else if (luck < style.advance + style.retreat) -1 else 0
            driveUntil = ticks + between(8, 20)
        }
        if (drive < 0 && abs(me.posX) + abs(me.posZ) > EDGE) drive = 1
        return drive.toDouble() to (if (drive == 0 && side == 0) 1 else side).toDouble()
    }

    /** Recule vers là où il reste de la place, sans tourner le dos à Kira. */
    private fun keepAway(distance: Double): Pair<Double, Double> {
        if (distance >= KEPT_FROM) return (if (distance > KEPT_TO) 1.0 else 0.0) to 0.0
        val away = atan2(me.posZ - him.posZ, me.posX - him.posX)
        retreatTo = (0 until 16).map { away + it * Math.PI / 8 }.maxByOrNull {
            val space = roomTowards(it)
            if (space < 2) -99.0 else 6 * cos(it - away) + minOf(space, 8.0) + 2 * cos(it - retreatTo)
        } ?: away
        val turn = retreatTo - Math.toRadians(me.rotationYaw + 90.0)
        return Math.round(cos(turn)).toDouble() to -Math.round(sin(turn)).toDouble()
    }

    /** Blocs libres dans cette direction, jusqu'au mur. */
    private fun roomTowards(heading: Double): Double =
        (1..8).firstOrNull { abs(me.posX + cos(heading) * it) >= WALL || abs(me.posZ + sin(heading) * it) >= WALL }?.toDouble() ?: 9.0

    private companion object {
        /** Distances entre lesquelles reste celui qui refuse le combat. */
        const val KEPT_FROM = 7.5
        const val KEPT_TO = 9.5
        val WALL = HALF - 1

        const val SWAY = 0.85
        const val FOLLOW = 0.55
        const val MAX_TURN = 35.0
        const val BLIND_AIM = 2.0
        const val UNSEEN_AIM = 1.3
        const val SWORD_RANGE = 3.4
        const val RUSH_RANGE = 4.8
        const val COUNTER_RANGE = 2.6

        /** Assez loin pour manger tranquille quand il s'enfuit. */
        const val SAFE_RANGE = 10.0

        /** Le terrain est un losange : au-delà, il tourne le dos au bord. */
        val EDGE = HALF * 1.3

        /** Sur la plateforme, place où il pense d'abord à ne pas tomber. */
        const val NEAR_VOID = 5.5

        /** Le temps de réagir au coup reçu. */
        const val COUNTER_TIME = 6
    }
}
