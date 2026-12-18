package cz.radimixx.trojka.game

import kotlin.random.Random

enum class Booster(val icon: String, val label: String) {
    UNDO("↩️", "Zpět"),
    MAGNET("🧲", "Magnet"),
    SHUFFLE("🔀", "Zamíchat"),
    EXTRA_SLOT("➕", "+1 slot"),
    PEEK("👁️", "Nahlédnout"),
}

enum class Status { PLAYING, WON, LOST }
enum class LoseReason { DOCK_FULL, TIME_UP }

data class GameState(
    val level: Int,
    /** Karty na ploše seřazené podle pořadí vykreslování. */
    val board: List<Tile>,
    val freeIds: Set<Int>,
    val dock: List<Tile>,
    val dockCapacity: Int,
    val totalTiles: Int,
    val status: Status = Status.PLAYING,
    val loseReason: LoseReason? = null,
    val score: Int = 0,
    val combo: Int = 0,
    val lastMatchAtMs: Long = 0L,
    val timeLimitMs: Long? = null,
    val timeLeftMs: Long? = null,
    val boostersUsed: Int = 0,
    val extraSlotUsed: Boolean = false,
    val revivesUsed: Int = 0,
    val peekUntilMs: Long = 0L,
    /** Pořadí, v jakém karty šly do zásobníku (pro Undo / Revive). */
    val moveHistory: List<Int> = emptyList(),
) {
    val removedTiles: Int get() = totalTiles - board.size - dock.size
    val stars: Int
        get() = when {
            boostersUsed == 0 && revivesUsed == 0 -> 3
            boostersUsed + revivesUsed * 2 <= 2 -> 2
            else -> 1
        }
}

sealed interface GameEvent {
    data class Picked(val tileId: Int) : GameEvent
    data class BlockedTap(val tileId: Int) : GameEvent
    /** [slotIndices]: pozice karet v zásobníku těsně před zmizením (pro animaci). */
    data class Matched(val tiles: List<Tile>, val slotIndices: List<Int>, val combo: Int, val points: Int) : GameEvent
    data class ReturnedToBoard(val tileIds: List<Int>) : GameEvent
    data object Shuffled : GameEvent
    data object SlotAdded : GameEvent
    data object PeekStarted : GameEvent
    data object Won : GameEvent
    data class Lost(val reason: LoseReason) : GameEvent
}

/**
 * Herní logika bez závislosti na Androidu (testovatelná na JVM).
 * Stav je neměnný [GameState]; každá akce vrátí seznam událostí pro UI/animace.
 */
class GameEngine(private val spec: LevelSpec, level: GeneratedLevel) {

    private val index = BoardIndex(level.tiles)

    /** Aktuální plán řešení (po Shuffle se přepočítá). Hodí se pro nápovědu a testy. */
    var plannedSolution: List<Int> = level.solution
        private set

    var state: GameState = initialState(level)
        private set

    private fun initialState(level: GeneratedLevel): GameState {
        val board = level.tiles.sortedBy { it.drawOrder }
        val limit = spec.secondsPerTile?.let { (it * board.size * 1000).toLong() }
        return GameState(
            level = spec.level,
            board = board,
            freeIds = index.freeIds(board.map { it.id }.toSet()),
            dock = emptyList(),
            dockCapacity = spec.dockSize,
            totalTiles = board.size,
            timeLimitMs = limit,
            timeLeftMs = limit,
        )
    }

    private fun withBoard(board: List<Tile>): Pair<List<Tile>, Set<Int>> {
        val sorted = board.sortedBy { it.drawOrder }
        return sorted to index.freeIds(sorted.map { it.id }.toSet())
    }

    // ---------------- tahy ----------------

    fun tap(point: Vec2, nowMs: Long): List<GameEvent> {
        if (state.status != Status.PLAYING) return emptyList()
        val hit = BoardIndex.hitTest(point, state.board) ?: return emptyList()
        if (hit.id !in state.freeIds) return listOf(GameEvent.BlockedTap(hit.id))
        return pick(hit.id, nowMs)
    }

