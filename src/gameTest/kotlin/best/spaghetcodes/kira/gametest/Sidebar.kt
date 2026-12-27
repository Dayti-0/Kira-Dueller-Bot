package best.spaghetcodes.kira.gametest

import net.minecraft.scoreboard.IScoreObjectiveCriteria
import net.minecraft.scoreboard.Scoreboard
import net.minecraft.scoreboard.ScorePlayerTeam

/**
 * Le tableau des scores d'un duel, fait comme celui d'Hypixel : chaque ligne est une équipe, et le nom de son seul
 * membre, un caractère sans dessin, coupe le texte en deux.
 */
class Sidebar(private val scoreboard: Scoreboard) {

    private val objective = scoreboard.addScoreObjective("duel", IScoreObjectiveCriteria.DUMMY)
    private val teams = ArrayList<ScorePlayerTeam>()

    init {
        objective.displayName = "§e§lDUELS"
        scoreboard.setObjectiveInDisplaySlot(SLOT, objective)
    }

    /** Affiche [lines], de haut en bas. Toujours le même nombre d'une fois à l'autre. */
    fun show(lines: List<String>) = lines.forEachIndexed { index, line ->
        val team = teams.getOrNull(index) ?: addLine(index, score = lines.size - index)
        val (start, end) = line.take(HALF) to line.drop(HALF)
        // Le serveur prévient le joueur à chaque changement, même quand rien ne change
        if (team.colorPrefix != start) team.setNamePrefix(start)
        if (team.colorSuffix != end) team.setNameSuffix(end)
    }

    private fun addLine(index: Int, score: Int): ScorePlayerTeam {
        val member = String(Character.toChars(FIRST_MEMBER + index))
        val team = scoreboard.createTeam("ligne$index")
        teams += team
        scoreboard.addPlayerToTeam(member, team.registeredName)
        scoreboard.getValueFromObjective(member, objective).scorePoints = score
        return team
    }

    fun remove() {
        teams.forEach { scoreboard.removeTeam(it) }
        teams.clear()
        scoreboard.removeObjective(objective)
    }

    private companion object {
        /** À droite de l'écran. */
        const val SLOT = 1

        /** Longueur maximale de chaque moitié d'une ligne. */
        const val HALF = 16

        /** Un gâteau d'anniversaire, puis ses voisins. */
        const val FIRST_MEMBER = 0x1F382
    }
}
