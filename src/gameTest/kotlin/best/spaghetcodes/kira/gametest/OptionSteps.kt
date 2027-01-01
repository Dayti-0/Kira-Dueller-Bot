package best.spaghetcodes.kira.gametest

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.Bot
import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.bot.Phase
import best.spaghetcodes.kira.bot.control.Whim
import best.spaghetcodes.kira.core.HitBlockMode
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.gametest.FakeHypixel.Trouble
import best.spaghetcodes.kira.stats.Stats
import java.io.File

/** En dessous, un duel ne dit rien de « Hit & Block ». */
private const val FEW_HITS = 8

/** Trois duels avec les options que le joueur peut ajouter, un pour chaque façon de bloquer. */
suspend fun Steps.duelOptions() {
    val settings = Kira.settings
    settings.remoteMonitoringEnabled = true
    settings.sendStartMessage = true
    settings.startMessages = listOf("bonne chance", "bon duel")
    settings.winSneak = true
    settings.hitBlock = true
    settings.hitBlockChance = 100
    settings.hitBlockMinHits = 2
    settings.hitBlockMaxHits = 2

    FakeHypixel.refusesNextMessage = true
    startBot(BotMode.CLASSIC)
    val duels = HitBlockMode.values().mapNotNull { kind ->
        settings.hitBlockMode = kind.ordinal
        SwordProbe.reset()
        // Un coup sur deux : il en faut plusieurs à la suite, et c'est en Combo qu'il y en a le plus
        duelIn(if (kind == HitBlockMode.HITS) BotMode.COMBO else BotMode.CLASSIC)?.also {
            val detail = "${it.blocks} fois pour ${it.swordHits} coups"
            // Un duel gagné en quelques coups ne prouve rien : l'adversaire n'a pas toujours eu de quoi riposter
            if (it.blocks > 0 || it.swordHits >= FEW_HITS) {
                Report.check("« Hit & Block », réglage $kind : il bloque à l'épée", it.blocks > 0, detail)
            } else {
                Report.note("« Hit & Block », réglage $kind : duel trop court pour en juger, $detail")
            }
            if (kind == HitBlockMode.PREDICTION) {
                Report.note("Prédiction : ${it.parriedHits} coups parés sur ${it.swordHitsTaken}")
                // Une flèche impossible à esquiver se pare aussi, sans avoir frappé
                Report.check("Il ne bloque qu'en donnant un coup", it.idleBlocks <= it.arrowsFaced.size, "${it.idleBlocks} fois sans coup, ${it.arrowsFaced.size} flèches")
            }
            if (it.blocks > 0) {
                Report.check("Son épée finit ses coups en parant", SwordProbe.blockHitFrames > 0, "visible sur ${SwordProbe.blockHitFrames} images")
            }
        }
    }
    settings.hitBlock = false
    pause(2000)
    Report.check("Il bouge dans la salle d'attente", duels.all { it.wandered > 3 }, duels.map { "%.1f blocs".format(it.wandered) })
    val starts = FakeHypixel.commands.filter { it == "/ac bonne chance" || it == "/ac bon duel" }
    Report.check("Il envoie un message de début par duel, un autre quand le serveur refuse le premier, et jamais deux fois le même de suite", starts.size == duels.size + 1 && starts.zipWithNext().none { (a, b) -> a == b }, starts)
    val victories = duels.filter { it.won == true }
    Report.check("Il fête ses victoires accroupi", victories.isNotEmpty() && victories.all { it.sneaks >= 3 }, victories.map { "${it.sneaks} fois" })
    settings.sendStartMessage = false
    settings.winSneak = false
}

/** Des gestes pour le style, dans des duels où il se bat quand même. */
suspend fun Steps.flair() {
    Whim.isConstant = true
    val duels = listOf(BotMode.OP, BotMode.BOXING, BotMode.CLASSIC, BotMode.CLASSIC_V2).mapNotNull { mode ->
        if (!Bot.isRunning) startBot(mode)
        duelIn(mode)?.also {
            val spins = it.spins.joinToString { distance -> if (distance < 0) "après" else "%.0f".format(distance) }
            Report.note("${mode.displayName} : ${it.greetings} saluts, ${it.airPunches.size} coups dans le vide, tours complets à [$spins] blocs")
        }
    }
    pause(1500)
    Whim.isConstant = false
    val spins = duels.flatMap { it.spins }
    Report.check("Il salue l'adversaire une fois par duel, au plus", duels.all { it.greetings <= 1 } && duels.count { it.greetings == 1 } >= 2, duels.map { it.greetings })
    val leaps = spins.filter { it >= 0 }
    Report.check("Il fait un tour complet en sautant, de loin", leaps.any { it > 5 }, leaps.map { "%.0f".format(it) })
    val victories = duels.filter { it.won == true }
    Report.check("Il tourne sur lui-même après une victoire", victories.isNotEmpty() && victories.all { it.spins.count { d -> d < 0 } in 1..2 }, victories.map { it.spins.count { d -> d < 0 } })
}

/** Hypixel ne répond pas toujours à une demande, et en refuse parfois. */
suspend fun Steps.askAgain() {
    val settings = Kira.settings
    settings.rqNoGame = 15
    FakeHypixel.troubles += listOf(Trouble.SILENCE, Trouble.REFUSAL)
    val asked = requests()
    expect("Une demande reste sans réponse", 15) { requests() == asked + 1 }
    val since = System.currentTimeMillis()
    expect("Le bot redemande une partie", 30) { requests() == asked + 2 }
    val waited = (System.currentTimeMillis() - since) / 1000f
    Report.check("Il a attendu le temps choisi", waited in 14.5f..18f, "%.1f s pour ${settings.rqNoGame}".format(waited))
    expect("Refusé, il réessaie un peu plus tard", 15) { requests() == asked + 3 }
    expect("Et il trouve une partie", 30) { Bot.phase == Phase.PLAYING }
}

/** Le joueur reprend la main en plein combat, puis joue une partie lui-même. */
suspend fun Steps.ownGame() {
    val status = File(mc.mcDataDir, "kira/kira_status.json")
    expect("L'état du bot est écrit pour un autre écran", 10) {
        status.exists() && status.readText().let { "\"IN_GAME\"" in it && "\"botEnabled\":true" in it && Rival.NAME in it }
    }
    val left = departures()
    stopBot()
    noKeyHeld()
    pause(1500)
    Report.check("Il ne quitte pas un combat en cours", FakeHypixel.duel?.state == Duel.State.FIGHTING && departures() == left)

    val before = Stats.session()
    FakeHypixel.isNextRigged = true
    say("/play ${Rules.OP.queue}")
    expect("Une partie jouée à la main est comptée à part", 60) { Stats.session(Stats.OWN_GAMES).losses == 1 }
    val game = Stats.recentGames().last()
    Report.check("Elle est notée sous le bon mode", game.mode == BotMode.OP.displayName && !game.byBot, game)
    Report.check("Elle ne compte pas dans les résultats du bot", Stats.session() == before, "$before puis ${Stats.session()}")
    noErrors("pendant une partie jouée à la main")
}
