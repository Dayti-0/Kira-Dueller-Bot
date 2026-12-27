package best.spaghetcodes.kira.gametest

import best.spaghetcodes.kira.bot.Bot
import best.spaghetcodes.kira.bot.BotMode
import best.spaghetcodes.kira.bot.player.Key
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.EntityUtils
import net.minecraft.item.ItemBow
import java.io.File
import java.util.Locale

/** Mesure provisoire : ce que coûte chaque geste quand le bot renonce à un tir. 0 change de main, 1 lâche, 2 lâche et rebande. */
suspend fun Steps.gestures() {
    val lines = ArrayList<String>()
    var tick = 0
    var style = 0
    var wasDrawing = false
    var drawn = 0
    var hasGivenUp = false
    var shots = 0
    System.setProperty("kira.geste", "0")
    scene(BotMode.BOW, Scene.ARCHER, seconds = 420) { duel ->
        val player = mc.thePlayer
        val isDrawing = player.isUsingItem && player.itemInUse?.item is ItemBow
        val faced = duel.arrowsFaced
        val seen = Bot.match?.opponent?.let { EntityUtils.getDistanceNoY(player, it) } ?: -1f
        lines += "%5d g%d %s%02d case%d %s %s %s vx%.3f vz%.3f x%.3f z%.3f y%.2f regard%.0f d%.1f t%d l%d f%d r%d p%d s%d".format(
            Locale.ROOT, tick++, style, if (isDrawing) "B" else "-", if (isDrawing) player.itemInUseDuration else 0, player.inventory.currentItem,
            if (player.onGround) "sol" else "air", if (Movement.isDashing) "elan" else "----", if (Key.USE.binding.isKeyDown) "U" else ".",
            player.posX - player.prevPosX, player.posZ - player.prevPosZ, player.posX, player.posZ, player.posY, player.rotationYaw, seen,
            duel.arrows, duel.droppedArrows, faced.size, faced.count { it.isHit }, duel.arrowHits, duel.fightTicks
        )
        if (wasDrawing && !isDrawing && drawn < 19) hasGivenUp = true
        // Un tir complet après un abandon finit la mesure : au geste suivant
        if (hasGivenUp && duel.arrows > shots) {
            hasGivenUp = false
            style = (style + 1) % 3
            System.setProperty("kira.geste", "$style")
        }
        if (!hasGivenUp) shots = duel.arrows
        wasDrawing = isDrawing
        drawn = if (isDrawing) player.itemInUseDuration else 0
        false
    }
    File(Report.folder, "deroule-gestes.txt").writeText(lines.joinToString("\n", postfix = "\n"))
    System.clearProperty("kira.geste")
}
