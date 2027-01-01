package best.spaghetcodes.kira.monitor

import best.spaghetcodes.kira.BuildInfo
import best.spaghetcodes.kira.Kira
import best.spaghetcodes.kira.bot.Bot
import best.spaghetcodes.kira.bot.Match
import best.spaghetcodes.kira.bot.features.IncomingArrow
import best.spaghetcodes.kira.bot.features.PotionSwirls
import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Key
import best.spaghetcodes.kira.bot.player.Keys
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.core.KiraLog
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.gui.settings.SettingsCatalog
import best.spaghetcodes.kira.utils.Clock
import net.minecraft.block.Block
import net.minecraft.entity.Entity
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.entity.projectile.EntityArrow
import net.minecraft.init.Blocks
import net.minecraft.item.ItemPotion
import net.minecraft.item.ItemStack
import net.minecraft.util.BlockPos
import net.minecraft.util.MovingObjectPosition.MovingObjectType.BLOCK
import java.io.File
import java.util.Locale
import kotlin.math.floor

/**
 * Note chaque duel du bot dans un fichier, de quoi le revoir sans vidéo : ce que font les deux joueurs à chaque tick,
 * ce que le bot est en train de faire, et le terrain autour de lui.
 *
 * Trois sortes de lignes : `#` pour les informations, `=` pour ce qui change peu (terrain, barre d'objets, effets, ping), écrit une
 * fois par seconde, et une ligne de [COLUMNS] par tick. `tools/duels/relire.py` en tire un résumé.
 *
 * Il regarde seulement : rien ici ne change ce que fait le bot.
 */
object DuelRecorder {

    /** Où écrire les duels. Null tant que le mod n'est pas chargé, et dans les tests : rien n'est enregistré. */
    var folder: File? = null

    private class Recording(val match: Match, val tape: DuelTape) {
        var ticks = 0
        var hitsLanded = 0
        var hitsTaken = 0
        val events = ArrayList<String>()
    }

    private var recording: Recording? = null

    fun start(match: Match, values: Map<String, Double>) {
        finish(null)
        val folder = folder ?: return
        if (!Kira.settings.recordDuels) return
        val now = System.currentTimeMillis()
        val tape = DuelTape(folder, match.mode.displayName, now)
        recording = Recording(match, tape)
        tape.add("# Kira ${BuildInfo.VERSION} ; ${match.mode.displayName}")
        val changed = SettingsCatalog.all.filterNot { it.isDefault(Kira.settings) || it.id in PRIVATE }
        tape.add("# réglages modifiés : " + changed.joinToString(" ; ") { "${it.id}=${it.describe(Kira.settings)}" })
        tape.add("# réglages appris : " + values.entries.joinToString(" ; ") { "${it.key}=${it.value}" })
        tape.add(COLUMNS)
    }

    /** [won] est null si le duel s'arrête sans vainqueur connu. */
    fun finish(won: Boolean?) {
        val ending = recording ?: return
        recording = null
        ending.match.kit?.let { ending.tape.add("# kit : ${it.displayName}") }
        ending.tape.add("# coups donnés : ${ending.match.hitsLanded} ; coups reçus : ${ending.match.hitsTaken}")
        ending.tape.close(when (won) { true -> "gagne"; false -> "perdu"; null -> "inconnu" })
    }

    /** Un fait ponctuel, ajouté à la ligne du tick en cours. */
    fun note(event: String) {
        recording?.events?.add(event)
    }

    /** À appeler à la fin de chaque tick, une fois toutes les touches choisies. */
    fun tick(player: EntityPlayer, opponent: EntityPlayer?, gestures: () -> List<String>) {
        val current = recording ?: return
        // Le vainqueur est connu : la suite n'est plus un combat
        if (current.match.won != null) return
        try {
            val time = Clock.now() - current.match.startedAt
            if (current.ticks == ITEMS_TICK) current.tape.add("=objets;$time;" + items(player))
            if (current.ticks++ % TICKS_PER_SCENE == 0) {
                current.tape.add("=terrain;$time;" + terrain(player))
                current.tape.add("=barre;$time;" + hotbar(player))
                current.tape.add("=ping;$time;${ping(player)};${ping(opponent)}")
                // Le jeu ne donne pas les effets de l'adversaire : ceux-ci se lisent à la couleur de ses volutes
                opponent?.let(PotionSwirls::of)?.takeIf { it.isNotEmpty() }?.let { current.tape.add("=effets;$time;" + it.sorted().joinToString(" ")) }
            }
            current.tape.add(line(current, time, player, opponent, gestures()))
        } catch (e: RuntimeException) {
            // Mieux vaut perdre l'enregistrement que gêner le combat
            KiraLog.error("Enregistrement du duel arrêté", e)
            finish(null)
        }
    }

