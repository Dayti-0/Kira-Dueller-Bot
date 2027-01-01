package best.spaghetcodes.kira.gui.settings

import best.spaghetcodes.kira.core.Settings

/** L'enregistreur écrit les réglages modifiés : le simulateur n'en a pas. */
class Setting(val id: String) {
    fun isDefault(settings: Settings) = true
    fun describe(settings: Settings) = ""
}

object SettingsCatalog { val all = emptyList<Setting>() }
