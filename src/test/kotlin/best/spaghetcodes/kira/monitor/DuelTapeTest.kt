package best.spaghetcodes.kira.monitor

import best.spaghetcodes.kira.utils.Background
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.GregorianCalendar
import kotlin.test.Test
import kotlin.test.assertEquals

class DuelTapeTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val folder by lazy { File(temporary.root, "duels") }
    private val evening = GregorianCalendar(2026, 11, 31, 21, 5, 9).timeInMillis

    private fun files() = folder.list().orEmpty().sorted()

    @Test
    fun `the duel can be read while it is played, and its result ends up in the name`() {
        val tape = DuelTape(folder, "Bow Spleef", evening)

        repeat(45) { tape.add("ligne $it") }
        Background.flush()
        assertEquals(listOf("2026-12-31_21-05-09_Bow-Spleef.csv"), files())
        assertEquals(40, File(folder, files().single()).readLines().size)

        tape.close("perdu")
        Background.flush()
        assertEquals(listOf("2026-12-31_21-05-09_Bow-Spleef_perdu.csv"), files())
        assertEquals((0 until 45).map { "ligne $it" }, File(folder, files().single()).readLines())
    }

    @Test
    fun `only the last duels are kept, and other files are left alone`() {
        folder.mkdirs()
        for (day in 10..15) File(folder, "2026-12-${day}_12-00-00_Sumo_gagne.csv").writeText("x".repeat(10))
        File(folder, "mes notes.csv").writeText("à garder")

        DuelTape.makeRoom(folder, maxFiles = 4, maxBytes = 1000)
        assertEquals(listOf("12", "13", "14", "15"), files().dropLast(1).map { it.substring(8, 10) })

        DuelTape.makeRoom(folder, maxFiles = 4, maxBytes = 25)
        assertEquals(listOf("14", "15"), files().dropLast(1).map { it.substring(8, 10) })

        // Même trop gros, le dernier duel reste
        DuelTape.makeRoom(folder, maxFiles = 4, maxBytes = 5)
        assertEquals(listOf("2026-12-15_12-00-00_Sumo_gagne.csv", "mes notes.csv"), files())
    }

    @Test
    fun `numbers are written to the hundredth`() {
        assertEquals(listOf("0", "12.35", "-3.5", "64", "0", "1200000.5"), listOf(0.0, 12.3456, -3.5, 64.0, -0.001, 1200000.5).map(DuelRecorder::short))
    }
}
