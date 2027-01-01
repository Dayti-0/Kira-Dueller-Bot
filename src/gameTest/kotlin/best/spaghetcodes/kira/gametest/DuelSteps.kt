package best.spaghetcodes.kira.gametest

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.Bot
import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.bot.Phase
import best.spaghetcodes.kira.bot.player.Key
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.core.RequeueMode
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.gui.menu.GameMenuHost
import best.spaghetcodes.kira.monitor.DuelRecorder
import best.spaghetcodes.kira.stats.Stats
import net.minecraft.client.Minecraft
import kotlin.math.abs

private const val PHOTO_TICK = 120
private const val MID_FIGHT_TICK = 60
private const val CLEAR_SCREEN_MS = 1000L

private var played = 0

suspend fun Steps.duels(vararg modes: BotMode) {
    startBot(modes.first())
    modes.forEach { duelIn(it) }
}

/** Demande un autre mode s'il le faut, puis joue le prochain duel. */
suspend fun Steps.duelIn(mode: BotMode): Duel? {
    if (Kira.settings.mode != mode) GameMenuHost.chooseMode(mode)
    return duel(mode)
}

suspend fun Steps.queue() {
    val settings = Kira.settings
    settings.requeue = RequeueMode.PAPER
    FakeHypixel.isNextRigged = true
    startBot(BotMode.CLASSIC)
    duel(BotMode.CLASSIC, mustLose = true)
    // En plein combat, le joueur choisit Sumo et ajoute Boxing : le papier relancerait l'ancien mode
    duel(BotMode.CLASSIC) {
        GameMenuHost.chooseMode(BotMode.SUMO)
        settings.playedModes = listOf(BotMode.SUMO, BotMode.BOXING)
        settings.smartRotation = false
        settings.modeRotationGames = 1
    }
    Report.check("Le bot relance avec la feuille de papier", "papier" in FakeHypixel.commands)
    duel(BotMode.SUMO)
    duel(BotMode.BOXING) {
        GameMenuHost.chooseMode(BotMode.CLASSIC)
        settings.playedModes = listOf(BotMode.CLASSIC, BotMode.OP)
        settings.smartRotation = true
        FakeHypixel.isNextRigged = true
    }
    // Battu en Classic, le choix intelligent essaie OP, puis le garde s'il y gagne
    duel(BotMode.CLASSIC, mustLose = true)
    if (duel(BotMode.OP)?.won == true) {
        Report.check("Le choix intelligent garde le mode où il vient de gagner", settings.mode == BotMode.OP, settings.mode.displayName)
    }
    settings.requeue = RequeueMode.FAST
    settings.enableModeRotation = false
}

/** Arrêter le bot hors d'un combat ramène au lobby : sinon, le duel qu'il a demandé commencerait quand même. */
suspend fun Steps.backToLobby() {
    val left = departures()
    // Le duel précédent est fini, mais le joueur est encore dans sa salle
    stopBot()
    expect("Arrêté après un combat, il ramène au lobby", 5) { isInLobby }

    startBot(BotMode.CLASSIC)
    expect("Il trouve une autre partie", 20) { Bot.phase == Phase.WAITING }
    pause(2500)
    Report.check("Elle va commencer", FakeHypixel.duel?.state == Duel.State.WAITING)
    FakeHypixel.asksBeforeLeaving = true
    stopBot()
    expect("Arrêté juste avant le combat, il en sort, même si Hypixel demande confirmation", 3) { isInLobby }

    val asked = requests()
    startBot(BotMode.CLASSIC)
    expect("Il redemande une partie", 10) { requests() == asked + 1 }
    Bot.stop()
    expect("Arrêté pendant le trajet, il arrive dans la salle", 5) { FakeHypixel.duel != null }
    expect("Et il en repart aussitôt", 3) { isInLobby }
    pause(4000)
    Report.check("Il reste ensuite au lobby", isInLobby && departures() == left + 4, "${departures() - left} fois /hub")
    noErrors("pendant les retours au lobby")
}

