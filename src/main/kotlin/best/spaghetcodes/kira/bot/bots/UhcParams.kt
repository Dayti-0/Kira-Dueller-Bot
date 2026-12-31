package best.spaghetcodes.kira.bot.bots

import best.spaghetcodes.kira.bot.features.fixedRodTimings
import best.spaghetcodes.kira.bot.tuning.ParamValues
import best.spaghetcodes.kira.bot.tuning.paramSpace

/** Réglages propres au mode UHC, à part ceux de la canne et de l'arc. Vie en points, distances en blocs. */
class UhcParams(v: ParamValues) {
    val headHealth by v.float
    val appleHealth by v.float
    val dangerHealth by v.float
    val appleDistance by v.float

    companion object {

        val UHC = paramSpace("uhc_tuner.json") {
            // Tôt : chaque repas ne soigne qu'en plusieurs secondes, et rien ne sert de mourir avec des pommes en réserve
            param("headHealth", 11, 17, 1, 14)
            param("appleHealth", 10, 16, 1, 13)
            param("dangerHealth", 4, 10, 1, 7)
            param("appleDistance", 4, 9, 0.5, 5.5)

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

            // Vingt-quatre flèches : autant tirer tant qu'il approche
            fixed("openVolleyMax", 6)
            fixed("openSpacingMin", 100)
            fixed("openSpacingMax", 200)
            fixedRodTimings()
        }
    }
}
