package cz.radimixx.trojka.game

import kotlin.math.abs
import kotlin.random.Random

/** Pozice karty před přiřazením symbolu. */
data class Slot(val x: Float, val y: Float, val layer: Int, val rotation: Float = 0f)

/**
 * Rozložení plochy. Mřížkové layouty pracují v "půlbuňkách": vrstva 0 leží na sudých
 * souřadnicích, každá pyramidová vrstva je posunutá o půl buňky, takže horní karta
 * zakrývá čtvrtinu každé ze čtyř karet pod sebou (část spodní karty zůstává vidět).
 */
object Layouts {

    const val CELL_X = 1.1f
    const val CELL_Y = 1.3f
    private const val PILE_STEP = 0.17f

    private data class HalfCell(val hx: Int, val hy: Int)

    fun build(spec: LevelSpec, rnd: Random): List<Slot> {
        val main = if (spec.layout == LayoutKind.SCATTER) scatter(spec, rnd) else grid(spec, rnd)
        if (spec.pileCount <= 0) return main
        return main + piles(spec, main)
    }

    // ---------- mřížkové layouty ----------

    private fun baseMask(spec: LevelSpec): Set<HalfCell> {
        val c = spec.cols
        val r = spec.rows
        val cells = HashSet<HalfCell>()
        val cc = (c - 1) / 2f
        val rc = (r - 1) / 2f
        for (col in 0 until c) for (row in 0 until r) {
            val inside = when (spec.layout) {
                LayoutKind.PYRAMID -> true
                LayoutKind.CROSS -> {
                    val bandC = col >= c / 3 && col < c - c / 3
                    val bandR = row >= r / 3 && row < r - r / 3
                    bandC || bandR
                }
                LayoutKind.DIAMOND -> abs(col - cc) / (cc + 0.6f) + abs(row - rc) / (rc + 0.6f) <= 1.0f
                LayoutKind.FRAME -> {
                    val innerOk = c >= 5 && r >= 5
                    !innerOk || col < 2 || row < 2 || col >= c - 2 || row >= r - 2 ||
                        (col == c / 2 && row == r / 2)
                }
                LayoutKind.SCATTER -> true
            }
            if (inside) cells += HalfCell(col * 2, row * 2)
        }
        return cells
    }

    private fun grid(spec: LevelSpec, rnd: Random): List<Slot> {
        val mirrorAxis = (spec.cols - 1) * 2 // hx -> mirrorAxis - hx
        val layers = ArrayList<Set<HalfCell>>()
        layers += baseMask(spec)
        for (l in 1 until spec.layers) {
            val below = layers.last()
            val blind = spec.blindTopLayer && l == spec.layers - 1 && l >= 2
            var next: Set<HalfCell> = if (blind) {
                // Přesně nad spodní kartou, šachovnicově: spodní karta je zcela skrytá.
                below.filter { ((it.hx / 2) + (it.hy / 2)) % 2 == 0 }.toSet()
            } else {
                below.mapNotNull { h ->
                    val support = listOf(
                        h, HalfCell(h.hx + 2, h.hy), HalfCell(h.hx, h.hy + 2), HalfCell(h.hx + 2, h.hy + 2),
                    )
                    if (support.all { it in below }) HalfCell(h.hx + 1, h.hy + 1) else null
                }.toSet()
            }
            // Symetrické prořídnutí horních vrstev pro pestřejší tvar.
            if (l >= 2 && next.size > 4) {
                val keep = HashSet<HalfCell>()
                val decided = HashSet<HalfCell>()
                for (h in next.sortedWith(compareBy<HalfCell>({ it.hy }, { it.hx }))) {
                    if (h in decided) continue
                    val m = HalfCell(mirrorAxis - h.hx, h.hy)
                    val k = rnd.nextFloat() < 0.85f
                    decided += h; decided += m
                    if (k) { keep += h; if (m in next) keep += m }
                }
                next = keep
            }
            if (next.isEmpty()) break
            layers += next
        }
        val slots = ArrayList<Slot>()
        layers.forEachIndexed { layer, cells ->
            for (h in cells.sortedWith(compareBy<HalfCell>({ it.hy }, { it.hx }))) {
                val rot = if (spec.rotationMax > 0f) {
                    // zrcadlová karta dostane opačný náklon -> symetrie zůstane
                    val seedRot = ((h.hy * 31 + minOf(h.hx, mirrorAxis - h.hx) * 17 + layer * 7) % 13) / 12f
                    val r = (seedRot * 2f - 1f) * spec.rotationMax
                    if (h.hx * 2 > mirrorAxis) -r else if (h.hx * 2 == mirrorAxis) 0f else r
                } else 0f
                slots += Slot(h.hx * 0.5f * CELL_X, h.hy * 0.5f * CELL_Y, layer, rot)
            }
        }
        return slots
    }

    // ---------- rozházená hromada ----------

    private fun scatter(spec: LevelSpec, rnd: Random): List<Slot> {
        val w = 5.6f
        val h = 7.2f
        return List(spec.scatterCount) { i ->
            // lehce zhuštěno do středu (průměr dvou uniformních)
            val x = (rnd.nextFloat() + rnd.nextFloat()) / 2f * w
            val y = (rnd.nextFloat() + rnd.nextFloat()) / 2f * h
            val rot = (rnd.nextFloat() * 2f - 1f) * spec.rotationMax
            Slot(x, y, layer = i, rotation = rot) // každá karta vlastní vrstva = jasné pořadí překrytí
        }
    }

    // ---------- hromádky pod plochou ----------

    private fun piles(spec: LevelSpec, main: List<Slot>): List<Slot> {
        val minX = main.minOf { it.x }
        val maxX = main.maxOf { it.x }
        val maxY = main.maxOf { it.y }
        val y0 = maxY + CELL_Y * 1.15f
        val xs = when (spec.pileCount) {
            1 -> listOf((minX + maxX) / 2f)
            else -> listOf(minX + (maxX - minX) * 0.2f, maxX - (maxX - minX) * 0.2f)
        }
        val out = ArrayList<Slot>()
        for (px in xs) {
            for (k in 0 until spec.pileDepth) {
                out += Slot(px, y0 + k * PILE_STEP, layer = k)
            }
        }
        return out
    }
}