suspend fun Steps.autoStop() {
    val settings = Kira.settings
    settings.disconnectAfterGames = 1
    Bot.start()
    duel(settings.mode)
    expect("Le bot s'arrête après une partie", 15) { !Bot.isRunning }
    noKeyHeld()
    expect("Il passe par le lobby", 15) { "/l duels" in FakeHypixel.commands }
    expect("Puis il quitte le serveur", 30) { mc.theWorld == null }
    settings.disconnectAfterGames = 0
}

/** Attend le prochain duel, le laisse se jouer, et vérifie ce que le bot en a fait et en a retenu. */
suspend fun Steps.duel(mode: BotMode, mustLose: Boolean = false, midFight: () -> Unit = {}): Duel? {
    val name = mode.displayName
    val previous = FakeHypixel.duel
    val before = Stats.session(name)
    val messages = endMessages()
    val hasStarted = expect("$name : le bot trouve une partie", 45) {
        FakeHypixel.duel.let { it != null && it !== previous && it.state != Duel.State.WAITING }
    }
    if (!hasStarted) return null
    val duel = checkNotNull(FakeHypixel.duel)
    Report.check("$name : c'est le bon mode", duel.rules.queue == mode.queueCommand.removePrefix("/play "), duel.rules)

    val trace = Trace("${++played}-${name.lowercase()}")
    val paces = ArrayList<Int>()
    var landed = 0
    var frames = 0
    var ticks = 0
    var jammedFor = 0
    var longestJam = 0
    while (duel.won == null) {
        jammedFor = if (Key.FORWARD.binding.isKeyDown && Key.BACK.binding.isKeyDown) jammedFor + 1 else 0
        longestJam = maxOf(longestJam, jammedFor)
        Bot.match?.let { landed = it.hitsLanded }
        trace.add(duel)
        if (Bot.match != null) paces += Mouse.clicksPerSecond
        frames += Minecraft.getDebugFPS()
        if (++ticks == MID_FIGHT_TICK) midFight()
        if (ticks == PHOTO_TICK) Camera.kept = "duel-${name.lowercase()}"
        yield(Unit)
    }
    trace.save()
    val (health, rivalHealth) = duel.healths
    Report.note(
        "$name : ${if (duel.won == true) "gagné" else "perdu"} en ${duel.seconds} s, " +
            "vie restante %.1f contre %.1f, ".format(health, rivalHealth) +
            "${duel.swordHits} coups d'épée (dont ${duel.silentHits} après la canne, ${duel.sprintHits} en pleine course) contre ${duel.hitsTaken}, " +
            "canne ${duel.rodHits} sur ${duel.rods} (usée de ${duel.rodWear}), flèches ${duel.arrowHits} sur ${duel.arrows}, " +
            "${duel.pearls} perles, ${duel.potions} potions jetées, ${duel.consumed} consommées, ${frames / ticks} images par seconde"
    )
    // Le jeu n'est pas averti des coups qui suivent la canne
    val visible = duel.swordHits - duel.silentHits
    // En NoDebuff, l'épée met le feu : ses brûlures ressemblent à des coups
    val tolerance = if (mode == BotMode.NODEBUFF) 5 else 2
    Report.check("$name : le bot compte bien ses coups", abs(landed - visible) <= tolerance, "$landed pour lui, $visible pour le serveur")
    Report.check("$name : il ne reste pas bloqué l'épée levée", duel.longestGuard <= MAX_GUARD_TICKS, "%.1f s au plus".format(duel.longestGuard / 20f))
    Report.check("$name : il ne tient pas « avancer » et « reculer » ensemble", longestJam <= MAX_JAM_TICKS, "$longestJam ticks de suite au plus")
    if (mustLose) {
        Report.check("$name : le duel truqué est perdu", duel.won == false)
    } else {
        val hits = duel.swordHits + duel.arrowHits
        Report.check("$name : il se bat vraiment", hits >= leastHits(mode), "$hits coups qui blessent")
        tools(mode, duel)
    }
    if (mode == BotMode.BOXING) acceleration(paces)

    expect("$name : le résultat est enregistré", 15) { Stats.session(name).games > before.games }
    val after = Stats.session(name)
    val isRight = if (duel.won == true) after.wins == before.wins + 1 else after.losses == before.losses + 1
    Report.check("$name : c'est le bon résultat", isRight, "$before puis $after")
    expect("$name : il envoie son message de fin", 5) { endMessages() == messages + 1 }
    // Le fichier prend son nom définitif en arrière-plan : lu juste après le résultat, il manquait parfois
    val ending = "_${name.replace(' ', '-')}_${if (duel.won == true) "gagne" else "perdu"}.csv"
    val tapes = DuelRecorder.folder?.listFiles { file -> file.name.endsWith(ending) }.orEmpty()
    val recorded = tapes.maxByOrNull { it.name }?.readLines().orEmpty().count { it.firstOrNull()?.isDigit() == true }
    Report.check("$name : le duel est noté tick par tick", recorded > 0 && abs(recorded - ticks) <= maxOf(MAX_UNRECORDED_TICKS, ticks / 10), "$recorded lignes pour $ticks ticks")
    noErrors("pendant $name")
    return duel
}

