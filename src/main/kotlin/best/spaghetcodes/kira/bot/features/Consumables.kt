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
 *
 * Une tête en or se mange d'un clic : l'épée revient aussitôt, sans attendre la réponse du serveur. À l'appelant de
 * recommencer plus tard si la vie n'est pas remontée.
 */
suspend fun ScriptScope.consume(select: () -> Boolean): Boolean {
    Mouse.stopClicking()
    var isDone = false
    for (attempt in 1..2) {
        Mouse.releaseRight()
        if (!select()) break
        if (isEatenAtOnce()) {
            bite()
            isDone = true
            break
        }
        pause(80..130)
        // Autre chose a pu prendre sa place : tenu sur l'épée, le clic la garderait levée au lieu de manger
        if (!select()) break
        val stack = HeldStack.read()
        // Lu avant de manger : le serveur peut finir le repas un rien plus tôt que le jeu
        val effects = effectTimes()
        val food = foodLevel()
        val startedAt = Clock.now()
        Mouse.rightClick(HOLD_MS)
        if (waitUntil(START_TIMEOUT_MS) { isUsingItem() || stack.isConsumed() }) {
            // Bouton toujours enfoncé, le jeu entame aussitôt la suivante : c'est le compte qui dit que c'est fini
            var lastUseAt = Clock.now()
            waitUntil(HOLD_MS) {
                if (isUsingItem()) lastUseAt = Clock.now()
                // Le jeu lâche l'objet dès que le serveur renvoie l'inventaire, alors que le serveur, lui, continue le repas
                stack.isConsumed() || Clock.now() - lastUseAt >= MAX_BREAK_MS || Inventory.takenBackAt >= startedAt
            }
            // Le geste a pu être coupé avant la fin : seul un objet en moins prouve qu'il a servi
            isDone = stack.isConsumed()
            if (isDone) {
                // C'était la dernière : plus rien à mâcher, et le bot repartirait à pleine vitesse
                if (mc.thePlayer?.heldItem == null) Movement.clearAll()
                // Sans effet, le serveur a gardé la pomme : le bot devra recommencer
                isDone = waitUntil(EFFECT_TIMEOUT_MS) { hadEffect(effects, food) }
                break
            }
            if (Inventory.takenBackAt < startedAt) break
        }
    }
    Mouse.releaseRight()
    Inventory.select("sword")
    return isDone
}

/**
 * Un clic, et l'épée. Attendre la réponse du serveur, la tête en main, laissait le bot désarmé pendant 0,4 s, le plus
 * souvent au contact.
 */
private suspend fun ScriptScope.bite() {
    Mouse.rightClick(RandomUtils.randomIntInRange(70, 95))
    yield(BITE_MS)
}

private fun isEatenAtOnce(): Boolean = mc.thePlayer?.heldItem?.maxItemUseDuration == 0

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
 * Le jeu compte le repas fini de lui-même, 32 ticks après le clic. Le serveur compte les siens depuis qu'il a reçu ce
 * clic : arrivé en retard, quand la connexion ralentit, il finit plus tard que le jeu. Relâcher le bouton ou changer
 * d'objet d'ici là annulait le repas, une pomme sur quinze dans les duels enregistrés. Le bouton reste donc tenu
 * jusqu'à l'effet, comme chez un joueur : le jeu entame la suivante, que le relâchement arrête sans la perdre. Cela
 * coûte un aller-retour ; au-delà, l'effet ne viendra plus.
 */
private const val EFFECT_TIMEOUT_MS = 700

/** Bouton tenu, le jeu reprend l'objet en quatre ticks : au-delà, le repas est vraiment coupé. */
private const val MAX_BREAK_MS = 250

/** Le clic part au tick d'après, et l'épée au suivant. */
private const val BITE_MS = 100L
