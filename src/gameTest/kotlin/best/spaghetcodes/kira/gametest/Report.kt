package best.spaghetcodes.kira.gametest

import best.spaghetcodes.kira.core.mc
import org.apache.logging.log4j.LogManager
import java.io.File

/** Les résultats de l'essai, écrits au fur et à mesure dans essai/resultats.txt et dans le journal du jeu. */
object Report {

    val folder = File(mc.mcDataDir, "essai").apply { mkdirs() }

    private val file = File(folder, "resultats.txt")
    private val logger = LogManager.getLogger("Essai")
    private val lines = ArrayList<String>()
    private var passed = 0
    private var failed = 0

    /** Chapitres ratés, et vrai si un échec ne doit rien au hasard d'un combat : le rejouer ne l'excuserait pas. */
    private val failedChapters = LinkedHashSet<String>()
    private var isHopeless = false
    private var chapter: String? = null
    private var startedAt = 0L

    val hasFailures: Boolean
        get() = failed > 0

    /** [canReplay] : ce chapitre peut être rejoué seul, dans un jeu tout neuf, s'il échoue. */
    fun title(text: String, canReplay: Boolean) {
        endChapter()
        chapter = text.takeIf { canReplay }
        startedAt = System.currentTimeMillis()
        write("== $text")
    }

    private fun endChapter() {
        if (startedAt > 0) note("Durée : ${(System.currentTimeMillis() - startedAt) / 1000} s")
    }

    fun note(text: String) = write("       $text")

    /** [isLuck] : la chance a sa part dans le résultat, comme dans tout combat. Une erreur du code, elle, compte toujours. */
    fun check(what: String, isOk: Boolean, detail: Any? = null, isLuck: Boolean = true): Boolean {
        if (isOk) passed++ else {
            failed++
            val played = chapter
            if (isLuck && played != null) failedChapters += played else isHopeless = true
        }
        write((if (isOk) "OK     " else "ECHEC  ") + what + if (detail == null) "" else " : $detail")
        return isOk
    }

    fun error(what: String, error: Throwable) {
        logger.error(what, error)
        check(what, false, error, isLuck = false)
    }

    /**
     * La dernière ligne dit au script qui a lancé le jeu que l'essai est allé au bout. S'il y a des chapitres à
     * rejouer, il en trouve la liste dans a-rejouer.txt.
     */
    fun finish() {
        endChapter()
        if (failedChapters.isNotEmpty() && !isHopeless) File(folder, "a-rejouer.txt").writeText(failedChapters.joinToString("\n", postfix = "\n"))
        write("TERMINE : $passed reussites, $failed echecs")
    }

    private fun write(line: String) {
        lines += line
        logger.info(line)
        file.writeText(lines.joinToString("\n", postfix = "\n"))
    }
}
