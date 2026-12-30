package best.spaghetcodes.kira.bot

import java.text.Normalizer

/**
 * Les kits du Blitz.
 *
 * Leur ordre est celui de la page d'accueil : d'abord ceux avec lesquels Kira gagne le plus en simulation, puis ceux qui
 * n'ont pas été mesurés.
 *
 * @property displayName nom affiché, celui du serveur en anglais
 * @param signature les objets et l'armure qui font reconnaître le kit, écrits comme par KitPicker.itemsOf, sans ceux de [COMMON]
 * @param otherNames ses autres noms possibles dans le menu du serveur, dans la langue du joueur par exemple
 */
enum class BlitzKit(val displayName: String, signature: String, private vararg val otherNames: String) {
    ARCHER("Archer", "bow helmetDiamond chestplateCloth leggingsCloth bootsCloth"),
    NECROMANCER("Necromancer", "shovelDiamond bow helmetChain chestplateChain leggingsChain bootsIron egg:54 egg:51", "Nécromancien"),
    ROGUE("Rogue", "swordIron swordWood bow helmetCloth chestplateCloth leggingsCloth bootsIron potion:18 potion:14", "Voleur", "Roublard"),
    PALADIN("Paladin", "swordIron helmetIron chestplateIron potion:6"),
    ARMORER("Armorer", "helmetCloth chestplateCloth leggingsCloth bootsCloth", "Armurier", "Armourer"),
    ASTRONAUT("Astronaut", "helmetChain chestplateChain leggingsChain bootsIron potion:11", "Astronaute"),
    BAKER("Baker", "swordIron helmetCloth chestplateCloth leggingsCloth bootsIron potion:11 potion:10 cake appleGold", "Boulanger", "Pâtissier"),
    KNIGHT("Knight", "swordIron helmetGold chestplateGold leggingsGold bootsGold", "Chevalier"),
    GUARDIAN("Guardian", "helmetCloth chestplateIron leggingsCloth bootsIron potion:21 potion:6", "Gardien"),
    HUNTER("Hunter", "bow chestplateChain leggingsChain potion:1", "Chasseur"),
    GOLEM("Golem", "hatchetIron chestplateChain bootsChain potion:22 appleGold"),
    MEATMASTER("Meatmaster", "swordIron helmetDiamond chestplateCloth leggingsCloth bootsIron egg:92 egg:90 saddle carrotOnAStick", "Meat Master", "Boucher"),
    SHADOW_KNIGHT("Shadow Knight", "swordIron skull chestplateCloth leggingsChain bootsCloth potion:15", "Chevalier de l'ombre", "Chevalier noir"),
    FISHERMAN("Fisherman", "helmetChain chestplateChain leggingsChain bootsIron", "Pêcheur"),
    VIKING("Viking", "hatchetDiamond helmetIron chestplateCloth leggingsCloth bootsIron"),
    PIGMAN("Pigman", "swordGold helmetGold chestplateCloth leggingsCloth bootsGold potion:7 egg:57", "Homme-cochon"),
    FARMER("Farmer", "swordIron helmetCloth chestplateCloth leggingsIron bootsIron egg:93 egg", "Fermier"),
    TROLL("Troll", "stick helmetCloth chestplateCloth leggingsCloth bootsCloth potion:14 potion:9 egg:98 egg:66 snowball fireball"),
    TOXICOLOGIST("Toxicologist", "helmetGold chestplateIron leggingsCloth bootsGold potion:19 potion:10", "Toxicologue"),
    HORSETAMER("Horsetamer", "hatchetDiamond helmetCloth chestplateCloth leggingsCloth bootsDiamond apple egg:100", "Horse Tamer", "Dresseur de chevaux"),
    REAPER("Reaper", "hoeDiamond helmetIron chestplateCloth leggingsChain potion:20 potion:23", "Faucheur", "Faucheuse"),
    SNOWMAN("Snowman", "hatchetDiamond helmetIron chestplateCloth leggingsCloth bootsIron egg:97 snowball", "Bonhomme de neige"),
    SCOUT("Scout", "helmetCloth chestplateCloth leggingsCloth bootsCloth potion:1 potion:2 potion:14 potion:10", "Éclaireur"),
    WARLOCK("Warlock", "helmetCloth chestplateDiamond leggingsCloth bootsIron potion:5 potion:7", "Démoniste", "Sorcier"),
    RED_DRAGON("Red Dragon", "helmetIron chestplateChain leggingsCloth bootsDiamond potion:12 egg:62 flintAndSteel", "RedDragon", "Dragon rouge"),
    SLIMEY_SLIME("Slimey Slime", "hatchetDiamond helmetIron chestplateCloth leggingsCloth bootsIron potion:2 egg:55", "SlimeySlime", "Slime"),
    JOCKEY("Jockey", "swordIron chestplateIron leggingsChain egg:93"),
    SPELEOLOGIST("Speleologist", "pickaxeDiamond helmetDiamond chestplateCloth leggingsCloth bootsIron egg:96 bowl", "Spéléologue"),
    HYPE_TRAIN("Hype Train", "swordIron helmetCloth chestplateCloth leggingsCloth bootsIron tnt minecart rail", "HypeTrain"),
    FLORIST("Florist", "flower2 hatchetDiamond helmetCloth chestplateCloth leggingsChain bootsIron", "Fleuriste"),
    DIVER("Diver", "helmetGold chestplateCloth leggingsCloth bootsDiamond", "Plongeur"),
    ARACHNOLOGIST("Arachnologist", "swordIron helmetIron chestplateCloth leggingsChain bootsIron egg:52", "Arachnologue"),
    BLAZE("Blaze", "swordIron helmetCloth chestplateIron leggingsCloth bootsCloth egg:61"),
    WOLFTAMER("Wolftamer", "hatchetIron helmetCloth chestplateCloth leggingsCloth bootsDiamond rottenFlesh egg:95", "Wolf Tamer", "Dresseur de loups"),
    TIM("Tim", "helmetCloth chestplateCloth leggingsDiamond bootsCloth apple egg:101"),
    CREEPERTAMER("Creepertamer", "chestplateDiamond leggingsCloth egg:50 tnt", "Creeper Tamer", "Dresseur de creepers");

