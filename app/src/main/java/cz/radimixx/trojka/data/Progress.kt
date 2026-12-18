package cz.radimixx.trojka.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import cz.radimixx.trojka.game.Booster
import java.time.LocalDate
import kotlin.random.Random

/** Uložený postup hráče (SharedPreferences) s Compose-pozorovatelným stavem. */
class Progress(context: Context) {

    private val prefs = context.getSharedPreferences("trojka_progress", Context.MODE_PRIVATE)

    var level by mutableIntStateOf(prefs.getInt(KEY_LEVEL, 1))
        private set
    var coins by mutableIntStateOf(prefs.getInt(KEY_COINS, Economy.STARTING_COINS))
        private set

    private val boosters = mutableStateMapOf<Booster, Int>().apply {
        Booster.entries.forEach { put(it, prefs.getInt(boosterKey(it), Economy.STARTING_BOOSTERS)) }
    }

    fun boosterCount(b: Booster): Int = boosters[b] ?: 0

    fun addBooster(b: Booster, amount: Int) {
        val v = boosterCount(b) + amount
        boosters[b] = v
        prefs.edit().putInt(boosterKey(b), v).apply()
    }

    fun consumeBooster(b: Booster): Boolean {
        val v = boosterCount(b)
        if (v <= 0) return false
        boosters[b] = v - 1
        prefs.edit().putInt(boosterKey(b), v - 1).apply()
        return true
    }

    fun addCoins(amount: Int) {
        coins += amount
        prefs.edit().putInt(KEY_COINS, coins).apply()
    }

    fun spendCoins(amount: Int): Boolean {
        if (coins < amount) return false
        coins -= amount
        prefs.edit().putInt(KEY_COINS, coins).apply()
        return true
    }

    fun bestStars(level: Int): Int = prefs.getInt("stars_$level", 0)

    /** Zapíše výhru; vrací počet získaných mincí. */
    fun completeLevel(completed: Int, stars: Int): Int {
        if (stars > bestStars(completed)) prefs.edit().putInt("stars_$completed", stars).apply()
        if (completed >= level) {
            level = completed + 1
            prefs.edit().putInt(KEY_LEVEL, level).apply()
        }
        val reward = Economy.winReward(stars)
        addCoins(reward)
        return reward
    }

    // ---- denní dárek ----

    fun canClaimDaily(): Boolean = prefs.getString(KEY_DAILY, null) != LocalDate.now().toString()

    /** Vrátí booster, který hráč dostal, nebo null pokud už dnes vybral. */
    fun claimDaily(): Booster? {
        if (!canClaimDaily()) return null
        val b = Booster.entries[Random.nextInt(Booster.entries.size)]
        addBooster(b, 1)
        addCoins(Economy.DAILY_COINS)
        prefs.edit().putString(KEY_DAILY, LocalDate.now().toString()).apply()
        return b
    }

    // ---- nákupy (ochrana proti dvojímu připsání) ----

    fun isPurchaseGranted(token: String): Boolean =
        prefs.getStringSet(KEY_TOKENS, emptySet())!!.contains(token)

    fun markPurchaseGranted(token: String) {
        val set = prefs.getStringSet(KEY_TOKENS, emptySet())!!.toMutableSet()
        set += token
        prefs.edit().putStringSet(KEY_TOKENS, set).apply()
    }

    fun hasOwned(productId: String): Boolean = prefs.getBoolean("owned_$productId", false)
    fun setOwned(productId: String) = prefs.edit().putBoolean("owned_$productId", true).apply()

    private fun boosterKey(b: Booster) = "booster_${b.name}"

    private companion object {
        const val KEY_LEVEL = "level"
        const val KEY_COINS = "coins"
        const val KEY_DAILY = "daily_claimed"
        const val KEY_TOKENS = "granted_tokens"
    }
}
