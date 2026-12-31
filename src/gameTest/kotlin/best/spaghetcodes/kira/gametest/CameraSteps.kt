package best.spaghetcodes.kira.gametest

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.Bot
import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.core.mc
import net.minecraftforge.client.event.RenderGameOverlayEvent.ElementType
import kotlin.math.abs

/** Ce que la caméra cinématique cache. Les cœurs du jeu en font partie : Kira dessine les siens. */
private val BARS = listOf(ElementType.HEALTH, ElementType.HOTBAR, ElementType.EXPERIENCE, ElementType.ARMOR, ElementType.FOOD)

/** Trois duels filmés par la caméra cinématique : au corps à corps, au bord du vide et de loin. */
suspend fun Steps.cinematicCamera() {
    Kira.settings.cinematicCamera = true
    pause(500)
    hasOwnView("Tant que le bot est arrêté, le joueur garde sa vue, son viseur et ses barres")
    startBot(BotMode.CLASSIC)
    listOf(BotMode.CLASSIC, BotMode.SUMO, BotMode.BOW).forEach { filmed(it) }
    Kira.settings.lobbyOnStop = false
    val before = departures()
    Bot.stop()
    pause(500)
    hasOwnView("Il les retrouve dès que le bot s'arrête")
    Report.check("Sans l'option qui ramène au lobby, il reste dans la salle", departures() == before)
    Kira.settings.lobbyOnStop = true
    Kira.settings.cinematicCamera = false
}

/** Un duel dans la vue normale : l'image suit les mouvements de tête du bot sans ses saccades. */
suspend fun Steps.smoothLook() {
    // Un tour complet laisse exprès l'image loin derrière le temps d'une demi-seconde : ce n'est pas ce qu'on juge ici
    setSpins(false)
    startBot(BotMode.CLASSIC)
    FilmProbe.start()
    val duel = duelIn(BotMode.CLASSIC)
    val frames = FilmProbe.stop().filter { it.isFight }
    stopBot()
    setSpins(true)
    if (duel == null || frames.size < 100) return

    val own = shake(frames) { it.ownYaw }
    val shown = shake(frames) { it.yaw }
    Report.check("Vue normale : les mouvements de tête sont fluides", shown < own / 2, "secousses de %.0f, contre %.0f sans ce lissage".format(shown, own))
    val late = frames.map { abs(FilmProbe.turn(it.yaw, it.ownYaw)) }.average()
    Report.check("Vue normale : l'image reste sur ce que vise le bot", late < 8, "%.1f degrés d'écart en moyenne".format(late))
    val changed = FilmProbe.changedLooks
    Report.check("Vue normale : la visée du bot n'en sait rien", changed == 0, "$changed images sur ${frames.size}")
}

/** Permet ou non les tours complets, qui fausseraient certaines mesures. */
fun setSpins(isOn: Boolean) {
    val settings = Kira.settings
    settings.bowSpin = isOn
    settings.jumpSpin = isOn
    settings.winSpin = isOn
}

/** De combien la vitesse du regard change d'une image à l'autre, en degrés par seconde. */
private fun shake(frames: List<FilmProbe.Frame>, yaw: (FilmProbe.Frame) -> Double): Double {
    val speeds = frames.zipWithNext { a, b -> FilmProbe.turn(yaw(a), yaw(b)) / ((b.time - a.time) / 1e9) }
    return speeds.zipWithNext { a, b -> abs(b - a) }.average()
}

private suspend fun Steps.hasOwnView(what: String) {
    FilmProbe.start()
    pause(500)
    val farthest = FilmProbe.stop().maxOf { it.distance }
    val crosshairs = FilmProbe.shown(ElementType.CROSSHAIRS)
    val hasBars = BARS.all { FilmProbe.shown(it) > 0 } && FilmProbe.itemNames > 0 && FilmProbe.ownHearts == 0
    val isOwn = mc.gameSettings.thirdPersonView == 0 && farthest < 1 && crosshairs > 0 && hasBars
    Report.check(what, isOwn, "filmé à %.1f bloc de sa tête, $crosshairs images avec viseur, ${barsShown()}".format(farthest))
}

private fun barsShown() = BARS.joinToString { "$it ${FilmProbe.shown(it)}" } + ", nom d'objet ${FilmProbe.itemNames}, cœurs de Kira ${FilmProbe.ownHearts}"

/** Joue un duel, et vérifie ce qu'on en a vu. */
private suspend fun Steps.filmed(mode: BotMode) {
    val name = mode.displayName
    FilmProbe.start()
    val duel = duelIn(mode)
    val frames = FilmProbe.stop()
    val fight = frames.filter { it.isFight }
    if (duel == null || fight.isEmpty()) return

    val crosshairs = FilmProbe.shown(ElementType.CROSSHAIRS)
    Report.check("$name : aucun viseur à l'écran", crosshairs == 0, "$crosshairs images sur ${frames.size}")
    val isBare = BARS.none { FilmProbe.shown(it) > 0 } && FilmProbe.itemNames == 0
    Report.check("$name : des barres, il ne reste que les cœurs de Kira", FilmProbe.ownHearts >= frames.size * 9 / 10 && isBare, "${frames.size} images, ${barsShown()}")
    // Le jeu ne dessine aucun joueur sur les deux premières images d'un monde
    val facing = shareOf(frames) { it.isFacingCamera }
    Report.check("$name : les pseudos et les particules font face à la caméra", facing >= 98, "$facing % du temps")
    Report.check("$name : elle n'entre pas dans les murs", frames.none { it.isInBlock })

    val player = shareOf(frames) { it.player != null }
    val both = shareOf(fight) { it.player != null && it.opponent != null }
    Report.check("$name : le joueur est toujours en entier dans l'image", player >= 95, "$player % du temps")
    Report.check("$name : l'adversaire aussi pendant le combat", both >= 80, "$both % du temps")
    val size = middleOf(fight.mapNotNull { frame -> frame.player?.let { it.endInclusive - it.start } }) * 100
    Report.check("$name : elle filme d'assez près", size > 15, "%.0f %% de la hauteur de l'image, à %.1f blocs".format(size, middleOf(fight.map { it.distance })))

    val pairs = frames.zipWithNext()
    val cuts = pairs.count { (a, b) -> a.camera.distanceTo(b.camera) > 2 && a.feet.distanceTo(b.feet) < 2 }
    val turns = pairs.map { (a, b) -> abs(FilmProbe.turn(a.yaw, b.yaw)) / ((b.time - a.time) / 1e9) }.sorted()
    val fastest = turns[turns.size * 95 / 100]
    Report.check("$name : elle bouge en douceur", cuts <= 2 && fastest < 60, "$cuts changements de plan, et moins de %.0f degrés par seconde".format(fastest))
}

private fun shareOf(frames: List<FilmProbe.Frame>, condition: (FilmProbe.Frame) -> Boolean) = frames.count(condition) * 100 / frames.size

private fun middleOf(values: List<Double>) = values.sorted().getOrElse(values.size / 2) { 0.0 }
