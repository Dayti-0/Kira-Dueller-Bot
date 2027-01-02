package simulateur

import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.util.SplittableRandom
import java.util.zip.GZIPInputStream
import kotlin.math.abs

/**
 * Ce qu'un vrai adversaire de Kira voyait et faisait, tick par tick, pendant tout un duel enregistré. Une ligne par tick, les
 * colonnes de [Seen] d'abord, celles de [Done] ensuite. Le fichier vient de « tools/duels/fantomes.py ».
 */
class Ghost(
    val id: Int, val beatKira: Boolean, lateTicks: Int, val size: Int, val ground: Ground,
    /** Ce qu'il inflige et encaisse, comparé aux autres : 1 pour l'adversaire moyen. */
    val strength: Double, val toughness: Double,

    /** Vrai si ce duel s'est joué dans le mode simulé. */
    val isLocal: Boolean,
    private val cells: ShortArray
) {

    fun get(field: Int, row: Int): Int = cells[field * size + row].toInt()

    /** Son trajet vers le serveur : d'autant plus long qu'il a visé un Kira ancien. */
    val delayMs = (60 + (lateTicks - 14) * 25.0).coerceIn(20.0, 130.0)

    /** Ce qu'il voyait à chaque tick, mis à l'échelle de [Look]. */
    val looks = Looks(size) { row -> Look.of { get(it, row) } }

    /** Prénoms des colonnes : distance, vitesse de Kira vers lui et de côté, la sienne, temps depuis les coups… */
    object Seen {
        const val DISTANCE = 0; const val HIS_SPEED = 1; const val HIS_SIDE = 2; const val SPEED = 3; const val SIDE = 4
        const val HURT = 5; const val HIS_HURT = 6; const val ITEM = 7; const val HELD_FOR = 8; const val HOOK = 9; const val CAST_AGO = 10
        const val HIS_ITEM = 11; const val HIS_USE = 12; const val HIS_HOOK = 13; const val GROUND = 14; const val HEIGHT = 15
        const val LIFE = 16; const val HIS_LIFE = 17; const val FIRE = 27
    }

    object Done {
        const val YAW = 18; const val PITCH = 19; const val FORWARD = 20; const val LEFT = 21; const val SPRINT = 22; const val JUMP = 23
        const val CLICK = 24; const val USE = 25; const val ACT = 26
    }

    companion object {
        const val FIELDS = 28
        const val CAST = 1
        const val POUR = 2

        /** De quoi tirer un moment au hasard, chez tous ou chez ceux du mode simulé. */
        val pool by lazy { Pool(all) }
        val localPool by lazy { Pool(locals) }

        /**
         * Les adversaires des duels d'UHC. En Classic et en OP, trop peu de duels sont enregistrés : ceux du mode passent devant,
         * et ceux d'UHC jouent avec les affaires du mode.
         */
        val all: List<Ghost> by lazy {
            val asked = System.getProperty("ghosts")
            locals + (if (asked != null && !isMixed) File(asked).inputStream() else resource("uhc")).use { read(it, isLocal = !isMixed) }
        }

        private val isMixed = Kit.isClassic || Kit.isOp

        /** Ceux du mode simulé, quand ce n'est pas l'UHC. */
        val locals: List<Ghost> by lazy {
            if (!isMixed) emptyList() else (System.getProperty("ghosts")?.let { File(it).inputStream() } ?: resource(if (Kit.isOp) "op" else "classic")).use { read(it, isLocal = true) }
        }

        /** L'adversaire d'un duel : chacun son tour, et un duel sur quatre pour ceux du mode simulé quand il y en a. */
        fun of(seed: Long): Ghost = when {
            locals.isEmpty() -> all[(seed % all.size).toInt()]
            seed % LOCAL_SHARE == 0L -> locals[(seed / LOCAL_SHARE % locals.size).toInt()]
            else -> all[locals.size + (seed % (all.size - locals.size)).toInt()]
        }

        /** Un duel sur deux se joue contre eux. « -Dlocals=1 » pour n'avoir qu'eux. */
        private val LOCAL_SHARE = System.getProperty("locals")?.toLong() ?: 2L

        private fun resource(name: String): InputStream = Ghost::class.java.getResourceAsStream("/fantomes-$name.gz") ?: error("Pas de fantômes : indiquer leur fichier avec -Dghosts=…")

        private fun read(stream: InputStream, isLocal: Boolean): List<Ghost> = DataInputStream(GZIPInputStream(stream.buffered(), 1 shl 16)).let { data ->
            val count = data.readInt()
            check(data.readInt() == FIELDS) { "Fantômes d'une autre version : refaire le fichier avec fantomes.py" }
            val width = data.readInt()
            List(count) { id ->
                val beatKira = data.readInt() == 0
                val late = data.readInt()
                val size = data.readInt()
                val startX = data.readFloat()
                val startZ = data.readFloat()
                val strength = data.readFloat().toDouble()
                val toughness = data.readFloat().toDouble()
                val ground = Ground(width, startX.toDouble(), startZ.toDouble(), ByteArray(width * width).also(data::readFully))
                val bytes = ByteArray(size * FIELDS * 2).also(data::readFully)
                Ghost(id, beatKira, late, size, ground, strength, toughness, isLocal, ShortArray(size * FIELDS) { (bytes[2 * it].toInt() shl 8 or (bytes[2 * it + 1].toInt() and 255)).toShort() })
            }
        }
    }
}

/** Un tick d'un duel enregistré. */
class Moment(val ghost: Ghost, val row: Int)

