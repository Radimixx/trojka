package cz.radimixx.trojka.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class GeneratorTest {

    private fun replay(engine: GameEngine, plan: List<Int>, from: Int = 0) {
        for (i in from until plan.size) {
            val ev = engine.pick(plan[i], nowMs = i * 10_000L)
            assertTrue("tah ${plan[i]} nebyl povolen", ev.any { it is GameEvent.Picked })
            assertTrue("prohra v kroku $i", ev.none { it is GameEvent.Lost })
        }
    }

    @Test
    fun everyLevelIsSolvableByItsPlan() {
        for (level in 1..80) {
            val spec = LevelSpec.forLevel(level)
            val gen = LevelGenerator.generate(spec)
            assertEquals("level $level: násobek 3", 0, gen.tiles.size % 3)
            gen.tiles.groupingBy { it.type }.eachCount().forEach { (t, c) ->
                assertEquals("level $level: typ $t má $c karet", 0, c % 3)
            }
            val distinct = gen.tiles.map { it.type }.distinct().size
            assertEquals("level $level: počet typů", minOf(spec.typeCount, gen.tiles.size / 3), distinct)
            val engine = GameEngine(spec, gen)
            replay(engine, gen.solution)
            assertEquals("level $level nedohrán", Status.WON, engine.state.status)
        }
    }

    @Test
    fun laterLevelsUseAll30Types() {
        val spec = LevelSpec.forLevel(45)
        assertEquals(30, spec.typeCount)
        assertEquals(30, TileType.entries.size)
    }

    @Test
    fun shuffleKeepsLevelSolvable() {
        val rnd = Random(42)
        for (level in listOf(3, 7, 12, 18, 25, 33, 40, 55)) {
            repeat(5) {
                val spec = LevelSpec.forLevel(level)
                val gen = LevelGenerator.generate(spec)
                val engine = GameEngine(spec, gen)
                val k = rnd.nextInt(gen.solution.size / 2)
                replay(engine, gen.solution.take(k))
                val ev = engine.use(Booster.SHUFFLE, 0L, rnd)
                assertTrue("shuffle selhal (level $level)", ev.contains(GameEvent.Shuffled))
                replay(engine, engine.plannedSolution)
                assertEquals(Status.WON, engine.state.status)
            }
        }
    }

    @Test
    fun undoReturnsTileAndMagnetMatches() {
        val spec = LevelSpec.forLevel(5)
        val gen = LevelGenerator.generate(spec)
        val engine = GameEngine(spec, gen)
        val first = gen.solution.first()
        engine.pick(first, 0L)
        assertEquals(1, engine.state.dock.size)
        engine.use(Booster.UNDO, 0L, Random(1))
        assertEquals(0, engine.state.dock.size)
        assertTrue(engine.state.board.any { it.id == first })
        val before = engine.state.board.size
        val ev = engine.use(Booster.MAGNET, 0L, Random(1))
        assertTrue(ev.any { it is GameEvent.Matched })
        assertEquals(before - 3, engine.state.board.size)
    }

    @Test
    fun hitTestPrefersTopTileAndHitsVisiblePartOfLower() {
        val lower = Tile(0, TileType.APPLE, 0f, 0f, layer = 0)
        val upper = Tile(1, TileType.LEMON, 0.55f, 0.65f, layer = 1)
        val tiles = listOf(lower, upper)
        assertEquals(1, BoardIndex.hitTest(Vec2(0.5f, 0.5f), tiles)?.id)   // překrytá oblast -> horní
        assertEquals(0, BoardIndex.hitTest(Vec2(-0.3f, -0.4f), tiles)?.id) // viditelný kus spodní
        val index = BoardIndex(tiles)
        assertTrue(!index.isFree(0, setOf(0, 1)))
        assertTrue(index.isFree(0, setOf(0)))
    }

    @Test
    fun rotatedOverlapAreaIsExact() {
        val a = Geometry.rectPolygon(0f, 0f, 1f, 1f, 0f)
        val b = Geometry.rectPolygon(0.5f, 0f, 1f, 1f, 0f)
        assertTrue(abs(Geometry.intersectionArea(a, b) - 0.5f) < 1e-4f)
        val r = Geometry.rectPolygon(0f, 0f, 1f, 1f, 45f)
        assertTrue(abs(Geometry.area(r) - 1f) < 1e-4f)
        assertNotNull(Geometry.clip(a, r).takeIf { it.size >= 3 })
    }
}
