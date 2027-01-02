package best.spaghetcodes.kira.stats

import best.spaghetcodes.kira.core.KiraLog
import best.spaghetcodes.kira.utils.SafeFiles
import java.io.File
import java.io.IOException
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Date

/**
 * Historique des parties, une ligne par partie et sans le nom de l'adversaire, dans un fichier qui s'ouvre avec Excel ou LibreOffice.
 */
internal class MatchHistory(private val file: File) {

    private val day = SimpleDateFormat("yyyy-MM-dd")
    private val hour = SimpleDateFormat("HH:mm:ss")
    private val moment = SimpleDateFormat("yyyy-MM-dd HH:mm:ss")

    // Parties pas encore écrites : Windows refuse l'écriture tant que le fichier est ouvert dans Excel
    private val pending = mutableListOf<String>()

    @Synchronized
    fun add(game: GameRecord) {
        pending += format(game)
        try {
            file.absoluteFile.parentFile.mkdirs()
            if (file.length() == 0L) file.writeText(HEADER + NEW_LINE)
            file.appendText(pending.joinToString("") { it + NEW_LINE })
            pending.clear()
        } catch (e: IOException) {
            KiraLog.warn("Historique pas encore écrit, nouvel essai après la prochaine partie", e)
        }
    }

    /** Relit toutes les parties, de la plus ancienne à la plus récente. Les lignes illisibles sont ignorées. */
    @Synchronized
    fun load(): List<GameRecord> = try {
        val lines = if (file.isFile) file.readLines() else emptyList()
        if (lines.firstOrNull() in OLD_HEADERS) upgrade(lines)
        lines.mapNotNull(::parse)
    } catch (e: IOException) {
        KiraLog.warn("Historique illisible", e)
        emptyList()
    }

    /** Les colonnes ajoutées depuis sont à la fin : seule la ligne de titre change. */
    private fun upgrade(lines: List<String>) =
        SafeFiles.write(file, (listOf(HEADER) + lines.drop(1)).joinToString("") { it + NEW_LINE })

    private fun format(game: GameRecord): String {
        val date = Date(game.time)
        return listOf(
            day.format(date),
            hour.format(date),
            game.mode,
            if (game.won) WON else LOST,
            game.durationMs?.let { "%d:%02d".format(it / 60_000, it / 1000 % 60) }.orEmpty(),
            // Le nom de l'adversaire reste dans le jeu, le temps de la session : la colonne ne sert plus qu'aux anciennes lignes
            "",
            if (game.byBot) BOT else PLAYER,
            game.kit.orEmpty()
        ).joinToString(SEPARATOR) { it.replace(SEPARATOR, " ") }
    }

    private fun parse(line: String): GameRecord? {
        val cells = line.split(SEPARATOR)
        if (cells.size < 4) return null
        val won = when (cells[3]) {
            WON -> true
            LOST -> false
            else -> return null
        }
        val time = try {
            moment.parse("${cells[0]} ${cells[1]}").time
        } catch (_: ParseException) {
            return null
        }
        return GameRecord(
            time = time,
            mode = cells[2],
            won = won,
            durationMs = cells.getOrNull(4)?.let(::parseDuration),
            opponent = cells.getOrNull(5)?.takeIf(String::isNotEmpty),
            byBot = cells.getOrNull(6) != PLAYER,
            kit = cells.getOrNull(7)?.takeIf(String::isNotEmpty)
        )
    }

    private fun parseDuration(text: String): Long? {
        val (minutes, seconds) = text.split(":").takeIf { it.size == 2 } ?: return null
        return ((minutes.toLongOrNull() ?: return null) * 60 + (seconds.toLongOrNull() ?: return null)) * 1000
    }

    private companion object {
        const val SEPARATOR = ";"
        const val NEW_LINE = "\r\n"
        const val WON = "victoire"
        const val LOST = "défaite"
        const val BOT = "bot"
        const val PLAYER = "moi"

        // Le premier caractère (BOM) indique à Excel que les accents sont en UTF-8
        const val FIRST_HEADER = "\uFEFFdate;heure;mode;résultat"
        const val SECOND_HEADER = "$FIRST_HEADER;durée;adversaire;joueur"
        const val HEADER = "$SECOND_HEADER;kit"
        val OLD_HEADERS = setOf(FIRST_HEADER, SECOND_HEADER)
    }
}
