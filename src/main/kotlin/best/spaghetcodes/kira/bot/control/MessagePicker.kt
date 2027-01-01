package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.utils.RandomUtils

/**
 * Choisit le message à envoyer. Le serveur refuse deux fois de suite le même, alors celui qui vient de partir
 * attend que d'autres soient passés. Les messages de début et de fin partagent la même mémoire.
 *
 * @property random un entier entre 0 et la valeur donnée, exclue
 */
class MessagePicker(private val random: (Int) -> Int = { RandomUtils.randomIntInRange(0, it - 1) }) {

    /** Du plus ancien au plus récent, sans doublon. */
    private val sent = mutableListOf<String>()

    /** Tire au sort parmi la moitié des [messages] envoyée il y a le plus longtemps. Null s'ils sont tous vides. */
    fun pick(messages: List<String>): String? {
        val choices = messages.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy(::key).sortedBy { sent.indexOf(key(it)) }
        if (choices.isEmpty()) return null
        val message = choices[random((choices.size + 1) / 2)]
        sent -= key(message)
        sent += key(message)
        return message
    }

    fun isSame(first: String, second: String) = key(first.trim()) == key(second.trim())

    /** Une majuscule ne suffit pas à rendre un message différent. */
    private fun key(message: String) = message.lowercase()
}
