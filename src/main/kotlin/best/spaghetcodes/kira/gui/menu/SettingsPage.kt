package best.spaghetcodes.kira.gui.menu

import best.spaghetcodes.kira.gui.render.Align
import best.spaghetcodes.kira.gui.render.Box
import best.spaghetcodes.kira.gui.render.Icon
import best.spaghetcodes.kira.gui.settings.Setting
import best.spaghetcodes.kira.gui.settings.SettingsSection
import best.spaghetcodes.kira.gui.ui.TOGGLE_HEIGHT
import best.spaghetcodes.kira.gui.ui.TOGGLE_WIDTH
import best.spaghetcodes.kira.gui.ui.Theme
import best.spaghetcodes.kira.gui.ui.button
import best.spaghetcodes.kira.gui.ui.buttonWidth
import best.spaghetcodes.kira.gui.ui.iconButton
import best.spaghetcodes.kira.gui.ui.rangeSlider
import best.spaghetcodes.kira.gui.ui.segmented
import best.spaghetcodes.kira.gui.ui.segmentedWidth
import best.spaghetcodes.kira.gui.ui.slider
import best.spaghetcodes.kira.gui.ui.textField
import best.spaghetcodes.kira.gui.ui.toggle
import best.spaghetcodes.kira.utils.Format
import best.spaghetcodes.kira.utils.tr

/** Une page de réglages : chaque section dans son encadré. */
class SettingsPage(id: String, icon: Icon, private val sections: List<SettingsSection>) : Page(id, icon) {

    override fun draw(menu: MenuContext, column: Box, top: Float): Float {
        var y = top
        for (section in sections) {
            y = SettingRows.section(menu, column, y, section, section.settings) + SECTION_GAP
        }
        return y - SECTION_GAP
    }
}

/** Affiche les réglages, chacun sur sa ligne : nom et explication à gauche, commande à droite. */
object SettingRows {

    private const val PADDING = 18f
    private const val MAX_CONTROL_WIDTH = 270f
    private const val VALUE_WIDTH = 78f
    private const val INFO_LINE = 16f
    private const val HEADING_HEIGHT = 28f

    /** Dessine l'encadré d'une section et renvoie son bas. */
    fun section(menu: MenuContext, column: Box, top: Float, section: SettingsSection, settings: List<Setting>): Float {
        val visible = settings.filter { it.isVisible(menu.settings) }
        menu.canvas.icon(section.icon, column.x + 9f, top + 9f, 15f, Theme.TEXT_FAINT)
        menu.canvas.text(tr("kira.section.${section.id}"), column.x + 24f, top + 9f, Theme.HEADING, Theme.TEXT, maxWidth = column.width - 24f)
        return card(menu, column, top + HEADING_HEIGHT, visible)
    }

    fun card(menu: MenuContext, column: Box, top: Float, settings: List<Setting>): Float {
        val heights = settings.map { rowHeight(menu, column, it) }
        val box = Box(column.x, top, column.width, heights.sum())
        menu.canvas.roundRect(box, Theme.RADIUS, Theme.CARD)
        var y = top
        settings.forEachIndexed { i, setting ->
            if (i > 0) menu.canvas.rect(Box(box.x + PADDING, y - 0.5f, box.width - 2 * PADDING, 1f), Theme.LINE)
            row(menu, Box(box.x, y, box.width, heights[i]), setting)
            y += heights[i]
        }
        return box.bottom
    }

    /** Sur un petit écran, la commande rétrécit pour laisser de la place au texte. */
    private fun controlWidth(row: Box) = minOf(MAX_CONTROL_WIDTH, row.width * 0.385f)

    private fun info(setting: Setting) = tr("kira.setting.${setting.id}.info")

    private fun textWidth(row: Box, setting: Setting): Float = row.width - 2 * PADDING - 34f - when (setting) {
        is Setting.Switch -> TOGGLE_WIDTH + 12f
        is Setting.ClickPreview -> 0f
        else -> controlWidth(row) + 12f
    }

