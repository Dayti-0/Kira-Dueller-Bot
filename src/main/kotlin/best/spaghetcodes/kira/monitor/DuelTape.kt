package best.spaghetcodes.kira.monitor

import best.spaghetcodes.kira.core.KiraLog
import best.spaghetcodes.kira.utils.Background
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date

/**
 * Le fichier d'un duel enregistré. Les lignes partent sur le disque toutes les deux secondes : le duel peut être relu
 * pendant qu'il se joue, et il en reste l'essentiel si le jeu se ferme.
 */
internal class DuelTape(private val folder: File, mode: String, startedAt: Long) {

    private val name = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(Date(startedAt)) + "_" + mode.replace(' ', '-')
    private val file = File(folder, "$name.csv")
    private val waiting = StringBuilder()
    private var waitingLines = 0

    fun add(line: CharSequence) {
        waiting.append(line).append('\n')
        if (++waitingLines >= LINES_PER_WRITE) write()
    }

    /** Ferme le fichier et met le [result] dans son nom, pour trouver tout de suite les défaites. */
    fun close(result: String) {
        write()
        Background.run {
            // Refusé si le fichier est ouvert ailleurs : il garde alors son premier nom
            if (!file.renameTo(File(folder, "${name}_$result.csv"))) KiraLog.debug("$file garde son nom")
            makeRoom(folder, MAX_FILES, MAX_BYTES)
        }
    }

    private fun write() {
        if (waitingLines == 0) return
        val text = waiting.toString()
        waiting.setLength(0)
        waitingLines = 0
        Background.run {
            try {
                folder.mkdirs()
                file.appendText(text)
            } catch (e: IOException) {
                KiraLog.warn("Enregistrement du duel impossible", e)
            }
        }
    }

    companion object {
        private const val LINES_PER_WRITE = 40
        private const val MAX_FILES = 100
        private const val MAX_BYTES = 50L * 1024 * 1024
        private val NAME = Regex("""\d{4}-\d\d-\d\d_\d\d-\d\d-\d\d_.+\.csv""")

        /** Efface les duels les plus anciens, sans jamais toucher à un autre fichier. Le dernier est toujours gardé. */
        fun makeRoom(folder: File, maxFiles: Int, maxBytes: Long) {
            val tapes = folder.listFiles { file -> file.isFile && NAME.matches(file.name) }.orEmpty().sortedByDescending { it.name }
            var bytes = 0L
            tapes.forEachIndexed { i, tape ->
                bytes += tape.length()
                if (i > 0 && (i >= maxFiles || bytes > maxBytes)) tape.delete()
            }
        }
    }
}
