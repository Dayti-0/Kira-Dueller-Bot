package simulateur

import java.util.Random

/** Tout le hasard du bot et du simulateur : une même graine redonne exactement le même duel. */
object Chance : Random(1)
