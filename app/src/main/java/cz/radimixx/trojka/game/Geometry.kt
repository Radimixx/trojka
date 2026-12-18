package cz.radimixx.trojka.game

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class Vec2(val x: Float, val y: Float)

data class Bounds(val minX: Float, val minY: Float, val maxX: Float, val maxY: Float) {
    val width get() = maxX - minX
    val height get() = maxY - minY
    fun overlaps(o: Bounds) = minX < o.maxX && o.minX < maxX && minY < o.maxY && o.minY < maxY
    fun union(o: Bounds) = Bounds(min(minX, o.minX), min(minY, o.minY), max(maxX, o.maxX), max(maxY, o.maxY))
}

/**
 * Geometrie konvexních polygonů. Karty jsou (případně natočené) obdélníky,
 * takže překrytí počítáme přesně: ořez Sutherland–Hodgman + shoelace plocha.
 */
object Geometry {

    fun rectPolygon(cx: Float, cy: Float, w: Float, h: Float, rotationDeg: Float): List<Vec2> {
        val hw = w / 2f
        val hh = h / 2f
        val corners = listOf(Vec2(-hw, -hh), Vec2(hw, -hh), Vec2(hw, hh), Vec2(-hw, hh))
        if (rotationDeg == 0f) return corners.map { Vec2(it.x + cx, it.y + cy) }
        val r = Math.toRadians(rotationDeg.toDouble())
        val c = cos(r).toFloat()
        val s = sin(r).toFloat()
        return corners.map { Vec2(cx + it.x * c - it.y * s, cy + it.x * s + it.y * c) }
    }

    fun bounds(poly: List<Vec2>): Bounds =
        Bounds(poly.minOf { it.x }, poly.minOf { it.y }, poly.maxOf { it.x }, poly.maxOf { it.y })

    fun signedArea(poly: List<Vec2>): Float {
        var a = 0f
        for (i in poly.indices) {
            val p = poly[i]
            val q = poly[(i + 1) % poly.size]
            a += p.x * q.y - q.x * p.y
        }
        return a / 2f
    }

    fun area(poly: List<Vec2>): Float = if (poly.size < 3) 0f else abs(signedArea(poly))

    private fun cross(a: Vec2, b: Vec2, p: Vec2): Float =
        (b.x - a.x) * (p.y - a.y) - (b.y - a.y) * (p.x - a.x)

    /** Průnik dvou konvexních polygonů (Sutherland–Hodgman). */
    fun clip(subject: List<Vec2>, clipPoly: List<Vec2>): List<Vec2> {
        val orient = if (signedArea(clipPoly) >= 0f) 1f else -1f
        var output = subject
        for (i in clipPoly.indices) {
            if (output.isEmpty()) break
            val a = clipPoly[i]
            val b = clipPoly[(i + 1) % clipPoly.size]
            val input = output
            val next = ArrayList<Vec2>(input.size + 2)
            for (j in input.indices) {
                val cur = input[j]
                val prev = input[(j + input.size - 1) % input.size]
                val curIn = cross(a, b, cur) * orient >= 0f
                val prevIn = cross(a, b, prev) * orient >= 0f
                if (curIn) {
                    if (!prevIn) next.add(intersect(prev, cur, a, b))
                    next.add(cur)
                } else if (prevIn) {
                    next.add(intersect(prev, cur, a, b))
                }
            }
            output = next
        }
        return output
    }

    private fun intersect(p1: Vec2, p2: Vec2, a: Vec2, b: Vec2): Vec2 {
        val d1x = p2.x - p1.x
        val d1y = p2.y - p1.y
        val d2x = b.x - a.x
        val d2y = b.y - a.y
        val denom = d1x * d2y - d1y * d2x
        if (abs(denom) < 1e-9f) return p2
        val t = ((a.x - p1.x) * d2y - (a.y - p1.y) * d2x) / denom
        return Vec2(p1.x + t * d1x, p1.y + t * d1y)
    }

    fun intersectionArea(a: List<Vec2>, b: List<Vec2>): Float = area(clip(a, b))

    /** Bod uvnitř konvexního polygonu (včetně hrany). */
    fun contains(poly: List<Vec2>, p: Vec2): Boolean {
        var sign = 0
        for (i in poly.indices) {
            val c = cross(poly[i], poly[(i + 1) % poly.size], p)
            val s = if (c > 1e-6f) 1 else if (c < -1e-6f) -1 else 0
            if (s == 0) continue
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return true
    }
}
