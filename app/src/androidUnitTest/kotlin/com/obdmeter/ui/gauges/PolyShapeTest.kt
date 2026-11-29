package com.obdmeter.ui.gauges

import androidx.compose.ui.geometry.Offset
import com.obdmeter.data.PolyPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PolyShapeTest {
    @Test
    fun xyRoundTrip() {
        for ((x, y) in listOf(0.5f to -0.5f, -0.8f to 0.05f, 0f to 1f, 0.92f to -0.95f)) {
            val (x2, y2) = PolyShape.toXY(PolyShape.fromXY(x, y))
            assertEquals(x, x2, 0.01f)
            assertEquals(y, y2, 0.01f)
        }
        // 12 時 = 0°、3 時 = 90°
        assertEquals(0f, PolyShape.fromXY(0f, -1f).angle, 0.01f)
        assertEquals(90f, PolyShape.fromXY(1f, 0f).angle, 0.01f)
    }

    @Test
    fun parseAndFormat() {
        assertEquals(listOf(PolyPoint(-160f, 0.95f), PolyPoint(30.5f, 1f)), PolyShape.parse("-160:95, 30.5:100%"))
        assertNull(PolyShape.parse("-160:95"))
        assertNull(PolyShape.parse("-160:95, abc"))
        assertEquals("-160:95, 30.5:100", PolyShape.format(listOf(PolyPoint(-160f, 0.95f), PolyPoint(30.5f, 1f))))
    }

    @Test
    fun trackFollowsLength() {
        // 横一直線 (左 → 右) は、割合がそのまま横の位置になる (枠から 4% 内側に寄せる)
        val tr = PolyShape.track(listOf(PolyShape.fromXY(-1f, 0f), PolyShape.fromXY(1f, 0f)), 0f, Offset(100f, 50f), 200f, 100f, 100f)
        assertEquals(192f, tr.total, 0.5f)
        assertEquals(52f, tr.at(0.25f).first.x, 0.5f)
        // 枠の外の角があれば全体を縮めて収める
        val (hx, _) = PolyShape.half(listOf(PolyShape.fromXY(-2f, 0f), PolyShape.fromXY(1f, 0f)), 200f, 100f, 100f)
        assertEquals(48f, hx, 0.5f)
        // 向きの中心が下なら、法線は下向き
        val (p, dir) = tr.at(0.5f)
        assertEquals(1f, PolyShape.normal(p, dir, Offset(100f, 90f)).y, 0.01f)
    }

    @Test
    fun flips() {
        val pts = listOf(PolyShape.fromXY(-0.5f, 0.8f), PolyShape.fromXY(0.9f, -0.4f))
        val h = PolyShape.flipH(pts).map { PolyShape.toXY(it) }
        assertEquals(0.5f, h[0].first, 0.01f); assertEquals(0.8f, h[0].second, 0.01f)
        val v = PolyShape.flipV(pts).map { PolyShape.toXY(it) }
        assertEquals(0.9f, v[1].first, 0.01f); assertEquals(0.4f, v[1].second, 0.01f)
    }
}
