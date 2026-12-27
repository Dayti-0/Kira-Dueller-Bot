package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.core.mc
import net.minecraft.scoreboard.ScorePlayerTeam
import net.minecraft.util.EnumChatFormatting

/**
 * Ce que le tableau des scores, sur le côté de l'écran, dit du duel : « Temps restant: 04:45 », « ↑ Nom 13❤ ».
 *
 * @param lines lignes affichées, sans leurs couleurs
 */
class DuelBoard(lines: List<String>) {

    // Hypixel glisse dans chaque ligne un caractère qui ne s'affiche pas, parfois au milieu d'un nom
    private val lines = lines.map { it.replace(NOISE, "") }

    /** Temps qui reste avant l'égalité, en millisecondes, ou null si le tableau ne le montre pas. */
    val timeLeftMs: Long?
        get() = lines.firstNotNullOfOrNull { TIME.find(it) }?.destructured
            ?.let { (minutes, seconds) -> (minutes.toLong() * 60 + seconds.toLong()) * 1000 }

    /** Vie de l'adversaire, ou null si le tableau ne la montre pas. */
    fun lifeOf(name: String): Float? {
        val lives = lines.mapNotNull { line -> LIFE.find(line)?.let { line to it.groupValues[1].toFloat() } }
        return (lives.firstOrNull { (line, _) -> name in line } ?: lives.singleOrNull())?.second
    }

    companion object {
        private const val SIDEBAR = 1

        private val NOISE = Regex("[^\\p{L}\\p{N}_.:/❤♥ ]")
        private val LIFE = Regex("(\\d+(?:\\.\\d+)?) *[❤♥]")

        /** Une heure sans texte devant serait celle de la date, pas un temps restant. */
        private val TIME = Regex("\\p{L}.*?(\\d+):(\\d\\d) *$")

        /** Lit le tableau affiché en ce moment. */
        fun read(): DuelBoard {
            val scoreboard = mc.theWorld?.scoreboard
            val objective = scoreboard?.getObjectiveInDisplaySlot(SIDEBAR) ?: return DuelBoard(emptyList())
            return DuelBoard(scoreboard.getSortedScores(objective).map {
                val team = scoreboard.getPlayersTeam(it.playerName)
                EnumChatFormatting.getTextWithoutFormattingCodes(ScorePlayerTeam.formatPlayerName(team, it.playerName))
            })
        }
    }
}
