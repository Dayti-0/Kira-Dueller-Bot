package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.bot.ScriptScope
import best.spaghetcodes.kira.bot.pause
import best.spaghetcodes.kira.bot.player.Aim
import best.spaghetcodes.kira.bot.player.Inventory
import best.spaghetcodes.kira.bot.player.Mouse
import best.spaghetcodes.kira.bot.player.Movement
import best.spaghetcodes.kira.bot.waitUntil
import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import best.spaghetcodes.kira.utils.RandomUtils
import net.minecraft.item.Item
import net.minecraft.item.ItemPotion
import net.minecraft.item.ItemStack
import net.minecraft.potion.Potion
import net.minecraft.potion.PotionEffect

/** Potions reconnues à leurs effets : leur nom et leur numéro changent d'un kit à l'autre. */
object Potions {

    /**
     * Case d'une potion qui a l'un de ces [effects], ou -1. [splash] : à jeter ou à boire, peu importe si null.
     * [slots] : la barre, ou une autre partie de l'inventaire.
     */
    fun find(vararg effects: Potion, splash: Boolean? = null, slots: IntRange = Inventory.HOTBAR, accepts: (ItemStack) -> Boolean = { true }): Int = Inventory.find(slots) { stack ->
        (splash == null || ItemPotion.isSplash(stack.itemDamage) == splash) && hasOne(stack, effects) && accepts(stack)
    }

    /** Nombre de potions de [slots] qui ont l'un de ces [effects]. */
    fun count(slots: IntRange, vararg effects: Potion, accepts: (ItemStack) -> Boolean = { true }): Int = Inventory.count(slots) { hasOne(it, effects) && accepts(it) }

    /** Une potion peut mêler le bon et le mauvais. Celle qui donne de la force et ralentit se garde, et ne se jette jamais sur l'adversaire. */
    private fun hasOne(stack: ItemStack, wanted: Array<out Potion>): Boolean {
        val effects = effectsOf(stack)
        fun has(potion: Potion) = effects.any { it.potionID == potion.id }
        return wanted.any(::has) && if (Potion.harm in wanted) HELPFUL.none(::has) else !has(Potion.harm)
    }

    private fun effectsOf(stack: ItemStack): List<PotionEffect> =
        (stack.item as? ItemPotion)?.getEffects(stack).orEmpty()

    private val HELPFUL = arrayOf(Potion.damageBoost, Potion.moveSpeed, Potion.regeneration, Potion.resistance, Potion.heal)
}

/** Jette dans la direction du regard la potion que [select] met en main, puis reprend l'épée. */
suspend fun ScriptScope.throwPotion(select: () -> Boolean): Boolean {
    Mouse.stopClicking()
    Mouse.releaseRight()
    if (!select()) return false
    pause(150..300)
    select()
    Mouse.rightClick(RandomUtils.randomIntInRange(80, 120))
    pause(160..240)
    Inventory.select("sword")
    return true
}

/**
 * Jette à ses pieds la potion que [select] met en main. Si l'adversaire est à moins de
 * [safeDistance] blocs, s'en éloigne d'abord, [retreatMaxMs] millisecondes au plus.
 */
suspend fun ScriptScope.splashAtFeet(
    safeDistance: Float, retreatMaxMs: Int, distance: () -> Float, select: () -> Boolean
): Boolean {
    Movement.stopJumping()
    if (distance() < safeDistance) {
        Aim.isFleeing = true
        Movement.startForward()
        waitUntil(retreatMaxMs) { distance() >= safeDistance }
        Aim.isFleeing = false
    }
    Movement.stopForward()
    waitUntil(420) { mc.thePlayer?.onGround == true }
    lookDown(70..80)
    val isThrown = throwPotion(select)
    Aim.heldPitch = null
    Movement.startForward()
    return isThrown
}

/** Baisse tout de suite la tête, et la garde baissée jusqu'à ce que [Aim.heldPitch] soit rendu. */
fun lookDown(pitch: IntRange) {
    val angle = RandomUtils.randomIntInRange(pitch).toFloat()
    Aim.heldPitch = angle
    mc.thePlayer?.rotationPitch = angle
}

/** Le serveur annonce l'effet un aller-retour après le repas : d'ici là, le bot croirait devoir recommencer. */
const val EFFECT_DELAY_MS = 600L

/**
 * Mange ou boit jusqu'au bout ce que [select] met en main, puis reprend l'épée.
 * Recommence une fois si le serveur n'a pas pris le clic, ou si un autre objet est passé en main. Renvoie faux si rien n'a été consommé.
 */
