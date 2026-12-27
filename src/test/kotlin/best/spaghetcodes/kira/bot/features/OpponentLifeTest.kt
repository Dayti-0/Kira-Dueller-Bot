package best.spaghetcodes.kira.bot.features

import kotlin.test.Test
import kotlin.test.assertEquals

class OpponentLifeTest {

    private val life = OpponentLife()

    @Test
    fun `what the server says is used as soon as it moves`() {
        life.update(mine = 20f, told = 20f, hitsLanded = 0)
        life.update(mine = 14f, told = 17f, hitsLanded = 1)
        life.update(mine = 14f, told = 9f, hitsLanded = 2)
        assertEquals(9f, life.value)
    }

    @Test
    fun `a life that never moves is guessed from the hits exchanged`() {
        life.update(mine = 20f, told = 20f, hitsLanded = 0)
        assertEquals(20f, life.value)

        // Deux coups à trois points de vie reçus, trois donnés
        life.update(mine = 17f, told = 20f, hitsLanded = 1)
        life.update(mine = 18f, told = 20f, hitsLanded = 2)
        life.update(mine = 15f, told = 20f, hitsLanded = 3)
        assertEquals(11f, life.value)

        life.update(mine = 15f, told = 20f, hitsLanded = 12)
        assertEquals(1f, life.value)
    }
}
