package cz.radimixx.trojka.game

import kotlin.random.Random

/**
 * Vygenerovaný level + plánované řešení (pořadí, ve kterém jdou karty odebrat
 * tak, aby se zásobník nikdy nezaplnil).
 */
data class GeneratedLevel(val tiles: List<Tile>, val solution: List<Int>)

/**
 * Generátor s garancí řešitelnosti ("zpětné hraní"):
 *
 * 1. Layout vytvoří geometrii, počet karet se ořízne na násobek 3 (odebírají se nejvyšší karty).
 * 2. Z grafu blokování se náhodně vybere platné pořadí odebírání: v každém kroku se bere
 *    jen karta, nad kterou už nic neleží. Graf je acyklický (blokují jen vyšší vrstvy),
 *    takže takové pořadí existuje vždy.
 * 3. Symboly se přiřadí po trojicích podél tohoto pořadí ([TypeAssigner]) tak, aby
 *    obsazení zásobníku při sledování plánu nikdy nepřekročilo kapacitu − 1.
 *
 * Výsledek: hráč, který by táhl přesně v plánovaném pořadí, level vždy dohraje.
 * Obtížnost řídí [LevelSpec.maxOpenGroups] / [LevelSpec.openBias] – čím víc rozpracovaných
 * trojic plán prokládá, tím víc musí hráč "držet v hlavě" a v zásobníku.
 */
object LevelGenerator {

    fun generate(spec: LevelSpec): GeneratedLevel {
        val rnd = Random(spec.seed)
        val slots = Layouts.build(spec, rnd).toMutableList()
        while (slots.size % 3 != 0) {
            val top = slots.indices.maxWith(compareBy<Int>({ slots[it].layer }, { it }))
            slots.removeAt(top)
        }
        val proto = slots.mapIndexed { i, s -> Tile(i, TileType.APPLE, s.x, s.y, s.layer, s.rotation) }
        val index = BoardIndex(proto)
        val order = randomRemovalOrder(proto.map { it.id }.toSet(), index, rnd)

        val tripleCount = order.size / 3
        val active = TileType.entries.shuffled(rnd).take(spec.typeCount)
        val pool = buildTriplePool(tripleCount, active, rnd)
        val types = TypeAssigner.assign(
            order = order,
            initialOpen = emptyList(),
            pool = pool,
            maxOpen = spec.maxOpenGroups,
            dockCapacity = spec.dockSize,
            openBias = spec.openBias,
            rnd = rnd,
        ) ?: error("Přiřazení typů selhalo pro level ${spec.level}")

        val tiles = proto.map { it.copy(type = types.getValue(it.id)) }
        return GeneratedLevel(tiles, order)
    }

    /** Každý aktivní typ dostane aspoň jednu trojici (pokud jich je dost), zbytek rovnoměrně. */
    fun buildTriplePool(tripleCount: Int, active: List<TileType>, rnd: Random): MutableList<TileType> {
        val pool = ArrayList<TileType>(tripleCount)
        var i = 0
        val order = active.shuffled(rnd)
        while (pool.size < tripleCount) {
            pool += order[i % order.size]
            i++
        }
        pool.shuffle(rnd)
        return pool
    }

    /** Náhodné topologické pořadí: vždy jen karta, nad kterou už nic neleží. */
    fun randomRemovalOrder(remaining: Set<Int>, index: BoardIndex, rnd: Random): List<Int> {
        val left = HashSet(remaining)
        val blockedBy = HashMap<Int, Int>()
        for (id in left) blockedBy[id] = index.blockers.getValue(id).count { it in left }
        val free = left.filter { blockedBy.getValue(it) == 0 }.sorted().toMutableList()
        val order = ArrayList<Int>(left.size)
        while (free.isNotEmpty()) {
            val pick = free.removeAt(rnd.nextInt(free.size))
            order += pick
            left -= pick
            for (under in index.blocks.getValue(pick)) {
                if (under !in left) continue
                val c = blockedBy.getValue(under) - 1
                blockedBy[under] = c
                if (c == 0) free += under
            }
        }
        check(order.size == remaining.size) { "Cyklus v grafu blokování" }
        return order
    }

