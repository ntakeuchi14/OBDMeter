package com.obdmeter.nav

import org.junit.Assert.assertEquals
import org.junit.Test

class NavigatorTest {
    @Test
    fun decodesGooglePolyline() {
        val p = Navigator.decodePolyline("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertEquals(3, p.size)
        assertEquals(38.5, p[0].lat, 1e-5); assertEquals(-120.2, p[0].lng, 1e-5)
        assertEquals(40.7, p[1].lat, 1e-5); assertEquals(-120.95, p[1].lng, 1e-5)
        assertEquals(43.252, p[2].lat, 1e-5); assertEquals(-126.453, p[2].lng, 1e-5)
    }

    @Test
    fun nearestSegmentAndAlongDistance() {
        // 東へ 2 区間 (約 100 m ずつ)
        val a = GeoPoint(35.0, 139.0); val b = GeoPoint(35.0, 139.0011); val c = GeoPoint(35.0, 139.0022)
        val pts = listOf(a, b, c)
        val p = GeoPoint(35.0002, 139.0016) // 2 つ目の区間の少し北
        val (seg, off) = Navigator.nearestSegment(pts, p)
        assertEquals(1, seg)
        assertEquals(22.0, off, 3.0)
        val along = Navigator.alongDistance(pts, seg, p)
        assertEquals(Navigator.distance(a, GeoPoint(35.0, 139.0016)), along, 2.0)
    }

    @Test
    fun formats() {
        assertEquals("1.2 km", Navigator.formatDistance(1234))
        assertEquals("350 m", Navigator.formatDistance(356))
        assertEquals("1 時間 5 分", Navigator.formatDuration(3900))
        assertEquals(-90f, Navigator.maneuverAngle("TURN_LEFT"), 0f)
        assertEquals(45f, Navigator.maneuverAngle("TURN_SLIGHT_RIGHT"), 0f)
    }
}