    private fun line(current: Recording, time: Long, player: EntityPlayer, opponent: EntityPlayer?, gestures: List<String>): String {
        val match = current.match
        if (match.hitsLanded > current.hitsLanded) current.events += "touche"
        if (match.hitsTaken > current.hitsTaken) current.events += "touché"
        current.hitsLanded = match.hitsLanded
        current.hitsTaken = match.hitsTaken

        val text = StringBuilder(LINE_LENGTH).append(time)
        text.body(player).cell(player.getAbsorptionAmount())
        text.append(';')
        for ((key, letter) in KEYS) if (Keys.isDown(key)) text.append(letter)
        text.append(';').append((gestures + reflexes()).joinToString(" "))
        text.append(';').append(Mouse.clicksPerSecond).append(';').append(Bot.serverDelayMs)
        if (opponent == null) repeat(OPPONENT_CELLS) { text.append(';') } else text.body(opponent).cell(opponent.getAbsorptionAmount())
        // Ce qu'un clic toucherait maintenant : l'adversaire, un bloc à portée de main, ou rien
        val aimed = mc.objectMouseOver
        text.append(';').append(if (opponent != null && aimed?.entityHit === opponent) "X" else if (aimed?.typeOfHit == BLOCK) "b" else "")
        text.append(';').append(place(player.fishEntity)).append(';').append(place(opponent?.fishEntity))
        val arrows = mc.theWorld.loadedEntityList.filterIsInstance<EntityArrow>().filter(IncomingArrow::isFlying)
        text.append(';').append(arrows.joinToString(" ") { (if (it.shootingEntity === player) "moi:" else "") + place(it) })
        text.append(';').append(current.events.joinToString(" "))
        current.events.clear()
        return text.toString()
    }

    /** Ce que tous les modes ont en commun. */
    private fun reflexes(): List<String> = listOfNotNull(
        "bloque".takeIf { Bot.isBlocking },
        "dos-tourné".takeIf { Aim.isFleeing },
        "cap-imposé".takeIf { Aim.heldYaw != null },
        "tour-complet".takeIf { Aim.courseWhileTurning != null },
        "élan".takeIf { Movement.isDashing },
        "réflexe-touches".takeIf { Keys.hasReflex },
        "fenêtre-inactive".takeIf { !mc.inGameHasFocus },
        "écran-ouvert".takeIf { mc.currentScreen != null }
    )

    /** Place, regard, vie, recul, état et objet en main. */
    private fun StringBuilder.body(player: EntityPlayer): StringBuilder {
        cell(player.posX).cell(player.posY).cell(player.posZ).cell(player.rotationYaw).cell(player.rotationPitch)
        cell(player.health).append(';').append(player.hurtTime).append(';')
        if (player.onGround) append('S')
        if (player.isCollidedHorizontally) append('M')
        if (player.isSprinting) append('C')
        if (player.isSneaking) append('A')
        if (player.isUsingItem) append('U')
        if (player.isSwingInProgress) append('B')
        if (player.isBurning) append('F')
        if (player.isInLava) append('L')
        if (player.isInWater) append('E')
        return append(';').append(nameOf(player.heldItem))
    }

    private fun StringBuilder.cell(value: Number): StringBuilder = append(';').append(short(value.toDouble()))

    /** Au centième : 12.5, et pas 12.500000476. */
    internal fun short(value: Double): String {
        val hundredths = Math.round(value * 100)
        return if (hundredths % 100 == 0L) (hundredths / 100).toString() else (hundredths / 100.0).toString()
    }

    private fun place(entity: Entity?): String =
        if (entity == null) "" else "${short(entity.posX)},${short(entity.posY)},${short(entity.posZ)}"

    /** Ce que montre la liste des joueurs, en millisecondes. Vide si le serveur ne le dit pas. */
    private fun ping(player: EntityPlayer?): String =
        player?.let { mc.netHandler?.getPlayerInfo(it.uniqueID)?.responseTime }?.toString().orEmpty()

