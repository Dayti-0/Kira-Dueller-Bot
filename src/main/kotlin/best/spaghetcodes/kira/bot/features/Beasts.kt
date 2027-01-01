package best.spaghetcodes.kira.bot.features

import best.spaghetcodes.kira.core.mc
import best.spaghetcodes.kira.utils.Clock
import net.minecraft.entity.Entity
import net.minecraft.entity.EntityLiving
import net.minecraft.entity.item.EntityTNTPrimed
import net.minecraft.entity.monster.EntityCreeper
import net.minecraft.entity.monster.EntitySlime
import net.minecraft.entity.player.EntityPlayer
import kotlin.math.hypot

/**
 * Les monstres de l'adversaire que le bot a intérêt à semer : ceux qui explosent, et ceux qui sautillent lentement.
 *
 * Les loups et les araignées rattrapent le bot, les blazes et les squelettes tirent de loin : contre eux, courir ne ferait
 * que perdre du temps, mieux vaut vite battre leur maître.
 */
class Beasts {

    private val mine = HashSet<Int>()
    private val seen = HashSet<Int>()
    private var hatchedAt = 0L

    /** À appeler quand le bot pose un œuf : le prochain monstre qui apparaît à côté de lui est le sien. */
    fun onHatch() {
        hatchedAt = Clock.now()
    }

    /**
     * Ceux qui s'en prennent au bot, et la TNT allumée. À appeler à chaque passage. [isBlastProof] : le kit protège des
     * explosions, le bot peut rester à côté.
     */
    fun hostile(player: EntityPlayer, isBlastProof: Boolean = false): List<Entity> {
        val all = mc.theWorld.loadedEntityList.filterIsInstance<EntityLiving>().filter { it.isEntityAlive && (it is EntityCreeper || it is EntitySlime) }
        for (beast in all) {
            if (!seen.add(beast.entityId)) continue
            val isNear = hypot(beast.posX - player.posX, beast.posZ - player.posZ) <= HATCH_REACH
            if (isNear && Clock.now() - hatchedAt <= HATCH_MS) mine += beast.entityId
        }
        // Un creeper blesse tout le monde en explosant, même celui qui l'a posé
        val beasts = all.filter { if (it is EntityCreeper) !isBlastProof else it.entityId !in mine }
        return if (isBlastProof) beasts else beasts + mc.theWorld.loadedEntityList.filterIsInstance<EntityTNTPrimed>()
    }

    fun isTntNear(player: EntityPlayer): Boolean =
        mc.theWorld.loadedEntityList.any { it is EntityTNTPrimed && hypot(it.posX - player.posX, it.posZ - player.posZ) <= HATCH_REACH + 1 }

    companion object {
        /** Un creeper explose à trois blocs, et blesse jusqu'à six. */
        fun reachOf(beast: Entity): Double = if (beast is EntityCreeper || beast is EntityTNTPrimed) 5.0 else 2.5

        /** Un creeper qui siffle explose dans une seconde et demie, une TNT allumée dans quatre secondes au plus. */
        fun isHissing(beast: Entity): Boolean = beast is EntityTNTPrimed || beast is EntityCreeper && beast.creeperState > 0

        private const val HATCH_REACH = 5.0
        private const val HATCH_MS = 1200L
    }
}
