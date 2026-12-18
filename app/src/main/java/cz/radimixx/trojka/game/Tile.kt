package cz.radimixx.trojka.game

/** Rozměry karty v herních jednotkách (poměr ~ 5:6). */
const val TILE_W = 1f
const val TILE_H = 1.2f
const val TILE_AREA = TILE_W * TILE_H

/**
 * Karta na ploše. [x],[y] = střed v herních jednotkách, [layer] = vrstva (vyšší = navrchu),
 * [rotation] = náklon ve stupních. Geometrie se během levelu nemění (Shuffle mění jen [type]).
 */
data class Tile(
    val id: Int,
    val type: TileType,
    val x: Float,
    val y: Float,
    val layer: Int,
    val rotation: Float = 0f,
) {
    val polygon: List<Vec2> by lazy { Geometry.rectPolygon(x, y, TILE_W, TILE_H, rotation) }
    val bounds: Bounds by lazy { Geometry.bounds(polygon) }

    /** Pořadí vykreslování: nižší vrstva dřív, v rámci vrstvy podle id. */
    val drawOrder: Long get() = layer.toLong() * 100_000L + id
}
