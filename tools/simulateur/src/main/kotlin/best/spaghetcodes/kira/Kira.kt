package best.spaghetcodes.kira

import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.core.DefaultSettings
import best.spaghetcodes.kira.core.Settings
import java.io.File

object BuildInfo { const val VERSION = "simulateur" }

object Kira {
    val folder = File(System.getProperty("kira.folder") ?: "${System.getProperty("java.io.tmpdir")}/kira-sim")
    val tunerDir = File(folder, "Tuner")
    var settings: Settings = DefaultSettings()
    fun changeMode(mode: BotMode) { settings.mode = mode }
}
