package best.spaghetcodes.kira.gametest

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.BlitzKit
import best.spaghetcodes.kira.bot.Bot
import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.bot.Phase
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.stats.Stats

/** Avant un duel en Blitz, il prend un des kits cochés, puis le reconnaît au début du combat. */
suspend fun Steps.blitzKits() {
    val settings = Kira.settings
    // Rogue passe devant Knight, et il est sur la deuxième page
    settings.playedKits = listOf(BlitzKit.KNIGHT, BlitzKit.ROGUE)
    FakeHypixel.nextWait = LONG_WAIT
    val previous = FakeHypixel.duel
    startBot(BotMode.BLITZ)
    if (!expect("Blitz : il arrive dans la salle d'attente", 45) { FakeHypixel.duel.let { it != null && it !== previous } && Bot.phase == Phase.WAITING }) return
    val menu = checkNotNull(FakeHypixel.duel).kitMenu
    expect("Il ouvre le menu des kits et prend celui qu'il préfère, sur la deuxième page", 9) { menu.chosen == FakeKit.ROGUE }
    expect("Il referme le menu", 2) { mc.currentScreen == null }
    var seen: BlitzKit? = null
    duel(BotMode.BLITZ) { seen = Bot.match?.kit }
    Report.check("Il reconnaît son kit au début du combat", seen == BlitzKit.ROGUE, seen)
    Report.check("La partie est notée avec son kit", Stats.recentGames().last().kit == "Rogue", Stats.recentGames().last())

    settings.playedKits = emptyList()
    duel(BotMode.BLITZ)
    Report.check("Sans kit coché, il ne touche pas au menu", FakeHypixel.duel?.kitMenu?.chosen == null)
    stopBot()
}

private const val LONG_WAIT = 10