    fun pick(tileId: Int, nowMs: Long): List<GameEvent> {
        val s = state
        if (s.status != Status.PLAYING) return emptyList()
        if (tileId !in s.freeIds) return listOf(GameEvent.BlockedTap(tileId))
        if (s.dock.size >= s.dockCapacity) return emptyList()
        val tile = s.board.first { it.id == tileId }

        val dock = s.dock.toMutableList()
        val lastSame = dock.indexOfLast { it.type == tile.type }
        dock.add(if (lastSame >= 0) lastSame + 1 else dock.size, tile)
        val (board, free) = withBoard(s.board - tile)
        state = s.copy(board = board, freeIds = free, dock = dock, moveHistory = s.moveHistory + tileId)

        val events = mutableListOf<GameEvent>(GameEvent.Picked(tileId))
        events += resolveMatches(nowMs)
        events += checkEnd()
        return events
    }

    private fun resolveMatches(nowMs: Long): List<GameEvent> {
        val events = mutableListOf<GameEvent>()
        while (true) {
            val s = state
            val type = s.dock.groupingBy { it.type }.eachCount().entries.firstOrNull { it.value >= 3 }?.key ?: break
            val idx = s.dock.withIndex().filter { it.value.type == type }.take(3).map { it.index }
            val matched = idx.map { s.dock[it] }
            val dock = s.dock.filterIndexed { i, _ -> i !in idx }
            val combo = if (s.lastMatchAtMs > 0 && nowMs - s.lastMatchAtMs <= COMBO_WINDOW_MS) (s.combo + 1).coerceAtMost(MAX_COMBO) else 1
            val points = BASE_POINTS * combo
            val matchedIds = matched.map { it.id }.toSet()
            state = s.copy(
                dock = dock,
                score = s.score + points,
                combo = combo,
                lastMatchAtMs = nowMs,
                moveHistory = s.moveHistory.filterNot { it in matchedIds },
            )
            events += GameEvent.Matched(matched, idx, combo, points)
        }
        return events
    }

    private fun checkEnd(): List<GameEvent> {
        val s = state
        if (s.board.isEmpty() && s.dock.isEmpty()) {
            state = s.copy(status = Status.WON)
            return listOf(GameEvent.Won)
        }
        if (s.dock.size >= s.dockCapacity) {
            state = s.copy(status = Status.LOST, loseReason = LoseReason.DOCK_FULL)
            return listOf(GameEvent.Lost(LoseReason.DOCK_FULL))
        }
        return emptyList()
    }

    fun tick(deltaMs: Long): List<GameEvent> {
        val s = state
        if (s.status != Status.PLAYING || s.timeLeftMs == null) return emptyList()
        val left = (s.timeLeftMs - deltaMs).coerceAtLeast(0L)
        state = s.copy(timeLeftMs = left)
        if (left == 0L) {
            state = state.copy(status = Status.LOST, loseReason = LoseReason.TIME_UP)
            return listOf(GameEvent.Lost(LoseReason.TIME_UP))
        }
        return emptyList()
    }

    // ---------------- boostery ----------------

    fun canUse(b: Booster, nowMs: Long): Boolean {
        val s = state
        if (s.status != Status.PLAYING) return false
        return when (b) {
            Booster.UNDO -> s.moveHistory.lastOrNull()?.let { id -> s.dock.any { it.id == id } } == true
            Booster.MAGNET -> s.board.isNotEmpty()
            Booster.SHUFFLE -> s.board.size >= 2
            Booster.EXTRA_SLOT -> !s.extraSlotUsed
            Booster.PEEK -> nowMs >= s.peekUntilMs && s.board.isNotEmpty()
        }
    }

    /** Použije booster; vrací prázdný seznam, pokud nešel použít (nic se neodečte). */
    fun use(b: Booster, nowMs: Long, rnd: Random): List<GameEvent> {
        if (!canUse(b, nowMs)) return emptyList()
        val events = when (b) {
            Booster.UNDO -> undo()
            Booster.MAGNET -> magnet(nowMs)
            Booster.SHUFFLE -> shuffle(rnd)
            Booster.EXTRA_SLOT -> {
                state = state.copy(dockCapacity = state.dockCapacity + 1, extraSlotUsed = true)
                listOf(GameEvent.SlotAdded)
            }
            Booster.PEEK -> {
                state = state.copy(peekUntilMs = nowMs + PEEK_DURATION_MS)
                listOf(GameEvent.PeekStarted)
            }
        }
        if (events.isNotEmpty()) state = state.copy(boostersUsed = state.boostersUsed + 1)
        return events
    }

    private fun returnToBoard(ids: List<Int>): GameEvent? {
        val s = state
        val back = s.dock.filter { it.id in ids }
        if (back.isEmpty()) return null
        val (board, free) = withBoard(s.board + back)
        val backIds = back.map { it.id }.toSet()
        state = s.copy(
            board = board,
            freeIds = free,
            dock = s.dock.filterNot { it.id in backIds },
            moveHistory = s.moveHistory.filterNot { it in backIds },
        )
        return GameEvent.ReturnedToBoard(back.map { it.id })
    }