    private val signature: Set<String> = signature.split(" ").toSet()

    private val names: List<String> by lazy { (listOf(displayName) + otherNames).map(::simplify) }

    companion object {
        private val all = values()

        /** Ceux avec lesquels Kira gagne le plus en simulation, face à un joueur qui a lui aussi un des meilleurs kits. */
        val RECOMMENDED = setOf(ARCHER, NECROMANCER, ROGUE)

        /** Une partie des kits se ressemble : il faut assez d'objets en commun, et un seul kit qui sorte du lot. */
        private const val MIN_LIKENESS = 0.5
        private const val MIN_LEAD = 0.08

        /** Ce que beaucoup de kits ont en plus du leur : le serveur le donne aussi à ceux qui n'ont pas d'arme ou de quoi manger. */
        private val COMMON = setOf("fishingRod", "hatchetStone", "swordStone", "wood", "beefCooked", "arrow", "glassBottle")

        fun byName(name: String): BlitzKit? {
            val wanted = simplify(name)
            return all.firstOrNull { wanted in it.names }
        }

        /** Le kit dont ce texte du serveur parle : « Rogue Kit », « §aKit Voleur X »… Le nom le plus long l'emporte. */
        fun inText(text: String): BlitzKit? {
            val words = " ${simplify(text)} "
            return all.flatMap { kit -> kit.names.filter { " $it " in words }.map { kit to it.length } }.maxByOrNull { it.second }?.first
        }

        /**
         * Le kit qui a ces objets, ou null si aucun ne sort du lot. [expected], le kit demandé au serveur, suffit à trancher
         * quand il ressemble assez.
         */
        fun recognize(items: Set<String>, expected: BlitzKit? = null): BlitzKit? {
            val own = items - COMMON
            if (own.isEmpty()) return null
            val ranking = all.map { it to it.likeness(own) }.sortedByDescending { it.second }
            val (best, likeness) = ranking.first()
            if (likeness < MIN_LIKENESS) return null
            if (likeness - ranking[1].second >= MIN_LEAD) return best
            return expected?.takeIf { it.likeness(own) > likeness - MIN_LEAD }
        }

        /** Minuscules, sans couleurs ni accents, un seul espace entre les mots. */
        fun simplify(text: String): String =
            Normalizer.normalize(text.replace(Regex("§."), ""), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
                .lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()
    }

    /** Part des objets en commun, entre 0 et 1. */
    private fun likeness(items: Set<String>): Double = (items intersect signature).size.toDouble() / (items union signature).size
}
