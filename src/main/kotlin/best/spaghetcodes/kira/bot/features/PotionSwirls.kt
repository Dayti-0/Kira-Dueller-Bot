package best.spaghetcodes.kira.bot.features

import net.minecraft.entity.player.EntityPlayer

/**
 * Lit les potions d'un autre joueur à la couleur des volutes qui tournent autour de lui.
 *
 * Le jeu ne dit pas quels effets ont les autres, mais il montre une couleur : le mélange de celles de leurs potions.
 * Chaque mélange possible avec les potions des kits est calculé une fois, puis reconnu.
 */
object PotionSwirls {

    /** @property id numéro de l'effet dans le jeu. [level] : 1 pour « I ». Une couleur compte autant de fois que son niveau */
    private class Swirl(val id: Int, val color: Int, val level: Int)

    const val SPEED = 1
    const val SLOWNESS = 2
    const val STRENGTH = 5
    const val REGENERATION = 10
    const val RESISTANCE = 11
    const val INVISIBILITY = 14
    const val POISON = 19
    const val WITHER = 20

    /** Les potions des kits du Blitz, plus de la régénération et de l'absorption des pommes en or. */
    private val KNOWN = listOf(
        Swirl(STRENGTH, 0x932423, 1), Swirl(SLOWNESS, 0x5A6C81, 1), Swirl(SLOWNESS, 0x5A6C81, 2), Swirl(SPEED, 0x7CAFC6, 1), Swirl(SPEED, 0x7CAFC6, 2),
        Swirl(RESISTANCE, 0x99453A, 1), Swirl(REGENERATION, 0xCD5CAB, 1), Swirl(REGENERATION, 0xCD5CAB, 2), Swirl(INVISIBILITY, 0x7F8392, 2),
        Swirl(12, 0xE49A3A, 2), Swirl(POISON, 0x4E9331, 2), Swirl(WITHER, 0x352A27, 3), Swirl(18, 0x484D48, 3), Swirl(17, 0x587653, 20), Swirl(15, 0x1F1F23, 1),
        Swirl(9, 0x551D4A, 1), Swirl(22, 0x2552A5, 1), Swirl(21, 0xF87D23, 1), Swirl(23, 0xF82423, 1)
    )

    /** Autant d'effets à la fois, c'est déjà rare. */
    private const val MOST = 3

    private val blends: Map<Int, Set<Int>> by lazy {
        val found = HashMap<Int, Set<Int>>()
        // Les mélanges les plus simples d'abord : si deux donnent la même couleur, c'est le plus simple qui reste
        for (size in 1..MOST) combine(size, 0, emptyList()) { found.putIfAbsent(blend(it), it.map(Swirl::id).toSet()) }
        found
    }

    /** Numéros des effets de ce joueur, ou un ensemble vide si aucun n'est visible ou reconnu. */
    fun of(player: EntityPlayer): Set<Int> = effectsOf(player.dataWatcher.getWatchableObjectInt(COLOR))

    internal fun effectsOf(color: Int): Set<Int> {
        if (color == 0) return emptySet()
        blends[color]?.let { return it }
        // Le jeu additionne des fractions : selon l'ordre, chaque teinte peut tomber un cran à côté
        for (r in -1..1) for (g in -1..1) for (b in -1..1) blends[color + (r shl 16) + (g shl 8) + b]?.let { return it }
        return emptySet()
    }

    private fun combine(size: Int, from: Int, chosen: List<Swirl>, use: (List<Swirl>) -> Unit) {
        if (size == 0) return use(chosen)
        for (i in from until KNOWN.size) if (chosen.none { it.id == KNOWN[i].id }) combine(size - 1, i + 1, chosen + KNOWN[i], use)
    }

    private fun blend(swirls: List<Swirl>): Int {
        val total = swirls.sumOf { it.level }
        fun channel(shift: Int): Int {
            var sum = 0f
            for (swirl in swirls) repeat(swirl.level) { sum += (swirl.color shr shift and 255) / 255f }
            return (sum / total * 255f).toInt()
        }
        return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    /** Case où le jeu range la couleur des volutes. */
    private const val COLOR = 7
}
