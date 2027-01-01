package best.spaghetcodes.kira.gametest

import best.spaghetcodes.kira.core.KiraLog
import best.spaghetcodes.kira.core.mc
import net.minecraft.client.gui.GuiChat
import java.io.File

/** Une étape de l'essai avance d'un pas par tick : elle attend avec `yield`, sans jamais bloquer le jeu. */
typealias Steps = SequenceScope<Unit>

suspend fun Steps.pause(ms: Long) {
    val end = System.currentTimeMillis() + ms
    while (System.currentTimeMillis() < end) yield(Unit)
}

/** Attend que [condition] soit vraie, pendant [seconds] secondes au plus. */
suspend fun Steps.expect(what: String, seconds: Int, condition: () -> Boolean): Boolean {
    val end = System.currentTimeMillis() + seconds * 1000L
    while (!condition()) {
        if (System.currentTimeMillis() > end) return Report.check(what, false, "toujours pas après $seconds s")
        yield(Unit)
    }
    return Report.check(what, true)
}

/** Envoie [text] depuis le chat du jeu, avec la vraie touche Entrée. */
suspend fun Steps.say(text: String) {
    mc.displayGuiScreen(GuiChat(text))
    pause(500)
    RealInput.press("Return")
}

/** Photographie l'écran, et compare ce que Kira y a dessiné avec le résultat attendu. */
suspend fun Steps.compare(name: String) {
    Camera.compared = name
    expect("Image « $name » prise", 10) { Camera.compared == null }
}

private var knownLines = 0

/** Dans le journal, une ligne du chat qui commence par « [Kira] », avec les codes de ses couleurs. Le groupe est son texte. */
private val FROM_KIRA = Regex("""^\S+ \[[^\]]+]: \[CHAT] .{0,3}\[.{0,3}Kira.{0,3}] (.*)""")

/** Ce que Kira a écrit dans le chat depuis le dernier appel : Minecraft recopie chaque ligne du chat dans son journal. */
fun newLinesFromKira(): List<String> {
    val lines = File(mc.mcDataDir, "logs/latest.log").readLines().mapNotNull { FROM_KIRA.find(it)?.groupValues?.get(1) }
    return lines.drop(knownLines).also { knownLines = lines.size }
}

private var knownErrors = 0

/** Kira note lui-même ses erreurs : il ne doit pas y en avoir de nouvelle. */
fun noErrors(moment: String) {
    val count = KiraLog.errorCount - knownErrors
    knownErrors = KiraLog.errorCount
    val last = KiraLog.recent().lastOrNull { it.level == KiraLog.Level.ERROR }?.message
    Report.check("Aucune erreur de Kira $moment", count == 0, if (count == 0) null else "$count, dont : $last", isLuck = false)
}
