package cz.radimixx.trojka.game

import kotlin.math.min

enum class LayoutKind(val label: String) {
    PYRAMID("Pyramida"),
    CROSS("Kříž"),
    DIAMOND("Diamant"),
    FRAME("Rám"),
    SCATTER("Hromada"),
}

/**
 * Parametry jednoho levelu. Vše je odvozeno deterministicky z čísla levelu,
 * takže stejný level vypadá vždy stejně (férové opakování).
 */
data class LevelSpec(
    val level: Int,
    val seed: Long,
    val layout: LayoutKind,
    val cols: Int,
    val rows: Int,
    val layers: Int,
    /** Kolik z 30 typů je v levelu aktivních. */
    val typeCount: Int,
    /** Max. náklon karet ve stupních (0 = rovné). */
    val rotationMax: Float,
    /** Boční "hromádky" pod hlavní plochou – z karty je vidět jen proužek. */
    val pileCount: Int,
    val pileDepth: Int,
    /** Horní vrstva leží přesně nad spodní (zcela zakryté = slepá zóna). */
    val blindTopLayer: Boolean,
    /** Pro SCATTER: počet rozházených karet. */
    val scatterCount: Int,
    /** Kolik rozpracovaných trojic smí plánované řešení držet v zásobníku najednou (obtížnost). */
    val maxOpenGroups: Int,
    /** Pravděpodobnost, že generátor v plánu otevře novou trojici místo dokončení stávající. */
    val openBias: Float,
    /** Časový limit: sekund na kartu, null = bez limitu. */
    val secondsPerTile: Float?,
    val dockSize: Int = DEFAULT_DOCK,
) {
    companion object {
        const val DEFAULT_DOCK = 7

        fun forLevel(level: Int): LevelSpec {
            val n = level.coerceAtLeast(1)
            val kinds = LayoutKind.entries
            val layout = kinds[(n - 1) % kinds.size]
            val gridLayout = layout != LayoutKind.SCATTER
            var cols = 4 + min(3, (n - 1) / 5)
            var rows = 5 + min(3, (n - 1) / 6)
            if (layout == LayoutKind.CROSS || layout == LayoutKind.DIAMOND) {
                if (cols % 2 == 0) cols += 1
                if (rows % 2 == 0) rows += 1
            }
            return LevelSpec(
                level = n,
                seed = n * 1_000_003L + 17L,
                layout = layout,
                cols = cols,
                rows = rows,
                layers = min(6, 2 + (n - 1) / 4),
                typeCount = min(TileType.COUNT, 5 + (n - 1) * 25 / 39),
                rotationMax = when {
                    !gridLayout -> 16f
                    n < 8 -> 0f
                    else -> min(7f, (n - 6).toFloat())
                },
                pileCount = if (n < 6) 0 else min(2, 1 + (n - 6) / 8),
                pileDepth = min(8, 3 + (n - 6).coerceAtLeast(0) / 5),
                blindTopLayer = gridLayout && n >= 12 && n % 2 == 0,
                scatterCount = 24 + 3 * min(16, n / 2),
                maxOpenGroups = when {
                    n <= 3 -> 1
                    n <= 10 -> 2
                    else -> 3
                },
                openBias = min(0.75f, 0.25f + n * 0.02f),
                secondsPerTile = if (n >= 10 && n % 3 == 1) 2.6f else null,
            )
        }
    }
}
