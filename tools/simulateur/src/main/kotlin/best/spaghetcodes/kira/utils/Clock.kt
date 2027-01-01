package best.spaghetcodes.kira.utils

/** L'heure du duel simulé : elle n'avance que quand le simulateur le veut. */
object Clock {
    /** Le 1er janvier 2027. Une heure réaliste, car certains délais partent de zéro. */
    const val ORIGIN = 1_798_761_600_000L

    private var nanos = 0L

    fun now(): Long = ORIGIN + nanos / 1_000_000
    fun nanos(): Long = nanos

    fun set(ms: Double) {
        nanos = (ms * 1_000_000).toLong()
    }
}