    private fun rowHeight(menu: MenuContext, column: Box, setting: Setting): Float {
        val lines = menu.canvas.wrap(info(setting), Theme.BODY, textWidth(column, setting)).size
        val text = 38f + lines * INFO_LINE
        return when (setting) {
            is Setting.ClickPreview -> text + ClickCurve.HEIGHT + 8f
            is Setting.Messages -> maxOf(text, messagesHeight(setting.property.get(menu.settings).size))
            else -> text
        }
    }

    private fun row(menu: MenuContext, row: Box, setting: Setting) {
        val canvas = menu.canvas
        val ui = menu.ui
        val width = textWidth(row, setting)
        val lines = canvas.wrap(info(setting), Theme.BODY, width)
        canvas.text(tr("kira.setting.${setting.id}"), row.x + PADDING, row.y + 20f, Theme.LABEL, Theme.TEXT, maxWidth = width)
        lines.forEachIndexed { i, line ->
            canvas.text(line, row.x + PADDING, row.y + 38f + i * INFO_LINE, Theme.BODY, Theme.TEXT_SOFT)
        }

        val control = Box(row.right - PADDING - controlWidth(row), row.y, controlWidth(row), row.height)
        val controlLeft = when (setting) {
            is Setting.Switch -> switch(menu, row, setting)
            is Setting.Slider -> slider(menu, control, setting)
            is Setting.Range -> range(menu, control, setting)
            is Setting.Choice -> choice(menu, control, setting)
            is Setting.Messages -> messages(menu, control, setting)
            is Setting.ClickPreview -> {
                ClickCurve.draw(menu, Box(row.x + PADDING, row.y + 38f + lines.size * INFO_LINE, row.width - 2 * PADDING, ClickCurve.HEIGHT))
                control.x
            }
            is Setting.HudPosition -> {
                val label = tr("kira.action.move")
                val button = control.rightCenter(ui.buttonWidth(label, Icon.MOVE), 30f)
                if (ui.button("setting.hudPosition", button, label, Icon.MOVE)) menu.host.openHudEditor()
                button.x
            }
        }
        if (!setting.isDefault(menu.settings)) {
            val button = Box(controlLeft - 32f, row.centerY - 13f, 26f, 26f)
            if (ui.iconButton("setting.${setting.id}.reset", button, Icon.RESET, tr("kira.action.resetSetting"), Theme.TEXT_FAINT)) {
                setting.reset(menu.settings)
                menu.settingChanged()
            }
        }
    }

    /** Toute la ligne est cliquable : l'interrupteur seul est petit. */
    private fun switch(menu: MenuContext, row: Box, setting: Setting.Switch): Float {
        val ui = menu.ui
        val box = row.inset(PADDING, 0f).rightCenter(TOGGLE_WIDTH, TOGGLE_HEIGHT)
        val isOn = setting.property.get(menu.settings)
        val label = Box(row.x, row.y, box.x - 40f - row.x, row.height)
        var result = ui.toggle("setting.${setting.id}", box, isOn, isRowHovered = ui.isHovered(row))
        if (ui.isClicked("setting.${setting.id}.row", label)) result = !isOn
        if (result != isOn) {
            setting.property.set(menu.settings, result)
            menu.settingChanged()
        }
        return box.x
    }

    private fun slider(menu: MenuContext, control: Box, setting: Setting.Slider): Float {
        val ui = menu.ui
        val id = "setting.${setting.id}"
        val value = setting.value(menu.settings)
        val position = setting.scale.position(value)
        val bar = Box(control.x, control.centerY - 12f, control.width - VALUE_WIDTH - 10f, 24f)
        val moved = ui.slider(id, bar, position)
        if (moved != position) change(menu, setting, setting.scale.value(moved))

        // Le nombre se tape aussi au clavier
        val field = control.rightCenter(VALUE_WIDTH, 26f)
        val shown = setting.value(menu.settings)
        ui.textField(
            "$id.value", field, setting.unit.format(shown), maxLength = 8, style = Theme.SMALL, align = Align.CENTER,
            raw = setting.unit.number(shown)
        ) { typed ->
            val number = typed.replace(',', '.').trim().toFloatOrNull()?.takeUnless { it.isNaN() }
            if (number != null) change(menu, setting, setting.scale.fit(number * setting.unit.divisor))
        }
        return control.x
    }

    private fun change(menu: MenuContext, setting: Setting.Slider, value: Float) {
        if (value == setting.value(menu.settings)) return
        setting.change(menu.settings, value)
        menu.settingChanged()
    }