/** Les moments de ces duels, rangés par objet tenu. */
class Pool(ghosts: List<Ghost>) {
    private val byItem = List(ITEMS) { item ->
        Moments(ghosts.flatMap { ghost -> (0 until ghost.size).filter { ghost.get(Ghost.Seen.ITEM, it) == item }.map { Moment(ghost, it) } }, ghosts.size)
    }

    fun holding(item: Int): Moments = byItem[item]

    private companion object { const val ITEMS = 13 }
}

class Moments(private val list: List<Moment>, ghosts: Int) {
    /** Chance de tomber sur un de ces moments en tirant un adversaire, puis un de ses ticks. */
    val share = list.sumOf { 1.0 / it.ghost.size } / ghosts

    fun draw(chance: SplittableRandom): Moment = list[chance.nextInt(list.size)]
}

/** Le sol d'un vrai terrain, case par case, et la place où Kira y a commencé. L'adversaire commence en face. */
class Ground(private val width: Int, val startX: Double, val startZ: Double, private val heights: ByteArray) {
    val half = width / 2

    /** Hauteur de la case, comptée depuis celle où l'on marche le plus. */
    fun heightAt(x: Int, z: Int): Int = if (x in -half..half && z in -half..half) heights[(z + half) * width + x + half].toInt() else 0
}

/** Une situation de combat, en nombres comparables : un écart de un compte autant d'un côté que de l'autre. */
class Look(val item: Int, val hisItem: Int, val side: Float, val hisSide: Float, val yaw: Float, val parts: FloatArray) {

    /**
     * À quel point cette situation ressemble à [other]. En miroir, la gauche et la droite sont échangées : un joueur qui tourne
     * à gauche réagit comme il le ferait à droite.
     */
    fun distanceTo(other: Looks, row: Int, mirror: Float): Float = other.base(this, row, Float.MAX_VALUE) + other.sides(this, row, mirror)

    companion object {
        const val ITEM = 6f
        private const val SPEED = 150f
        private const val LIFE = 40f
        private const val HIS_LIFE = 80f
        const val HIS_ITEM = 1f

        fun of(get: (Int) -> Int): Look {
            val s = Ghost.Seen
            val distance = get(s.DISTANCE) / 100f
            // De près, un demi-bloc change tout ; de loin, il en faut trois
            val scaled = 2 * minOf(distance, 5f) + (distance - 5).coerceIn(0f, 5f) + 0.35f * (distance - 10).coerceAtLeast(0f)
            fun recent(ticks: Int) = minOf(ticks, 12) / 3f
            return Look(
                get(s.ITEM), group(get(s.HIS_ITEM)), get(s.SIDE) / SPEED, get(s.HIS_SIDE) / 200f, (get(Ghost.Done.YAW) / 120f).coerceIn(-3f, 3f),
                floatArrayOf(
                    scaled, get(s.HIS_SPEED) / 150f, get(s.SPEED) / SPEED, recent(get(s.HURT)), recent(get(s.HIS_HURT)), recent(get(s.CAST_AGO)),
                    get(s.HOOK) * 1.5f, get(s.FIRE) * 2.5f, get(s.LIFE) / LIFE, get(s.HIS_LIFE) / HIS_LIFE, get(s.HIS_HOOK) * 0.8f, get(s.HIS_USE) * 1.2f,
                    get(s.GROUND) * 0.6f, (get(s.HEIGHT) / 100f).coerceIn(-2.5f, 2.5f), minOf(get(s.HELD_FOR), 10) / 4f, get(Ghost.Done.CLICK) * 1f, (get(Ghost.Done.PITCH) / 150f).coerceIn(-3f, 3f)
                )
            )
        }

        /** Épée, canne, arc, à manger, ou autre chose. */
        private fun group(item: Int) = when (item) { 0, 1, 2 -> item; 3, 4 -> 3; else -> 5 }
    }
}

/** Toutes les situations d'un duel, à la suite en mémoire : chaque recherche en parcourt des milliers. */
class Looks(size: Int, at: (Int) -> Look) {
    private val items = ByteArray(size)
    private val hisItems = ByteArray(size)
    private val cells: FloatArray
    private val width: Int

    init {
        val first = at(0)
        width = SIDES + first.parts.size
        cells = FloatArray(size * width)
        for (row in 0 until size) {
            val look = at(row)
            items[row] = look.item.toByte()
            hisItems[row] = look.hisItem.toByte()
            val start = row * width
            cells[start] = look.side; cells[start + 1] = look.hisSide; cells[start + 2] = look.yaw
            look.parts.copyInto(cells, start + SIDES)
        }
    }

    /** L'écart sans la gauche ni la droite, le même dans les deux sens. S'arrête dès qu'il dépasse [least]. */
    fun base(look: Look, row: Int, least: Float): Float {
        var sum = 0f
        if (look.item != items[row].toInt()) sum += Look.ITEM
        if (look.hisItem != hisItems[row].toInt()) sum += Look.HIS_ITEM
        val parts = look.parts
        val start = row * width + SIDES
        for (i in parts.indices) {
            if (sum > least) return sum
            val gap = parts[i] - cells[start + i]
            sum += gap * gap
        }
        return sum
    }

    fun sides(look: Look, row: Int, mirror: Float): Float {
        val start = row * width
        val a = look.side - mirror * cells[start]
        val b = look.hisSide - mirror * cells[start + 1]
        val c = look.yaw - mirror * cells[start + 2]
        return a * a + b * b + c * c
    }

    private companion object {
        const val SIDES = 3
    }
}
