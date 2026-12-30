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
    val (right, left) = turns.partition { it > 0 }.toList().map { abs(it.sum()) }
    Report.check("$name : il tourne des deux côtés", right > 200 && left > 200, "%.0f° à droite, %.0f° à gauche".format(right, left))
    val speed = moments.zipWithNext { before, after -> hypot(after.x - before.x, after.z - before.z) }.sum() / WATCHED_SECONDS
    Report.check("$name : il court sans s'arrêter", speed > 5, "%.1f blocs par seconde, ${jumps(moments)} sauts".format(speed))
    noErrors("pendant l'attente en $name")
    return moments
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