/** Parer une flèche prend une seconde et demie, au plus. */
private const val MAX_GUARD_TICKS = 32

/** Le combat est annoncé, puis gagné, un peu avant ou après que le bot l'apprenne. */
private const val MAX_UNRECORDED_TICKS = 40

/** Les deux touches ensemble le laissent planté sur place. */
private const val MAX_JAM_TICKS = 2

private fun endMessages() = FakeHypixel.commands.count { it == "/ac gg" }

/** Une chute suffit en Sumo, et trois bonnes flèches en Bow. */
private fun leastHits(mode: BotMode) = when (mode) {
    BotMode.SUMO -> 1
    // En Blitz aussi, trois flèches suffisent parfois à gagner
    BotMode.BOW, BotMode.BLITZ -> 3
    BotMode.BOW_SPLEEF -> 0
    else -> 4
}

/** Chaque mode a ses objets, et le bot doit s'en servir. */
private fun tools(mode: BotMode, duel: Duel) = when (mode) {
    BotMode.CLASSIC, BotMode.CLASSIC_V2 -> {
        Report.check("${mode.displayName} : il lance la canne", duel.rods > 0, duel.rods)
        rodWear(mode, duel)
    }
    BotMode.OP -> {
        Report.check("OP : il jette ses potions", duel.potions >= 2, duel.potions)
        val first = duel.splashes.take(2)
        Report.check("OP : il reçoit ses deux premières potions en entier", first.size == 2 && first.all { it.share >= 0.8 }, duel.splashes)
        Report.check("OP : il saute dans ses potions", duel.leaps == duel.potions, "${duel.leaps} sur ${duel.potions}")
        Report.check("OP : il ne se fait pas frapper en jetant une potion", duel.hitsDuringPotion == 0, duel.hitsDuringPotion)
        rodWear(mode, duel)
    }
    BotMode.COMBO -> Report.check("Combo : il boit sa potion et mange une pomme", duel.consumed >= 2, duel.consumed)
    BotMode.BOW -> Report.check("Bow : il tire à l'arc et touche", duel.arrowHits > 0, "${duel.arrowHits} sur ${duel.arrows}")
    BotMode.BLITZ -> Report.check("Blitz : il se sert de son arc", duel.arrows + duel.droppedArrows > 0, duel.arrows)
    BotMode.NODEBUFF -> Report.check("NoDebuff : il boit sa vitesse et sa résistance au feu", duel.consumed >= 2, duel.consumed)
    BotMode.UHC -> {
        Report.check("UHC : il mange une pomme ou une tête", duel.consumed + duel.heads > 0, "${duel.consumed} pommes, ${duel.heads} têtes")
        Report.check("UHC : il prend sa canne dans l'inventaire et la lance", duel.rods > 0, duel.rods)
        Report.note("UHC : ${duel.lavaPoured} laves et ${duel.waterPoured} eaux versées")
        rodWear(mode, duel)
    }
    BotMode.BOW_SPLEEF -> spleefTools(duel)
    BotMode.SUMO, BotMode.BOXING -> true
}

