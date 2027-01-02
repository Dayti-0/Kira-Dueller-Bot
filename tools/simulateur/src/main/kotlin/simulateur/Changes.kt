package simulateur

import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.core.Settings
import java.io.File
import java.util.Random

/**
 * Des réglages changés le temps d'un essai, du menu ou de l'apprentissage.
 *
 * « -Dset=recoilJump=false,headHealth=15 » les change pour tous les duels. « -Dplan=plan.txt » en tire d'autres au hasard à
 * chaque duel, une ligne par réglage : « headHealth 14 11 17 », sa valeur d'origine d'abord. Chaque duel renseigne alors sur
 * tous les réglages à la fois, et « tools/duels/juger.py » dit lesquels comptent.
 */
object Changes {
    private val asked: Map<String, String> = System.getProperty("set").orEmpty().split(",").filter { it.isNotBlank() }.associate { it.substringBefore("=") to it.substringAfter("=") }
    private val plan: List<List<String>> = System.getProperty("plan")?.let { path -> File(path).readLines().filter { it.isNotBlank() }.map { it.split(" ") } }.orEmpty()
    private var drawn: Map<String, String> = emptyMap()
    private val used = HashSet<String>()

    val isPlanned get() = plan.isNotEmpty()

    /** Le rang de la valeur tirée pour chaque ligne du plan. */
    var picks: List<Int> = emptyList()
        private set

    /** Valeur de départ d'un réglage de l'apprentissage. Appelé depuis le code du bot, voir « construire.sh ». */
    @JvmStatic
    fun startOf(key: String, default: Double): Double = valueOf(key)?.toDouble() ?: default

    /** Une constante du bot, à remplacer par cet appel dans une copie des sources pour pouvoir l'essayer. */
    @JvmStatic
    fun knob(key: String, default: Double): Double = valueOf(key)?.toDouble() ?: default

    private fun valueOf(key: String) = (drawn[key] ?: asked[key])?.also { used += key }

    fun draw(seed: Long) {
        if (!isPlanned) return
        val random = Random(seed * 7919 + 17)
        picks = plan.map { if (random.nextDouble() < KEPT) 0 else 1 + random.nextInt(it.size - 2) }
        drawn = plan.zip(picks).associate { (line, pick) -> line[0] to line[pick + 1] }
        applyTo(Kira.settings)
    }

    fun applyTo(settings: Settings) {
        for (setter in settings.javaClass.methods) {
            if (!setter.name.startsWith("set") || setter.parameterCount != 1) continue
            val key = setter.name.removePrefix("set").replaceFirstChar(Char::lowercase)
            val text = drawn[key] ?: asked[key] ?: continue
            val value: Any = when (setter.parameterTypes[0]) {
                Boolean::class.java -> text.toBooleanStrict()
                Int::class.java -> text.toDouble().toInt()
                Float::class.java -> text.toFloat()
                String::class.java -> text
                else -> continue
            }
            setter.invoke(settings, value)
            used += key
        }
    }

    /** Une faute de frappe donnerait un essai qui ne change rien : mieux vaut s'arrêter. */
    fun check() = (asked.keys + plan.map { it[0] } - used).let { check(it.isEmpty()) { "Réglages inconnus, ou jamais lus : $it" } }

    /** Part des duels où un réglage garde sa valeur d'origine : trop de changements à la fois joueraient comme personne. */
    private const val KEPT = 0.6
}