    /**
     * Shuffle se zachováním řešitelnosti: geometrie zůstává, symboly zbývajících karet
     * se rozdají znovu stejným algoritmem. Karty v zásobníku se berou jako rozpracované
     * trojice, které nový plán dokončí jako první (páry přednostně).
     * Vrací nové typy pro karty na ploše a nový plán, nebo null, pokud stav nejde zachránit
     * (např. 6 různých samostatných karet v zásobníku).
     */
    fun reshuffle(
        board: List<Tile>,
        dock: List<Tile>,
        index: BoardIndex,
        maxOpen: Int,
        dockCapacity: Int,
        rnd: Random,
    ): Pair<Map<Int, TileType>, List<Int>>? {
        val remaining = board.map { it.id }.toSet()
        val order = randomRemovalOrder(remaining, index, rnd)
        val boardCounts = board.groupingBy { it.type }.eachCount()
        val dockCounts = dock.groupingBy { it.type }.eachCount()
        val pool = ArrayList<TileType>()
        for (type in TileType.entries) {
            val inDock = dockCounts[type] ?: 0
            val onBoard = boardCounts[type] ?: 0
            val needForDock = if (inDock == 0) 0 else 3 - inDock
            val rest = onBoard - needForDock
            if (rest < 0 || rest % 3 != 0) return null
            repeat(rest / 3) { pool += type }
        }
        pool.shuffle(rnd)
        val initial = dockCounts.entries.sortedByDescending { it.value }.map { it.key to it.value }
        val types = TypeAssigner.assign(order, initial, pool, maxOpen, dockCapacity, 0.4f, rnd) ?: return null
        return types to order
    }
}

/** Přiřazení symbolů podél pořadí odebírání s hlídáním kapacity zásobníku. */
object TypeAssigner {

    private class Group(val type: TileType, var count: Int, val initial: Boolean)

    fun assign(
        order: List<Int>,
        initialOpen: List<Pair<TileType, Int>>,
        pool: MutableList<TileType>,
        maxOpen: Int,
        dockCapacity: Int,
        openBias: Float,
        rnd: Random,
    ): Map<Int, TileType>? {
        val result = HashMap<Int, TileType>(order.size)
        val open = initialOpen.map { Group(it.first, it.second, true) }.toMutableList()
        var occupancy = open.sumOf { it.count }
        val limitOpen = maxOpen.coerceIn(1, 3) // se 3 páry je při plné kapacitě vždy co dokončit

        for ((i, id) in order.withIndex()) {
            val remaining = order.size - i
            val need = open.sumOf { 3 - it.count }
            val forced = open.filter { it.initial }.maxByOrNull { it.count }

            val openTypes = open.map { it.type }.toSet()
            val candidateIdx = pool.indexOfFirst { it !in openTypes }
            val canOpen = forced == null &&
                candidateIdx >= 0 &&
                open.size < limitOpen &&
                occupancy + 1 <= dockCapacity - 1 &&
                remaining - 1 >= need + 2

            val group: Group = when {
                forced != null -> forced
                open.isEmpty() -> {
                    if (candidateIdx < 0) return null
                    Group(pool.removeAt(candidateIdx), 0, false).also { open += it }
                }
                canOpen && rnd.nextFloat() < openBias -> Group(pool.removeAt(candidateIdx), 0, false).also { open += it }
                else -> {
                    // Při téměř plném zásobníku přednostně dokončit pár.
                    val pairs = open.filter { it.count == 2 }
                    if (occupancy + 1 >= dockCapacity && pairs.isNotEmpty()) pairs[rnd.nextInt(pairs.size)]
                    else open[rnd.nextInt(open.size)]
                }
            }
            group.count++
            occupancy++
            result[id] = group.type
            if (group.count == 3) {
                open.remove(group)
                occupancy -= 3
            }
        }
        return if (open.isEmpty() && pool.isEmpty()) result else null
    }
}
