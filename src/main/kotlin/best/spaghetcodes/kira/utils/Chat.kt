package best.spaghetcodes.kira.utils

import best.spaghetcodes.kira.core.mc
import net.minecraft.util.ChatComponentText
import net.minecraft.util.EnumChatFormatting

object Chat {

    private val PREFIX = "${EnumChatFormatting.DARK_GRAY}[${EnumChatFormatting.RED}Kira${EnumChatFormatting.DARK_GRAY}] "

    /** Envoie un message ou une commande au serveur, comme si le joueur l'avait tapé. */
    fun send(message: String) {
        mc.thePlayer?.sendChatMessage(message)
    }

    /**
     * Répond à ce que le joueur vient de demander, avec un texte du fichier de langue. Lui seul le voit.
     *
     * Le bot n'écrit jamais ici de lui-même : sa ligne couperait en deux le texte du serveur, comme le récapitulatif
     * d'un duel. Ce qu'il fait se lit dans l'affichage en jeu.
     */
    fun reply(key: String, vararg args: Any) = show(EnumChatFormatting.GRAY, tr(key, *args))

    fun warn(key: String, vararg args: Any) = show(EnumChatFormatting.YELLOW, tr(key, *args))

    private fun show(color: EnumChatFormatting, text: String) {
        mc.thePlayer?.addChatMessage(ChatComponentText("$PREFIX$color$text"))
    }
}
