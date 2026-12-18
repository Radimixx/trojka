package cz.radimixx.trojka.data

import cz.radimixx.trojka.game.Booster

/**
 * Herní ekonomika. Zásady proti pay-to-win:
 * - každý level je řešitelný bez boosterů (garantuje generátor),
 * - boostery jdou získat hraním (odměny za level, denní dárek), ne jen penězi,
 * - 3 hvězdy jen bez boosterů -> placená pomoc nedává "lepší" výsledek,
 * - +1 slot max. jednou za level, cena záchrany roste.
 */
object Economy {
    const val STARTING_COINS = 200
    const val STARTING_BOOSTERS = 3
    const val DAILY_COINS = 30

    fun price(b: Booster): Int = when (b) {
        Booster.UNDO -> 60
        Booster.MAGNET -> 150
        Booster.SHUFFLE -> 90
        Booster.EXTRA_SLOT -> 180
        Booster.PEEK -> 50
    }

    /** Záchrana po prohře: zdarma za booster "+1 slot", jinak mince (roste s každým použitím v levelu). */
    fun reviveCost(revivesUsed: Int): Int = 150 * (revivesUsed + 1)

    fun winReward(stars: Int): Int = 15 + stars * 10
}
