package best.spaghetcodes.kira.gametest

import best.spaghetcodes.kira.core.mc
import io.netty.channel.ChannelDuplexHandler
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelPromise
import java.util.concurrent.TimeUnit

/**
 * Le retard d'une vraie connexion, entre le jeu et son serveur intégré : chaque paquet attend [delayMs], à l'aller comme
 * au retour, et aucun n'en double un autre.
 */
object Lag {

    private const val NAME = "kira-essai-retard"

    @Volatile private var delayMs = 0L

    /** Retarde les paquets de [oneWayMs] dans chaque sens, ou plus du tout avec 0. */
    fun set(oneWayMs: Long) {
        val pipeline = checkNotNull(mc.netHandler).networkManager.channel().pipeline()
        if (pipeline.get(NAME) == null) pipeline.addBefore("packet_handler", NAME, Handler())
        delayMs = oneWayMs
    }

    /** Netty appelle tout ceci depuis un seul thread, celui de la connexion. */
    private class Handler : ChannelDuplexHandler() {

        private val inbound = Lane()
        private val outbound = Lane()

        override fun channelRead(ctx: ChannelHandlerContext, msg: Any) = inbound.pass(ctx) { ctx.fireChannelRead(msg) }

        override fun write(ctx: ChannelHandlerContext, msg: Any, promise: ChannelPromise) = outbound.pass(ctx) { ctx.writeAndFlush(msg, promise) }
    }

    /** Un sens de la connexion. Un paquet part à l'heure dite, mais jamais avant celui qui le précède. */
    private class Lane {

        private var waiting = 0
        private var lastAt = 0L

        fun pass(ctx: ChannelHandlerContext, send: () -> Unit) {
            val delay = delayMs
            if (delay == 0L && waiting == 0) return send()
            val now = System.nanoTime()
            lastAt = maxOf(now + TimeUnit.MILLISECONDS.toNanos(delay), if (waiting > 0) lastAt else now)
            waiting++
            ctx.executor().schedule({
                waiting--
                send()
            }, lastAt - now, TimeUnit.NANOSECONDS)
        }
    }
}
