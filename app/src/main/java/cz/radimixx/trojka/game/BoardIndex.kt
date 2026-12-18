package cz.radimixx.trojka.game

/**
 * Předpočítaný graf blokování. Karta B blokuje kartu A, když leží ve vyšší vrstvě
 * a překrývá ji alespoň o [MIN_BLOCK_FRACTION] plochy karty. Protože geometrie se
 * během levelu nemění, stačí to spočítat jednou; volnost karty pak závisí jen na tom,
 * které blokující karty ještě leží na ploše.
 */
class BoardIndex(tiles: List<Tile>) {

    private val byId: Map<Int, Tile> = tiles.associateBy { it.id }
    val blockers: Map<Int, IntArray>
    val blocks: Map<Int, IntArray>

    init {
        val bl = HashMap<Int, MutableList<Int>>()
        val bk = HashMap<Int, MutableList<Int>>()
        val minArea = MIN_BLOCK_FRACTION * TILE_AREA
        for (a in tiles) {
            for (b in tiles) {
                if (b.layer <= a.layer) continue
                if (!a.bounds.overlaps(b.bounds)) continue
                if (Geometry.intersectionArea(a.polygon, b.polygon) > minArea) {
                    bl.getOrPut(a.id) { mutableListOf() }.add(b.id)
                    bk.getOrPut(b.id) { mutableListOf() }.add(a.id)
                }
            }
        }
        blockers = tiles.associate { it.id to (bl[it.id]?.toIntArray() ?: IntArray(0)) }
        blocks = tiles.associate { it.id to (bk[it.id]?.toIntArray() ?: IntArray(0)) }
    }

    fun tile(id: Int): Tile = byId.getValue(id)

    fun isFree(id: Int, remaining: Set<Int>): Boolean = blockers.getValue(id).none { it in remaining }

    fun freeIds(remaining: Set<Int>): Set<Int> = remaining.filterTo(HashSet()) { isFree(it, remaining) }

    /** Kolik procent karty je zakryto kartami nad ní (pro Peek / ladění). */
    fun coveredFraction(id: Int, remaining: Set<Int>): Float {
        val t = tile(id)
        val covers = blockers.getValue(id).filter { it in remaining }.map { tile(it) }
        if (covers.isEmpty()) return 0f
        val sum = covers.sumOf { Geometry.intersectionArea(t.polygon, it.polygon).toDouble() }
        return (sum / TILE_AREA).toFloat().coerceAtMost(1f)
    }

    companion object {
        /** Překrytí menší než 3 % plochy (dotek rohem) kartu nezamyká. */
        const val MIN_BLOCK_FRACTION = 0.03f

        /**
         * Hit-test viditelné části: vrátí nejvrchnější kartu, jejíž polygon obsahuje bod.
         * Když hráč ťukne na viditelný okraj spodní karty, nad tím bodem žádná vyšší karta
         * neleží, takže se vrátí právě ta spodní.
         */
        fun hitTest(point: Vec2, tilesOnBoard: Collection<Tile>): Tile? =
            tilesOnBoard
                .filter { it.bounds.minX <= point.x && point.x <= it.bounds.maxX && it.bounds.minY <= point.y && point.y <= it.bounds.maxY }
                .sortedByDescending { it.drawOrder }
                .firstOrNull { Geometry.contains(it.polygon, point) }
    }
}
