package best.spaghetcodes.kira.events

import net.minecraft.client.entity.EntityPlayerSP

/** Le simulateur appelle directement [hurt] quand le paquet « entité blessée » arrive. */
class PacketBridge(private val onHurt: (entityId: Int) -> Unit, private val onTitle: (text: String) -> Unit) {
    fun attach(player: EntityPlayerSP) { current = this }

    companion object {
        private var current: PacketBridge? = null
        fun hurt(entityId: Int) { current?.onHurt?.invoke(entityId) }
    }
}
