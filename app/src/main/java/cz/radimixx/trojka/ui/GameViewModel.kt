package cz.radimixx.trojka.ui

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cz.radimixx.trojka.data.Economy
import cz.radimixx.trojka.data.Progress
import cz.radimixx.trojka.game.Booster
import cz.radimixx.trojka.game.GameEngine
import cz.radimixx.trojka.game.GameEvent
import cz.radimixx.trojka.game.GeneratedLevel
import cz.radimixx.trojka.game.LevelGenerator
import cz.radimixx.trojka.game.LevelSpec
import cz.radimixx.trojka.game.Status
import cz.radimixx.trojka.game.Tile
import cz.radimixx.trojka.game.Vec2
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Karta, která právě mizí v trojici (zůstává chvíli vidět kvůli animaci). */
data class Ghost(val tile: Tile, val slotIndex: Int)

class GameViewModel(val levelNumber: Int, private val progress: Progress) : ViewModel() {

    val spec: LevelSpec = LevelSpec.forLevel(levelNumber)
    private val generated: GeneratedLevel = LevelGenerator.generate(spec)
    /** Všechny karty levelu (pro výpočet měřítka plochy – nemění se během hry). */
    val allTiles: List<Tile> = generated.tiles

    private var engine = GameEngine(spec, generated)
    private val rnd = Random(System.nanoTime())

    var state by mutableStateOf(engine.state)
        private set
    val ghosts = mutableStateListOf<Ghost>()
    var shakeTileId by mutableStateOf<Int?>(null)
        private set
    var shakeNonce by mutableIntStateOf(0)
        private set
    var shuffleNonce by mutableIntStateOf(0)
        private set
    /** Inkrement při restartu – UI podle něj přehraje úvodní animaci. */
    var attempt by mutableIntStateOf(0)
        private set
    var comboPopup by mutableStateOf<Pair<Int, Int>?>(null) // (combo, nonce)
        private set
    var pendingPurchase by mutableStateOf<Booster?>(null)
    var winReward by mutableStateOf<Int?>(null)
        private set
    var paused by mutableStateOf(false)
    var peeking by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            var last = SystemClock.uptimeMillis()
            while (isActive) {
                delay(100)
                val now = SystemClock.uptimeMillis()
                val dt = now - last
                last = now
                if (!paused && state.timeLeftMs != null && state.status == Status.PLAYING) {
                    handle(engine.tick(dt))
                }
            }
        }
    }

    private fun now() = SystemClock.uptimeMillis()

    fun nowMs() = now()

    fun onBoardTap(point: Vec2) {
        if (paused) return
        handle(engine.tap(point, now()))
    }

    private fun handle(events: List<GameEvent>) {
        state = engine.state
        for (e in events) when (e) {
            is GameEvent.Matched -> {
                val gs = e.tiles.mapIndexed { i, t -> Ghost(t, e.slotIndices[i]) }
                ghosts.addAll(gs)
                if (e.combo >= 2) comboPopup = e.combo to (comboPopup?.second ?: 0) + 1
                viewModelScope.launch {
                    delay(520)
                    ghosts.removeAll(gs)
                }
            }
            is GameEvent.BlockedTap -> {
                shakeTileId = e.tileId
                shakeNonce++
            }
            GameEvent.Shuffled -> shuffleNonce++
            GameEvent.PeekStarted -> {
                peeking = true
                viewModelScope.launch {
                    delay(GameEngine.PEEK_DURATION_MS)
                    peeking = false
                }
            }
            GameEvent.Won -> if (winReward == null) {
                winReward = progress.completeLevel(levelNumber, engine.state.stars)
            }
            else -> Unit
        }
    }

    fun canUse(b: Booster): Boolean = engine.canUse(b, now())

    /** Ťuknutí na booster: použije ze zásoby, nebo nabídne koupi za mince. */
    fun onBooster(b: Booster) {
        if (!engine.canUse(b, now())) return
        if (progress.boosterCount(b) <= 0) {
            pendingPurchase = b
            return
        }
        val ev = engine.use(b, now(), rnd)
        if (ev.isNotEmpty()) progress.consumeBooster(b)
        handle(ev)
    }

    fun buyAndUse(b: Booster): Boolean {
        pendingPurchase = null
        if (!progress.spendCoins(Economy.price(b))) return false
        progress.addBooster(b, 1)
        onBooster(b)
        return true
    }

    /** Záchrana: přednostně za booster +1 slot, jinak mince. */
    fun reviveCostCoins(): Int = Economy.reviveCost(state.revivesUsed)

    fun canRevive(): Boolean = progress.boosterCount(Booster.EXTRA_SLOT) > 0 || progress.coins >= reviveCostCoins()

    fun revive() {
        if (state.status != Status.LOST) return
        val paid = if (progress.boosterCount(Booster.EXTRA_SLOT) > 0) progress.consumeBooster(Booster.EXTRA_SLOT)
        else progress.spendCoins(reviveCostCoins())
        if (!paid) return
        handle(engine.revive())
        state = engine.state
    }

    /** Jen pro screenshoty v CI: odehraje prvních [moves] tahů plánovaného řešení. */
    suspend fun debugAutoplay(moves: Int) {
        delay(1500)
        for (id in engine.plannedSolution.take(moves)) {
            handle(engine.pick(id, now()))
            delay(450)
        }
    }

    fun restart() {
        engine = GameEngine(spec, generated)
        ghosts.clear()
        winReward = null
        comboPopup = null
        peeking = false
        attempt++
        state = engine.state
    }

}
