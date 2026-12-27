package best.spaghetcodes.kira.bot.features

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DuelBoardTest {

    /** Un tableau comme celui d'Hypixel, avec le caractère que le serveur glisse au milieu de chaque ligne. */
    private val board = DuelBoard(
        listOf(
            "12/26/26  m74U\uD83C\uDF82", "\uD83D\uDC7E", "Temps restant: 0\uD83C\uDF624:45", "\uD83D\uDCA3", "Adversaire:\uD83D\uDC7D",
            "↑ B0T_2s3jc9\uD83D\uDD2Exzm0qo 13❤", "\uD83D\uDC0D", "Mode: Classic Duel\uD83C\uDF6D", "Série de victoires globale: 12", "www.hypixel.net"
        )
    )

    @Test
    fun `the opponent's life is read on his line`() {
        assertEquals(13f, board.lifeOf("B0T_2s3jc9xzm0qo"))
        assertEquals(20f, DuelBoard(listOf("Opponent:", "Steve123 20♥")).lifeOf("Steve123"))
        assertEquals(9.5f, DuelBoard(listOf("Steve 9.5 ❤")).lifeOf("Steve"))
    }

    @Test
    fun `an opponent shown under another name is still found when his line is the only one`() {
        assertEquals(13f, board.lifeOf("Rival"))
        val both = DuelBoard(listOf("Moi 7❤", "Rival 16❤"))
        assertEquals(16f, both.lifeOf("Rival"))
        assertNull(both.lifeOf("Inconnu"))
    }

    @Test
    fun `the time left is read, but not the time of day`() {
        assertEquals(285_000L, board.timeLeftMs)
        assertEquals(605_000L, DuelBoard(listOf("Time Left: 10:05")).timeLeftMs)
        assertNull(DuelBoard(listOf("12/26/26 18:40")).timeLeftMs)
    }

    @Test
    fun `an empty board says nothing`() {
        assertNull(DuelBoard(emptyList()).lifeOf("Rival"))
        assertNull(DuelBoard(emptyList()).timeLeftMs)
    }
}