    /** « item.swordDiamond » devient « swordDiamond ». */
    private fun nameOf(item: ItemStack?): String = item?.unlocalizedName?.substringAfter('.').orEmpty()

    private fun hotbar(player: EntityPlayer): String =
        (0 until HOTBAR).joinToString(" ") { slot ->
            player.inventory.getStackInSlot(slot)?.let { "${nameOf(it)}:${it.itemDamage}x${it.stackSize}" } ?: "-"
        } + " | " + player.activePotionEffects.joinToString(" ") { "${it.potionID}:${it.amplifier}:${it.duration / 20}" }

    /** Tout l'inventaire une fois pour toutes, avec le nom et les effets des potions : un objet mal compris se retrouve ainsi. */
    private fun items(player: EntityPlayer): String =
        (player.inventory.mainInventory.asList() + player.inventory.armorInventory).filterNotNull().joinToString(" | ") { stack ->
            val effects = (stack.item as? ItemPotion)?.getEffects(stack).orEmpty().joinToString("") { " ${it.potionID}:${it.amplifier}:${it.duration}" }
            "${nameOf(stack)}:${stack.itemDamage}x${stack.stackSize} « ${stack.displayName.replace(COLOR, "").replace(';', ',')} »$effects"
        }

    /**
     * Le terrain vu de dessus autour du joueur : d'abord le coin nord-ouest et la hauteur, puis une rangée par ligne
     * de blocs, du nord au sud. `.` sol, `#` obstacle d'un bloc, `H` mur, `L` lave, `E` eau, `F` feu, ` ` vide.
     */
    private fun terrain(player: EntityPlayer): String {
        val x0 = floor(player.posX).toInt() - RADIUS
        val z0 = floor(player.posZ).toInt() - RADIUS
        // En plein saut, le sol reste celui d'où le joueur est parti, à un bloc près
        val y = floor(player.posY + 0.01).toInt()
        val rows = (0..2 * RADIUS).joinToString("/") { dz ->
            String(CharArray(2 * RADIUS + 1) { dx -> symbol(x0 + dx, y, z0 + dz) })
        }
        return String.format(Locale.ROOT, "%d;%d;%d;%s", x0, y, z0, rows)
    }

    private fun symbol(x: Int, y: Int, z: Int): Char {
        val feet = block(x, y, z)
        return when {
            feet in LAVAS -> 'L'
            feet in WATERS -> 'E'
            feet == Blocks.fire -> 'F'
            feet.material.isSolid -> if (block(x, y + 1, z).material.isSolid) 'H' else '#'
            else -> (1..DEPTH).map { block(x, y - it, z) }.firstOrNull { it != Blocks.air }?.let { if (it in LAVAS) 'L' else if (it in WATERS) 'E' else '.' } ?: ' '
        }
    }

    private fun block(x: Int, y: Int, z: Int): Block = mc.theWorld.getBlockState(BlockPos(x, y, z)).block

    private const val HOTBAR = 9
    private const val RADIUS = 7
    private const val DEPTH = 4
    private const val TICKS_PER_SCENE = 20
    private const val OPPONENT_CELLS = 10

    /** Le serveur donne les objets juste avant le combat : une seconde de plus laisse arriver les derniers. */
    private const val ITEMS_TICK = 20
    private val COLOR = Regex("§.")
    private const val LINE_LENGTH = 256

    private const val COLUMNS = "ms;x;y;z;regard;hauteur;vie;recul;etat;objet;absorption;touches;gestes;cps;delai;" +
        "ax;ay;az;aregard;ahauteur;avie;arecul;aetat;aobjet;aabsorption;vise;hamecon;ahamecon;fleches;faits"

    /** Ce que le joueur écrit ou le serveur où il va n'aide pas à comprendre un combat. */
    private val PRIVATE = setOf("startMessage", "ggMessage")

    private val KEYS = listOf(
        Key.FORWARD to 'Z', Key.BACK to 'S', Key.LEFT to 'Q', Key.RIGHT to 'D', Key.JUMP to 'J',
        Key.SPRINT to 'C', Key.SNEAK to 'A', Key.USE to 'U', Key.ATTACK to 'B'
    )
    private val LAVAS by lazy { setOf<Block>(Blocks.lava, Blocks.flowing_lava) }
    private val WATERS by lazy { setOf<Block>(Blocks.water, Blocks.flowing_water) }
}
