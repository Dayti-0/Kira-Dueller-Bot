package best.spaghetcodes.kira.core

import best.spaghetcodes.kira.core.CameraDirector.Actor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CameraDirectorTest {

    private companion object {
        const val PLAYER_HEIGHT = 1.8
        const val ASPECT = 16.0 / 9
        val HALF_HEIGHT = tan(Math.toRadians(CameraDirector.FIELD_OF_VIEW / 2))
    }

    private class Shot(val time: Double, val view: View, val player: Actor, val opponent: Actor?)

    private fun nothing(@Suppress("UNUSED_PARAMETER") point: Point) = false

    private fun actor(feet: Point) = Actor(feet, PLAYER_HEIGHT)

    /** Filme une scène réglée d'avance : [player] et [opponent] disent où sont leurs pieds à chaque instant. */
    private fun film(
        seconds: Int, player: (Double) -> Point, opponent: (Double) -> Point? = { null }, fps: Int = 60,
        isSolid: (Point) -> Boolean = ::nothing
    ): List<Shot> {
        val director = CameraDirector(isSolid)
        return (0..seconds * fps).map {
            val time = it.toDouble() / fps
            val actors = actor(player(time)) to opponent(time)?.let(::actor)
            Shot(time, director.film(actors.first, actors.second, 0.0, 1.0 / fps), actors.first, actors.second)
        }
    }

    /** Une mêlée : les deux joueurs se tournent autour, sautent, s'éloignent et reviennent, en traversant le terrain. */
    private fun fighter(side: Int): (Double) -> Point = { t ->
        val gap = side * (1.6 + 1.2 * sin(2.3 * t))
        val turn = 1.2 * t + 1.5 * sin(0.7 * t)
        val jump = maxOf(0.0, sin(5 * t + side)) * 1.2
        Point(8 * sin(0.35 * t) + gap * cos(turn), jump, 10 * sin(0.27 * t) + gap * sin(turn))
    }

    /** Place de [point] dans l'image : de -1 à 1 dans chaque sens, ou null s'il est derrière la caméra. */
    private fun Shot.onScreen(point: Point): Pair<Double, Double>? {
        val seen = view.see(point)
        return if (seen.z <= 0) null else seen.x / seen.z / HALF_HEIGHT / ASPECT to seen.y / seen.z / HALF_HEIGHT
    }

    private fun Shot.shows(actor: Actor) =
        listOf(actor.feet, actor.head).all { point -> onScreen(point)?.let { (x, y) -> abs(x) < 1 && abs(y) < 1 } == true }

    private fun List<Shot>.share(condition: (Shot) -> Boolean) = count(condition).toDouble() / size

    @Test
    fun `a view knows its left from its right`() {
        // Tourné vers les z croissants, l'ouest est à droite
        val view = View(Point(0.0, 10.0, 0.0), 0.0, 0.0)
        val seen = view.see(Point(-1.0, 12.0, 5.0))
        assertEquals(Triple(1.0, 2.0, 5.0), Triple(seen.x, seen.y, seen.z))

        val below = View(Point(0.0, 10.0, 0.0), 90.0, 45.0).see(Point(-7.0, 3.0, 0.0))
        assertEquals(0.0, abs(below.x) + abs(below.y), 1e-9)
    }

    @Test
    fun `both fighters stay in the picture`() {
        val shots = film(60, fighter(1), fighter(-1)).filter { it.time > 2 }
        val player = shots.share { it.shows(it.player) }
        val opponent = shots.share { it.shows(it.opponent!!) }
        assertTrue(player > 0.99 && opponent > 0.97, "$player et $opponent")
    }

    @Test
    fun `the fight is filmed from close enough`() {
        val sizes = film(60, fighter(1), fighter(-1)).filter { it.time > 2 }.map {
            (it.onScreen(it.player.head)!!.second - it.onScreen(it.player.feet)!!.second) / 2
        }.sorted()
        // L'ancienne caméra montrait un joueur haut comme 8 % de l'image
        assertTrue(sizes[sizes.size / 10] > 0.15 && sizes[sizes.size / 2] > 0.2, "${sizes[sizes.size / 10]} puis ${sizes[sizes.size / 2]}")
    }

    @Test
    fun `it never moves nor turns abruptly`() {
        for ((before, after) in film(60, fighter(1), fighter(-1)).zipWithNext()) {
            val step = (after.view.position - before.view.position).length * 60
            val turn = abs(after.view.yaw - before.view.yaw) * 60
            assertTrue(step < 16 && turn < 46, "%.1f s : %.1f blocs et %.0f degrés par seconde".format(after.time, step, turn))
        }
    }

    @Test
    fun `the frame rate does not change the film`() {
        val slow = film(60, fighter(1), fps = 30)
        val fast = film(60, fighter(1), fps = 240)
        slow.forEachIndexed { i, shot ->
            val gap = (shot.view.position - fast[i * 8].view.position).length
            assertTrue(gap < 0.5, "%.2f blocs d'écart à %.1f s".format(gap, shot.time))
        }
    }

    @Test
    fun `a far opponent is filmed over the shoulder of the player`() {
        val shots = film(30, { Point(3 * sin(it), 0.0, 0.0) }, { Point(-4 * sin(it / 2), 0.0, 40.0) }).filter { it.time > 5 }
        for (shot in shots) {
            val opponent = checkNotNull(shot.opponent)
            assertTrue(shot.shows(shot.player) && shot.shows(opponent), "${shot.time} s")
            val (playerX) = shot.onScreen(shot.player.middle)!!
            val (opponentX) = shot.onScreen(opponent.middle)!!
            assertTrue(abs(playerX - opponentX) > 0.2, "Il ne le cache pas : $playerX et $opponentX")
            assertTrue(shot.view.see(shot.player.middle).z < 9, "Le joueur est au premier plan")
        }
    }

    @Test
    fun `alone, the player is filmed from all around`() {
        val shots = film(60, { Point(2 * sin(it), 0.0, it) })
        assertTrue(shots.last().view.yaw - shots.first().view.yaw > 360)
        assertTrue(shots.filter { it.time > 2 }.all { it.shows(it.player) })
    }

    @Test
    fun `it stays out of the walls and never loses sight of the player`() {
        // Un terrain de 12 blocs de côté entouré de murs de 5 blocs, avec un pilier au milieu
        fun isSolid(point: Point): Boolean {
            val isWall = abs(point.x) > 6 || abs(point.z) > 6
            val isPillar = abs(point.x) < 0.5 && abs(point.z) < 0.5
            return point.y < 0 || point.y < 5 && (isWall || isPillar)
        }
        fun lap(t: Double) = Point(4 * cos(t), 0.0, 4 * sin(t))
        for (opponent in listOf<(Double) -> Point?>({ null }, { lap(it + PI / 3) })) {
            var hiddenFor = 0
            for (shot in film(60, ::lap, opponent, isSolid = ::isSolid)) {
                assertTrue(!isSolid(shot.view.position), "Dans un mur à ${shot.time} s")
                val way = shot.view.position - shot.player.head
                hiddenFor = if ((1..100).any { isSolid(shot.player.head + way * (it / 100.0)) }) hiddenFor + 1 else 0
                assertTrue(hiddenFor < 30, "Joueur caché à ${shot.time} s")
            }
        }
    }

    @Test
    fun `it does not press against a player under a tree`() {
        // Un tronc, et des feuilles à ras de tête
        fun isSolid(point: Point): Boolean {
            val isTrunk = abs(point.x) < 0.5 && abs(point.z) < 0.5
            val isLeaf = point.y > 2 && abs(point.x) < 2.5 && abs(point.z) < 2.5
            return point.y < 0 || point.y < 6 && (isTrunk || isLeaf)
        }
        val shots = film(60, { Point(1.5 * cos(it / 2), 0.0, 1.5 * sin(it / 2)) }, isSolid = ::isSolid).filter { it.time > 2 }
        val tooClose = shots.share { (it.view.position - it.player.head).length < 2 }
        assertTrue(tooClose < 0.02, "Collée au joueur %.0f %% du temps".format(tooClose * 100))
    }

    @Test
    fun `it starts again behind the player after a teleport`() {
        // Le jeu fait glisser le joueur jusqu'à sa nouvelle place, pendant un tick
        for (distance in listOf(6.0, 300.0)) {
            val shots = film(10, { Point(0.0, 64.0, distance * ((it - 5) * 20).coerceIn(0.0, 1.0)) }, fps = 200)
            for (start in listOf(shots.first(), shots.first { it.time >= 5.05 })) {
                assertEquals(0.0, start.view.yaw, 0.2)
                assertTrue((start.view.position - start.player.middle).length < 4)
            }
            assertTrue((shots.last().view.position - shots.last().player.middle).length > 5, "Puis elle recule")
        }
    }
}