    private fun undo(): List<GameEvent> {
        val last = state.moveHistory.lastOrNull() ?: return emptyList()
        return listOfNotNull(returnToBoard(listOf(last)))
    }

    /**
     * Magnet: dokončí trojici. Priorita: pár v zásobníku → jedna karta v zásobníku →
     * typ s nejvíc volnými kartami na ploše. Karty z plochy bere přednostně volné, pak nejvyšší.
     * Trojice se odstraní rovnou (nepotřebuje volné místo v zásobníku).
     */
    private fun magnet(nowMs: Long): List<GameEvent> {
        val s = state
        val dockCounts = s.dock.groupingBy { it.type }.eachCount()
        val boardByType = s.board.groupBy { it.type }
        val type = dockCounts.filter { it.value == 2 && (boardByType[it.key]?.size ?: 0) >= 1 }.keys.firstOrNull()
            ?: dockCounts.filter { it.value == 1 && (boardByType[it.key]?.size ?: 0) >= 2 }.keys.firstOrNull()
            ?: boardByType.filter { it.value.size >= 3 }
                .maxByOrNull { e -> e.value.count { it.id in s.freeIds } * 1000 + e.value.maxOf { it.layer } }?.key
            ?: return emptyList()

        val fromDockIdx = s.dock.withIndex().filter { it.value.type == type }.map { it.index }
        val needFromBoard = 3 - fromDockIdx.size
        val fromBoard = boardByType.getValue(type)
            .sortedWith(compareByDescending<Tile> { it.id in s.freeIds }.thenByDescending { it.drawOrder })
            .take(needFromBoard)
        val matched = fromDockIdx.map { s.dock[it] } + fromBoard
        // sloty pro animaci: karty ze zásobníku zůstávají na místě, karty z plochy letí na konec zásobníku
        val slots = fromDockIdx + List(fromBoard.size) { (s.dock.size + it).coerceAtMost(s.dockCapacity - 1) }
        val matchedIds = matched.map { it.id }.toSet()
        val (board, free) = withBoard(s.board.filterNot { it.id in matchedIds })
        val combo = if (s.lastMatchAtMs > 0 && nowMs - s.lastMatchAtMs <= COMBO_WINDOW_MS) (s.combo + 1).coerceAtMost(MAX_COMBO) else 1
        val points = BASE_POINTS * combo
        state = s.copy(
            board = board,
            freeIds = free,
            dock = s.dock.filterNot { it.id in matchedIds },
            score = s.score + points,
            combo = combo,
            lastMatchAtMs = nowMs,
            moveHistory = s.moveHistory.filterNot { it in matchedIds },
        )
        return listOf<GameEvent>(GameEvent.Matched(matched, slots, combo, points)) + checkEnd()
    }

    private fun shuffle(rnd: Random): List<GameEvent> {
        val s = state
        val result = LevelGenerator.reshuffle(s.board, s.dock, index, maxOpen = 2, dockCapacity = s.dockCapacity, rnd = rnd)
            ?: return emptyList()
        val (types, plan) = result
        val board = s.board.map { it.copy(type = types.getValue(it.id)) }
        state = s.copy(board = board)
        plannedSolution = plan
        return listOf(GameEvent.Shuffled)
    }

    // ---------------- záchrana ----------------

    /** Revive po prohře: vrátí poslední 3 karty ze zásobníku na plochu (+30 s při vypršení času). */
    fun revive(): List<GameEvent> {
        val s = state
        if (s.status != Status.LOST) return emptyList()
        val lastIds = s.moveHistory.filter { id -> s.dock.any { it.id == id } }.takeLast(3)
        state = s.copy(
            status = Status.PLAYING,
            loseReason = null,
            revivesUsed = s.revivesUsed + 1,
            timeLeftMs = s.timeLeftMs?.let { it + REVIVE_TIME_BONUS_MS },
        )
        val ev = returnToBoard(lastIds)
        return listOfNotNull(ev)
    }

    companion object {
        const val COMBO_WINDOW_MS = 4_000L
        const val MAX_COMBO = 5
        const val BASE_POINTS = 30
        const val PEEK_DURATION_MS = 4_000L
        const val REVIVE_TIME_BONUS_MS = 30_000L
    }
}
