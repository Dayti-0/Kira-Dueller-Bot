package best.spaghetcodes.kira.bot.bots

/** Marge pendant la chute du flacon et le délai du serveur. Vitesses en blocs par tick. */
internal object SplashWindow {
    fun safe(distance: Float, minimum: Float, closing: Double, hurtTime: Int): Boolean =
        hurtTime == 0 && distance >= minimum && distance - closing.coerceAtLeast(0.0) * 6 >= 4.5

    fun ready(onGround: Boolean, speed: Double, pitch: Float): Boolean =
        onGround && speed < 0.1 && pitch >= 87f
}

/** Une seule tentative lointaine entre deux contacts. Les dernières flèches servent à interrompre un soin. */
internal class OpShots {
    private var lastShot: Long? = null
    private var spentAtRange = false

    fun observe(distance: Float) {
        if (distance <= 5f) spentAtRange = false
    }

    fun canShoot(now: Long, arrows: Int, distance: Float, healing: Boolean, exposed: Boolean): Boolean {
        if (arrows <= 0 || lastShot?.let { now - it < 3500 } == true) return false
        if (healing && distance in 9f..20f) return true
        return arrows > 3 && !spentAtRange && exposed && distance in 12f..27f
    }

    fun fired(now: Long) {
        lastShot = now
        spentAtRange = true
    }
}
