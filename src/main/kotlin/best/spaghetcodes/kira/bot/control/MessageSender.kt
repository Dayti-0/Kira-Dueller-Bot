package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.utils.Task
import best.spaghetcodes.kira.utils.TaskQueue

/**
 * Envoie les messages de début et de fin. Si le serveur refuse celui qui vient de partir parce qu'il l'a déjà vu, un
 * autre de la même liste le remplace, jusqu'à ce qu'il n'en reste plus.
 *
 * [MessagePicker] évite déjà les répétitions, mais il ne sait pas ce qui a été écrit avant le lancement du jeu, ni ce
 * que le joueur tape lui-même.
 */
class MessageSender(
    private val tasks: TaskQueue,
    private val clock: () -> Long,
    private val picker: MessagePicker = MessagePicker(),
    private val send: (String) -> Unit
) {
    /** Ceux qui peuvent encore remplacer le message parti. */
    private var others: List<String> = emptyList()

    /** Null tant que rien n'est parti, ou si la réponse du serveur est déjà connue. */
    private var sentAt: Long? = null
    private var retry: Task? = null

    /** Envoie l'un des [messages] dans [delayMs] millisecondes. */
    fun say(messages: List<String>, delayMs: Int) {
        forget()
        others = messages
        sendNext(delayMs)
    }

    /** Le serveur refuse un message. Un refus tardif concerne ce que le joueur a tapé. */
    fun onRefused() {
        val age = clock() - (sentAt ?: return)
        sentAt = null
        if (age <= ANSWER_MS) retry = sendNext(RETRY_MS)
    }

    /** Le joueur a changé de salle : un remplaçant arriverait chez quelqu'un d'autre. */
    fun forget() {
        retry?.cancel()
        retry = null
        sentAt = null
    }

    private fun sendNext(delayMs: Int): Task? {
        val message = picker.pick(others) ?: return null
        others = others.filterNot { picker.isSame(it, message) }
        return tasks.after(delayMs) {
            sentAt = clock()
            send(message)
        }
    }

    companion object {
        /** Le serveur répond en un aller-retour. */
        const val ANSWER_MS = 2_000L

        /** Court : après un duel, le bot peut repartir aussitôt dans une autre salle. */
        const val RETRY_MS = 250
    }
}
