package simulateur

import best.spaghetcodes.kira.core.Settings

/** « -Dset=recoilJump=true,headHealth=15 » : des réglages du menu ou de l'apprentissage, changés le temps d'un essai. */
object Changes {
    private val asked: Map<String, String> = System.getProperty("set").orEmpty().split(",").filter { it.isNotBlank() }.associate { it.substringBefore("=") to it.substringAfter("=") }
    private val used = HashSet<String>()

    /** Valeur de départ d'un réglage de l'apprentissage. Appelé depuis le code du bot, voir « construire.sh ». */
    @JvmStatic
    fun startOf(key: String, default: Double): Double = asked[key]?.let { used += key; it.toDouble() } ?: default

    fun applyTo(settings: Settings) {
        for (setter in settings.javaClass.methods) {
            if (!setter.name.startsWith("set") || setter.parameterCount != 1) continue
            val key = setter.name.removePrefix("set").replaceFirstChar(Char::lowercase)
            val text = asked[key] ?: continue
            val value: Any = when (setter.parameterTypes[0]) {
                Boolean::class.java -> text.toBooleanStrict()
                Int::class.java -> text.toInt()
                Float::class.java -> text.toFloat()
                String::class.java -> text
                else -> continue
            }
            setter.invoke(settings, value)
            used += key
        }
    }

    /** Une faute de frappe donnerait un essai qui ne change rien : mieux vaut s'arrêter. */
    fun check() = check(used.containsAll(asked.keys)) { "Réglages inconnus : ${asked.keys - used}" }
}
