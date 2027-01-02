package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.bot.player.Weapon
import net.minecraft.entity.player.EntityPlayer

/**
 * « Select hits » : ne garde que les clics qui servent. Un objet par partie.
 *
 * Un joueur touché est protégé une demi-seconde. Avant la fin de ce temps, frapper ne fait que freiner le bot, sauf dans
 * deux cas : un coup plus fort que le précédent passe quand même, et un bot projeté en arrière recule moins en frappant.
 *
 * @param protectionMs durée de la protection : presque rien en Combo, où tous les clics servent
 */
class HitSelect(private val delay: HitDelay, private val protectionMs: Long = PROTECTION_MS) {

    /** Force du dernier clic donné à un adversaire sans protection. */
    private var clickPower = 0.0

    /** Force du coup qui protège l'adversaire en ce moment. Zéro si c'est la canne ou une flèche. */
    private var takenPower = 0.0
    private var protectedUntil = 0L

    /**
     * @param power force du coup, selon [powerOf]
     * @param hurtTime ticks pendant lesquels le bot est encore rouge, de 10 à 0
     */
    fun isUseful(now: Long, power: Double, hurtTime: Int): Boolean =
        now >= protectedUntil || power > takenPower || hurtTime >= RECOILING

    /**
     * Le bot clique sur l'adversaire. Vrai si le coup passe à travers la protection : il blesse sans repousser, et le
     * serveur coupe la course du bot sans le lui dire.
     */
    fun onClick(now: Long, power: Double): Boolean {
        if (now >= protectedUntil) {
            clickPower = power
            return false
        }
        if (power <= takenPower) return false
        takenPower = power
        return true
    }

    /** Le serveur annonce que l'adversaire est blessé. [isMine] : par un coup du bot, et non par la canne ou une flèche. */
    fun onOpponentHurt(now: Long, isMine: Boolean) {
        takenPower = if (isMine) clickPower else 0.0
        // Un clic parti maintenant mettra autant de temps à arriver que le coup à être annoncé
        protectedUntil = now - delay.ms + protectionMs - EARLY_MS
    }

    companion object {
        const val PROTECTION_MS = 500L

        /** En Combo, l'adversaire n'est protégé que deux ticks. */
        const val COMBO_PROTECTION_MS = 0L

        /**
         * La protection dure parfois huit ticks au lieu de dix, et l'heure exacte n'est connue qu'à un tick près. Un clic trop
         * tôt est repris au tick suivant ; un clic trop tard laisse l'adversaire frapper le premier.
         */
        private const val EARLY_MS = 150L

        /** Le bot vient d'être touché, et recule encore vite. */
        private const val RECOILING = 5

        private const val BARE_POWER = 0.2
        private const val CRITICAL = 1.5

        /** Force d'un coup donné maintenant, comparée à un coup d'épée normal. */
        fun powerOf(player: EntityPlayer): Double {
            val weapon = if (Weapon.isWeapon(player.heldItem)) 1.0 else BARE_POWER
            return if (!player.onGround && player.motionY < 0) weapon * CRITICAL else weapon
        }
    }
}
