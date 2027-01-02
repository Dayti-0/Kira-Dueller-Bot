package best.spaghetcodes.kira.bot.bots

import best.spaghetcodes.kira.bot.features.Chase
import best.spaghetcodes.kira.bot.features.RodParams
import best.spaghetcodes.kira.bot.features.fixedRodTimings
import best.spaghetcodes.kira.bot.tuning.ParamValues
import best.spaghetcodes.kira.bot.tuning.paramSpace

/**
 * Réglages communs aux deux façons de jouer Classic, à part ceux de la canne ([RodParams]).
 * Distances en blocs, durées en millisecondes.
 */
class ClassicParams(v: ParamValues) {

    // Arc
    val bowMinUseDist by v.float
    val bowCancelCloseDist by v.float
    val openVolleyMax by v.int
    val openSpacing = v.ints("openSpacingMin", "openSpacingMax")
    val openShotMinDist by v.float
    val reactiveCdMs by v.int

    companion object {

        /**
         * Temps sans contact avant de poursuivre un adversaire qui fait face, avec ou sans canne. En Classic, il recule pour mieux
         * revenir : le poursuivre dès la première seconde fait perdre trois duels simulés sur cent. Contre celui qui refuse vraiment
         * le contact, attendre ne coûte rien, et celui qui s'enfuit est poursuivi aussi vite que dans les autres modes.
         */
        private const val CHASE_AFTER_MS = 6000L

        fun chase() = Chase(rodPatienceMs = CHASE_AFTER_MS, patienceMs = CHASE_AFTER_MS)

        val CLASSIC = paramSpace("classic_tuner.json") {
            param("openSpacingMin", 500, 800, 10, 650)
            param("openSpacingMax", 700, 1100, 10, 900)
            param("openShotMinDist", 7, 11, 0.1, 9)
            param("bowCancelCloseDist", 6, 10, 0.1, 8)
            param("bowMinUseDist", 7, 12, 0.1, 9)
            param("stillFrameThreshold", 0.006, 0.02, 0.0005, 0.0125)
            param("stillFramesNeeded", 4, 16, 1, 10)
            param("bowSlowThreshold", 0.03, 0.09, 0.001, 0.06)
            param("bowSlowFramesNeeded", 1, 6, 1, 3)
            param("reactiveCdMs", 500, 900, 10, 650)
            param("rodCdCloseMsBase", 260, 360, 10, 300)
            param("rodCdBiasMax", 1.1, 1.5, 0.01, 1.25)
            param("rodBanMeleeDist", 4, 5, 0.05, 4.5)
            param("rodMainMax", 5, 8, 0.05, 6.8)
            param("rodInterceptMin", 4.5, 6.5, 0.05, 5.8)
            param("rodInterceptMax", 6, 8, 0.05, 7.2)
            param("rodMaxRangeHard", 6, 8, 0.05, 7.2)
            param("rodMidInstantMin", 4.5, 6.5, 0.05, 5.5)
            param("rodMidInstantMax", 6, 8, 0.05, 7)
            param("farThreshold", 9, 13, 0.1, 11)

            fixed("openVolleyMax", 2)
            fixedRodTimings()
        }

        val CLASSIC_V2 = paramSpace("classicv2_tuner.json") {
            param("bowCancelCloseDist", 6, 8, 0.1, 6.8)
            param("bowMinUseDist", 7, 10, 0.1, 8.9)
            param("openSpacingMin", 650, 850, 10, 750)
            param("openSpacingMax", 850, 920, 10, 900)
            param("openShotMinDist", 9.5, 11, 0.1, 10.1)
            param("reactiveCdMs", 550, 700, 10, 610)
            param("stillFrameThreshold", 0.015, 0.022, 0.0005, 0.0195)
            param("stillFramesNeeded", 6, 16, 1, 10)
            param("bowSlowThreshold", 0.04, 0.07, 0.002, 0.05)
            param("bowSlowFramesNeeded", 2, 6, 1, 2)
            param("rodCdCloseMsBase", 320, 400, 10, 340)
            param("rodCdBiasMax", 1.05, 1.5, 0.01, 1.25)
            param("rodBanMeleeDist", 4.2, 5, 0.05, 4.85)
            param("rodMainMax", 6, 7, 0.05, 6.5)
            param("rodInterceptMin", 4.8, 6.4, 0.05, 5.8)
            param("rodInterceptMax", 6.2, 8.2, 0.05, 7.2)
            param("rodMaxRangeHard", 6.5, 8, 0.05, 7.2)
            param("rodMidInstantMin", 4.8, 6.2, 0.05, 5.5)
            param("rodMidInstantMax", 6.2, 7.6, 0.05, 7)
            param("farThreshold", 9, 14, 0.1, 11)
            param("reentryRodGraceMs", 200, 500, 10, 300)
            param("rodAntiSpamMidPassiveMin", 400, 640, 10, 420)
            param("rodAntiSpamMidPassiveMax", 520, 820, 10, 680)
            param("rodAntiSpamFarPassiveMin", 400, 640, 10, 520)
            param("rodAntiSpamFarPassiveMax", 540, 860, 10, 700)
            param("rodAntiSpamMidActiveMin", 280, 480, 10, 380)
            param("rodAntiSpamMidActiveMax", 400, 640, 10, 430)
            param("rodAntiSpamFarActiveMin", 320, 520, 10, 400)
            param("rodAntiSpamFarActiveMax", 420, 700, 10, 560)
            param("antiJumpZoneDist", 8, 8.4, 0.05, 8.15)
            param("startupJumpDelayMs", 255, 270, 5, 260)
            param("continuousJumpMinIntervalMs", 180, 210, 5, 190)

            fixed("openVolleyMax", 1)
        }
    }
}