private fun spleefTools(duel: Duel) {
    val game = checkNotNull(duel.spleef)
    val shots = duel.arrows + duel.droppedArrows
    Report.note(
        "Bow Spleef : $shots flèches et ${game.triples} triples tirs, ${game.broken} blocs enlevés contre ${game.rivalBroken}, " +
            "${game.jumps} doubles sauts, ${game.repulses} répulsions, au plus ${duel.longestStop} ticks au même endroit"
    )
    Report.check("Bow Spleef : il tire souvent", shots >= duel.seconds * 0.6, "$shots en ${duel.seconds} s")
    Report.check("Bow Spleef : ses flèches enlèvent le sol", game.broken >= shots * 0.6, "${game.broken} blocs pour $shots flèches")
    Report.check("Bow Spleef : il ne frappe jamais l'adversaire", game.punches == 0, "${game.punches} coups")
    Report.check("Bow Spleef : il bouge sans arrêt", duel.longestStop <= 60, "${duel.longestStop} ticks au même endroit au plus")
}

/** Ramener l'hameçon d'un clic use la canne, jusqu'à la casser. Reprendre l'épée le fait disparaître sans l'user. */
private fun rodWear(mode: BotMode, duel: Duel) =
    Report.check("${mode.displayName} : sa canne ne s'use presque pas", duel.rodWear <= 3, "${duel.rodWear} sur 64 pour ${duel.rods} lancers")

/** Le faux Hypixel tourne en solo : la cadence doit y monter peu à peu, puis se maintenir. */
private fun acceleration(paces: List<Int>) {
    val attack = paces.dropWhile { it == 0 }.takeWhile { it > 0 }
    val detail = attack.take(12)
    Report.check("Les clics commencent à la cadence de départ", attack.firstOrNull() == Kira.settings.clickStartCPS, detail)
    Report.check("Puis ils atteignent la cadence réglée", paces.any { it in Kira.settings.clicksPerSecond }, detail)
}

/** Choisit le mode, et met le bot en marche avec sa touche s'il ne l'est pas déjà. */
suspend fun Steps.startBot(mode: BotMode) {
    GameMenuHost.chooseMode(mode)
    if (Bot.isRunning) return
    // L'écran « Chargement du terrain », en arrivant au lobby, avalerait la touche. Il ne s'ouvre qu'un peu après le départ
    var clearSince = System.currentTimeMillis()
    expect("Rien ne cache le jeu", 6) {
        val now = System.currentTimeMillis()
        if (mc.currentScreen != null) clearSince = now
        now - clearSince >= CLEAR_SCREEN_MS
    }
    RealInput.press("semicolon")
    expect("La touche « ; » met le bot en marche", 5) { Bot.isRunning }
}

suspend fun Steps.stopBot() {
    RealInput.press("semicolon")
    expect("La touche « ; » l'arrête", 5) { !Bot.isRunning }
}

fun requests() = FakeHypixel.commands.count { it.startsWith("/play") }

fun departures() = FakeHypixel.commands.count { it == "/hub" }

private val isInLobby: Boolean
    get() = FakeHypixel.duel == null && mc.thePlayer?.dimension == 0 && Bot.phase == Phase.LOBBY

fun noKeyHeld() {
    val held = Key.values().filter { it.binding.isKeyDown }
    Report.check("Toutes les touches sont relâchées", held.isEmpty(), held)
}
