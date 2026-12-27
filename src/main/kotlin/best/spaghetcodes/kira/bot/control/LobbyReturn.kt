package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.bot.chat.ChatEvent
import best.spaghetcodes.kira.utils.Task
import best.spaghetcodes.kira.utils.TaskQueue

/**
 * Ramène au lobby le joueur qui arrête le bot dans une salle de duel. Sinon, la partie demandée par le bot commencerait
 * quand même, et il faudrait taper /hub à temps.
 *
 * Le bot peut aussi être arrêté juste après avoir demandé une partie : le serveur envoie alors le joueur dans une salle
 * un peu plus tard, et il faut en repartir dès l'arrivée. Une fois le combat commencé, le joueur y reste.
 */
class LobbyReturn(private val tasks: TaskQueue, private val clock: () -> Long, private val sendCommand: () -> Unit) {

    /** Le prochain essai. Il n'y en a un que tant que le joueur est dans une salle à quitter. */
    private var retry: Task? = null
    private var triesLeft = 0

    /** Jusqu'à quand le joueur peut encore arriver dans la salle demandée. */
    private var arrivalUntil = 0L

    /**
     * Le joueur vient d'arrêter le bot, et aucun combat n'est en cours.
     *
     * @param isInRoom il est dans une salle, avant ou après un combat
     * @param isRoomAsked le bot avait demandé une partie, et le serveur n'a pas encore répondu
     */
    fun start(isInRoom: Boolean, isRoomAsked: Boolean) {
        cancel()
        if (isRoomAsked) arrivalUntil = clock() + ARRIVAL_MS
        if (isInRoom) leave()
    }

    fun cancel() {
        stopTrying()
        arrivalUntil = 0L
    }

    fun onChat(line: ChatEvent) {
        when (line) {
            is ChatEvent.Joined -> if (retry == null && clock() < arrivalUntil) {
                arrivalUntil = 0L
                leave()
            }
            // Hypixel veut parfois que la commande soit répétée
            is ChatEvent.LobbyNeedsConfirmation -> if (retry != null) tryAgain(CONFIRMATION_MS)
            is ChatEvent.MatchStarted -> cancel()
            else -> {}
        }
    }

    /** Le joueur a quitté la salle. La partie demandée ne peut plus que s'ouvrir dans l'instant. */
    fun onWorldChange() {
        stopTrying()
        arrivalUntil = minOf(arrivalUntil, clock() + JOINED_MESSAGE_MS)
    }

    private fun leave() {
        triesLeft = MAX_TRIES
        send()
    }

    private fun send() {
        triesLeft--
        sendCommand()
        tryAgain(RETRY_MS)
    }

    private fun tryAgain(delayMs: Long) {
        retry?.cancel()
        retry = tasks.after(delayMs) { if (triesLeft > 0) send() else stopTrying() }
    }

    private fun stopTrying() {
        retry?.cancel()
        retry = null
    }

    companion object {
        /** Le serveur met rarement plus d'une seconde à répondre. */
        const val ARRIVAL_MS = 10_000L

        /** « … a rejoint (1/2) ! » arrive juste après le changement de monde. */
        const val JOINED_MESSAGE_MS = 3_000L

        const val RETRY_MS = 2_000L
        const val CONFIRMATION_MS = 200L
        const val MAX_TRIES = 3
    }
}
