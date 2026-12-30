package best.spaghetcodes.kira.gametest

import best.spaghetcodes.kira.bot.Bot
import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.bot.Phase
import best.spaghetcodes.kira.core.mc
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

private const val WATCHED_SECONDS = 25
private const val FIRST_SECONDS = 4

/** Ses virages sont tirés au hasard : sur 3 000 attentes simulées, le plus long atteint 1 420°. L'ancien cercle en Sumo : 2 490°. */
private const val MAX_SPIN = 1800f

/** Le joueur, à un tick de son attente. */
private class Moment(
    val x: Double, val y: Double, val z: Double, val yaw: Float, val pitch: Float,
    val isOnGround: Boolean, val isAgainstWall: Boolean
)

/** En attendant l'adversaire, il court et saute au hasard, sans tomber de la plateforme ni se cogner aux murs. */
suspend fun Steps.waitingRoom() {
    waitIn(BotMode.SUMO)?.let { moments ->
        Report.check("Sumo : il ne tombe pas de la plateforme", moments.all { it.y >= Rules.SUMO.center.y })
        val onGround = percent(moments) { it.isOnGround }
        Report.check("Sumo : il ne saute que de temps en temps", jumps(moments) in 5..20 && onGround > 50, "au sol $onGround % du temps")
    }
    waitIn(BotMode.CLASSIC)?.let { moments ->
        val start = Rules.CLASSIC.start.zCoord
        val furthestBack = moments.take(FIRST_SECONDS * 20).minOf { it.z } - start
        Report.check("Classic : au départ, il ne va pas vers le mur de derrière", furthestBack > -2, "%.1f blocs".format(furthestBack))
        Report.check("Classic : il ne se cogne pas aux murs", moments.none { it.isAgainstWall })
        val onGround = percent(moments) { it.isOnGround }
        Report.check("Classic : il saute sans arrêt", jumps(moments) > 35, "au sol $onGround % du temps")
    }
}

/** Suit le joueur pendant toute l'attente, et vérifie ce qui vaut dans tous les modes. */
private suspend fun Steps.waitIn(mode: BotMode): List<Moment>? {
    val name = mode.displayName
    FakeHypixel.nextWait = WATCHED_SECONDS * 2
    startBot(mode)
    if (!expect("$name : il arrive dans la salle d'attente", 30) { FakeHypixel.duel != null && Bot.phase == Phase.WAITING }) return null
    pause(1000)
    val moments = List(WATCHED_SECONDS * 20) {
        yield(Unit)
        mc.thePlayer.run { Moment(posX, posY, posZ, rotationYaw, rotationPitch, onGround, isCollidedHorizontally) }
    }
    save(name, moments)
    stopBot()
    expect("$name : arrêté, il quitte la salle", 5) { FakeHypixel.duel == null }

    val turns = moments.zipWithNext { before, after -> after.yaw - before.yaw }
    val fastest = turns.maxOf { abs(it) }
    val jolt = turns.zipWithNext { before, after -> abs(after - before) }.maxOf { it }
    Report.check("$name : son regard tourne sans à-coup", fastest < 8 && jolt < 1.5, "%.1f° par tick au plus, changement de %.1f°".format(fastest, jolt))
    val spin = longestSpin(turns)
    Report.check("$name : il ne tourne pas en rond", spin < MAX_SPIN, "%.0f° d'affilée du même côté au plus".format(spin))
    val speed = moments.zipWithNext { before, after -> hypot(after.x - before.x, after.z - before.z) }.sum() / WATCHED_SECONDS
    Report.check("$name : il court sans s'arrêter", speed > 5, "%.1f blocs par seconde, ${jumps(moments)} sauts".format(speed))
    noErrors("pendant l'attente en $name")
    return moments
}

/** Degrés tournés d'affilée du même côté, au plus. */
private fun longestSpin(turns: List<Float>): Float {
    var spin = 0f
    return turns.maxOf { turn ->
        spin = if (spin * turn < 0) turn else spin + turn
        abs(spin)
    }
}

private fun jumps(moments: List<Moment>) = moments.zipWithNext().count { (before, after) -> before.isOnGround && !after.isOnGround }

private fun percent(moments: List<Moment>, isWanted: (Moment) -> Boolean) = moments.count(isWanted) * 100 / moments.size

/** De quoi redessiner son chemin : tick, place, regard, 1 s'il touche le sol. */
private fun save(name: String, moments: List<Moment>) {
    val lines = moments.mapIndexed { tick, it ->
        "%3d %.3f %.3f %.3f %.1f %.1f %d".format(Locale.ROOT, tick, it.x, it.y, it.z, it.yaw, it.pitch, if (it.isOnGround) 1 else 0)
    }
    File(Report.folder, "deroule-attente-${name.lowercase()}.txt").writeText(lines.joinToString("\n", postfix = "\n"))
}