suspend fun ScriptScope.consume(select: () -> Boolean): Boolean {
    Mouse.stopClicking()
    var isDone = false
    for (attempt in 1..2) {
        Mouse.releaseRight()
        if (!select()) break
        pause(80..130)
        // Autre chose a pu prendre sa place : tenu sur l'épée, le clic la garderait levée au lieu de manger
        if (!select()) break
        val stack = HeldStack.read()
        // Lu avant de manger : le serveur peut finir le repas un rien plus tôt que le jeu
        val effects = effectTimes()
        val food = foodLevel()
        // Une tête en or se mange d'un clic : le tenir plus longtemps en mangerait une deuxième
        val isInstant = mc.thePlayer?.heldItem?.maxItemUseDuration == 0
        val startedAt = Clock.now()
        Mouse.rightClick(if (isInstant) CLICK_MS else HOLD_MS)
        if (waitUntil(if (isInstant) ANSWER_TIMEOUT_MS else START_TIMEOUT_MS) { isUsingItem() || stack.isConsumed() }) {
            // Bouton toujours enfoncé, le jeu entame aussitôt la suivante : c'est le compte qui dit que c'est fini
            var lastUseAt = Clock.now()
            waitUntil(HOLD_MS) {
                if (isUsingItem()) lastUseAt = Clock.now()
                // Le jeu lâche l'objet dès que le serveur renvoie l'inventaire, alors que le serveur, lui, continue le repas
                stack.isConsumed() || Clock.now() - lastUseAt >= MAX_BREAK_MS || Inventory.takenBackAt >= startedAt
            }
            // Le geste a pu être coupé avant la fin : seul un objet en moins prouve qu'il a servi
            isDone = stack.isConsumed()
            if (isDone && !isInstant) {
                Mouse.releaseRight()
                // Sans effet, le serveur a gardé la pomme : le bot devra recommencer
                isDone = waitUntil(EFFECT_TIMEOUT_MS) { hadEffect(effects, food) }
                break
            }
            if (isDone || Inventory.takenBackAt < startedAt) break
        }
    }
    Mouse.releaseRight()
    Inventory.select("sword")
    return isDone
}

/** Le serveur a compté le repas : un effet s'ajoute ou repart du début, ou bien la faim remonte. */
private fun hadEffect(effects: Map<Int, Int>, food: Int): Boolean =
    foodLevel() > food || effectTimes().any { (id, left) -> left > (effects[id] ?: 0) }

private fun foodLevel(): Int = mc.thePlayer?.foodStats?.foodLevel ?: 0

/** Temps qu'il reste à chaque effet du bot, en ticks. */
private fun effectTimes(): Map<Int, Int> = mc.thePlayer?.activePotionEffects.orEmpty().associate { it.potionID to it.duration }

private fun isUsingItem(): Boolean = mc.thePlayer?.isUsingItem == true

/** Ce que le bot avait en main avant de manger ou de boire. */
private class HeldStack(private val slot: Int, private val item: Item?, private val count: Int) {

    /** Une potion bue laisse une fiole vide : la case garde un objet, mais ce n'est plus le même. */
    fun isConsumed(): Boolean {
        val stack = mc.thePlayer?.inventory?.getStackInSlot(slot)
        return stack == null || stack.item !== item || stack.stackSize < count
    }

    companion object {
        fun read(): HeldStack {
            val inventory = mc.thePlayer?.inventory
            val stack = inventory?.getCurrentItem()
            return HeldStack(inventory?.currentItem ?: 0, stack?.item, stack?.stackSize ?: 0)
        }
    }
}

/** Manger ou boire prend 1,6 s : la marge couvre la latence. */
private const val HOLD_MS = 2600
private const val START_TIMEOUT_MS = 300

/**
 * Le jeu compte le repas fini de lui-même, au moment où le serveur le finit aussi. Reprendre l'épée dans la foulée
 * l'annulait une fois sur vingt, et presque toujours quand la connexion ralentit : le changement d'objet arrivait un
 * rien trop tôt. Garder l'objet en main jusqu'à l'effet coûte un aller-retour ; au-delà, l'effet ne viendra plus.
 */
private const val EFFECT_TIMEOUT_MS = 700

/** Bouton tenu, le jeu reprend l'objet en quatre ticks : au-delà, le repas est vraiment coupé. */
private const val MAX_BREAK_MS = 250

/** Assez pour ne pas se perdre entre deux ticks, trop peu pour que le jeu clique deux fois. */
private const val CLICK_MS = 120

/** Le serveur seul sait que la tête est mangée : le temps d'un aller-retour. */
private const val ANSWER_TIMEOUT_MS = 700