    private fun range(menu: MenuContext, control: Box, setting: Setting.Range): Float {
        val settings = menu.settings
        val scale = setting.scale
        // Les deux réglages peuvent être inversés dans un ancien fichier
        val low = minOf(setting.low.get(settings), setting.high.get(settings)).toFloat()
        val high = maxOf(setting.low.get(settings), setting.high.get(settings)).toFloat()
        val bar = Box(control.x, control.centerY - 12f, control.width - VALUE_WIDTH - 10f, 24f)
        val before = scale.position(low) to scale.position(high)
        val after = menu.ui.rangeSlider("setting.${setting.id}", bar, before.first, before.second)
        if (after != before) {
            setting.low.set(settings, scale.value(after.first).toInt())
            setting.high.set(settings, scale.value(after.second).toInt())
            menu.settingChanged()
        }
        menu.canvas.text(
            setting.unit.format(low, high), control.right - VALUE_WIDTH / 2, control.centerY,
            Theme.SMALL, Theme.TEXT, Align.CENTER, VALUE_WIDTH + 6f
        )
        return control.x
    }

    private fun choice(menu: MenuContext, control: Box, setting: Setting.Choice): Float {
        val options = setting.options.map { tr("kira.setting.${setting.id}.$it") }
        val box = control.rightCenter(minOf(menu.ui.segmentedWidth(options), control.width), 30f)
        val selected = setting.get(menu.settings)
        val result = menu.ui.segmented("setting.${setting.id}", box, options, selected)
        if (result != selected) {
            setting.set(menu.settings, result)
            menu.settingChanged()
        }
        return box.x
    }

    private fun messagesHeight(count: Int): Float =
        2 * MESSAGES_MARGIN + count * MESSAGE_LINE + if (count < MAX_MESSAGES) ADD_HEIGHT else MESSAGE_HEIGHT - MESSAGE_LINE

    /** Un champ par message, une croix pour l'enlever, et un bouton « + » en dessous pour en ajouter. */
    private fun messages(menu: MenuContext, control: Box, setting: Setting.Messages): Float {
        val ui = menu.ui
        val id = "setting.${setting.id}"
        val before = setting.property.get(menu.settings)
        val after = before.toMutableList()
        var removed = -1
        before.forEachIndexed { i, message ->
            val y = control.y + MESSAGES_MARGIN + i * MESSAGE_LINE
            val field = Box(control.x, y, control.width - REMOVE_ROOM, MESSAGE_HEIGHT)
            after[i] = ui.textField("$id.$i", field, message, MAX_CHAT_LENGTH, hint = tr("kira.messages.empty"))
            val cross = Box(control.right - 26f, y + 2f, 26f, 26f)
            if (before.size > 1 && ui.iconButton("$id.$i.remove", cross, Icon.CLOSE, tr("kira.messages.remove"), Theme.TEXT_FAINT)) removed = i
        }
        if (removed >= 0) after.removeAt(removed)
        if (before.size < MAX_MESSAGES) {
            val label = tr("kira.messages.add")
            val button = Box(control.x, control.y + MESSAGES_MARGIN + before.size * MESSAGE_LINE, ui.buttonWidth(label, Icon.PLUS), ADD_HEIGHT)
            if (ui.button("$id.add", button, label, Icon.PLUS)) {
                // Une ligne encore vide sert d'abord
                if (after.none { it.isBlank() }) after += ""
                val line = after.indexOfFirst { it.isBlank() }
                ui.startEditing("$id.$line", after[line], MAX_CHAT_LENGTH)
            }
        }
        if (after != before) {
            setting.property.set(menu.settings, after)
            menu.settingChanged()
        }
        return control.x
    }

    /** Longueur maximale d'un message du chat, avec un peu de marge pour la commande qui l'envoie. */
    private const val MAX_CHAT_LENGTH = 90

    private const val MAX_MESSAGES = 10
    private const val MESSAGES_MARGIN = 14f
    private const val MESSAGE_HEIGHT = 30f
    private const val MESSAGE_LINE = 36f
    private const val REMOVE_ROOM = 30f
    private const val ADD_HEIGHT = 28f
}
