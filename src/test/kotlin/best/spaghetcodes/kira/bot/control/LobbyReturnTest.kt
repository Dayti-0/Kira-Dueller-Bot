package best.spaghetcodes.kira.bot.control

import best.spaghetcodes.kira.bot.chat.ChatEvent
import best.spaghetcodes.kira.utils.TaskQueue
import kotlin.test.Test
import kotlin.test.assertEquals

class LobbyReturnTest {

    private var now = 0L
    private val tasks = TaskQueue({ now }) { throw it }
    private var commands = 0
    private val lobbyReturn = LobbyReturn(tasks, { now }) { commands++ }

    private fun letPass(ms: Long) {
        val end = now + ms
        while (now < end) {
            now += 10
            tasks.runDue()
        }
    }

    /** Le joueur change de salle : le monde d'abord, puis la ligne du chat. */
    private fun arriveInRoom() {
        lobbyReturn.onWorldChange()
        letPass(500)
        lobbyReturn.onChat(ChatEvent.Joined("Nixou", 1, 2))
    }

    @Test
    fun `the player leaves the room at once, and only once`() {
        lobbyReturn.start(isInRoom = true, isRoomAsked = false)
        assertEquals(1, commands)
        letPass(700)
        lobbyReturn.onWorldChange()
        letPass(20_000)
        assertEquals(1, commands)
    }

    @Test
    fun `nothing is sent from the lobby`() {
        lobbyReturn.start(isInRoom = false, isRoomAsked = false)
        letPass(20_000)
        assertEquals(0, commands)
    }

    @Test
    fun `a room asked just before is left on arrival`() {
        lobbyReturn.start(isInRoom = false, isRoomAsked = true)
        letPass(1_500)
        assertEquals(0, commands)
        arriveInRoom()
        assertEquals(1, commands)
    }

    @Test
    fun `the next room is left too when the bot had already asked for it`() {
        lobbyReturn.start(isInRoom = true, isRoomAsked = true)
        assertEquals(1, commands)
        letPass(300)
        arriveInRoom()
        assertEquals(2, commands)
    }

    @Test
    fun `a game joined by hand afterwards is left alone`() {
        lobbyReturn.start(isInRoom = true, isRoomAsked = false)
        lobbyReturn.onWorldChange()
        letPass(1_000)
        arriveInRoom()
        assertEquals(1, commands)

        // La partie demandée ne s'est jamais ouverte
        lobbyReturn.start(isInRoom = false, isRoomAsked = true)
        letPass(LobbyReturn.ARRIVAL_MS)
        arriveInRoom()
        assertEquals(1, commands)

        // Le lobby a répondu avant elle
        lobbyReturn.start(isInRoom = true, isRoomAsked = true)
        lobbyReturn.onWorldChange()
        letPass(LobbyReturn.JOINED_MESSAGE_MS)
        arriveInRoom()
        assertEquals(2, commands)
    }

    @Test
    fun `the command is repeated when Hypixel asks to, or does not answer`() {
        lobbyReturn.start(isInRoom = true, isRoomAsked = false)
        lobbyReturn.onChat(ChatEvent.LobbyNeedsConfirmation)
        letPass(LobbyReturn.CONFIRMATION_MS)
        assertEquals(2, commands)

        letPass(LobbyReturn.RETRY_MS)
        assertEquals(LobbyReturn.MAX_TRIES, commands)
        letPass(20_000)
        lobbyReturn.onChat(ChatEvent.LobbyNeedsConfirmation)
        letPass(20_000)
        assertEquals(LobbyReturn.MAX_TRIES, commands)
    }

    @Test
    fun `a duel that has begun is not left, nor a room when the bot starts again`() {
        for (end in listOf({ lobbyReturn.onChat(ChatEvent.MatchStarted("Rival")) }, { lobbyReturn.cancel() })) {
            commands = 0
            lobbyReturn.start(isInRoom = true, isRoomAsked = true)
            end()
            lobbyReturn.onChat(ChatEvent.LobbyNeedsConfirmation)
            letPass(1_000)
            arriveInRoom()
            assertEquals(1, commands)
        }
    }
}
