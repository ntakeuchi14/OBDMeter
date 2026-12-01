package com.obdmeter.nav

import com.obdmeter.util.nowMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** 緯度・経度 */
data class GeoPoint(val lat: Double, val lng: Double)

/** 目的地の候補 */
data class NavPlace(val name: String, val address: String, val point: GeoPoint)

/** 経路の 1 区間 (曲がる所まで) */
data class NavStep(
    val instruction: String,
    /** 曲がり方 (Routes API の maneuver。TURN_LEFT など) */
    val maneuver: String,
    val distanceM: Int,
    val start: GeoPoint,
    val end: GeoPoint,
)

/** 経路 */
data class NavRoute(
    val description: String,
    val distanceM: Int,
    val durationS: Int,
    val points: List<GeoPoint>,
    val steps: List<NavStep>,
    val hasTolls: Boolean,
)

/** 経路の探し方 */
data class RouteOptions(val avoidTolls: Boolean = false, val avoidHighways: Boolean = false)

/** 目的地の検索・経路の計算 (Android: Google の Places API・Routes API) */
expect object NavService {
    /** 使えるか (使えなければ理由) */
    fun unavailableReason(): String?
    suspend fun searchPlaces(query: String, near: GeoPoint?): List<NavPlace>
    suspend fun computeRoutes(from: GeoPoint, to: GeoPoint, options: RouteOptions): List<NavRoute>
    /** 音声で案内 */
    fun speak(text: String)
}

/** 案内中の状態 */
data class NavGuidance(
    val destination: NavPlace,
    val route: NavRoute,
    val options: RouteOptions,
    /** 今の区間 */
    val stepIndex: Int = 0,
    /** 次に曲がる所までの距離 (m) */
    val toNextM: Int = 0,
    /** 目的地までの残り (m・秒) */
    val remainingM: Int = route.distanceM,
    val remainingS: Int = route.durationS,
    val arrived: Boolean = false,
    /** 経路を探し直している */
    val rerouting: Boolean = false,
)

/** ナビゲーション: 現在地から、案内中の経路に沿って次に曲がる所・残りを計算し、外れたら探し直す */
object Navigator {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _guidance = MutableStateFlow<NavGuidance?>(null)
    /** 案内中 (null = 案内していない) */
    val guidance: StateFlow<NavGuidance?> = _guidance

    private val _location = MutableStateFlow<GeoPoint?>(null)
    /** 最後に受け取った現在地 */
    val location: StateFlow<GeoPoint?> = _location

    /** 音声で案内する */
    var voice: Boolean = true

    private var offRouteCount = 0
    private var lastReroute = 0L
    private var announced = HashSet<String>()

    fun start(dest: NavPlace, route: NavRoute, options: RouteOptions) {
        offRouteCount = 0
        announced.clear()
        _guidance.value = NavGuidance(dest, route, options)
        if (voice) NavService.speak("${dest.name} までの案内を開始します")
        _location.value?.let { onLocation(it, null) }
    }

    fun stop() {
        _guidance.value = null
    }

    /** 現在地を受け取る ([speedKmh] は残り時間の見積もり用) */
    fun onLocation(p: GeoPoint, speedKmh: Float?) {
        _location.value = p
        val g = _guidance.value ?: return
        if (g.arrived || g.rerouting) return
        val pts = g.route.points
        if (pts.size < 2) return
        val (seg, off) = nearestSegment(pts, p)
        // 目的地に着いた (40 m 以内)
        if (distance(p, g.destination.point) < 40.0 || (seg >= pts.size - 2 && off < 40.0 && distance(p, pts.last()) < 40.0)) {
            _guidance.value = g.copy(arrived = true, remainingM = 0, remainingS = 0, toNextM = 0)
            if (voice) NavService.speak("目的地に到着しました")
            scope.launch { kotlinx.coroutines.delay(15_000); if (_guidance.value?.arrived == true) stop() }
            return
        }
        // 経路から外れた (50 m 以上が 3 回続いた) → 探し直す
        if (off > 50.0) {
            offRouteCount++
            if (offRouteCount >= 3 && nowMs() - lastReroute > 15_000L) reroute(p)
            return
        }
        offRouteCount = 0
        // 経路の上の位置から、残り・次に曲がる所
        val along = alongDistance(pts, seg, p)
        val total = pathLength(pts)
        val remaining = max(0.0, total - along)
        val stepIdx = currentStep(g.route.steps, pts, along).coerceAtLeast(g.stepIndex)
        val step = g.route.steps.getOrNull(stepIdx)
        val toNext = step?.let { s -> max(0.0, alongOf(pts, s.end) - along) } ?: remaining
        val ratio = if (total > 0) remaining / total else 0.0
        val remS = (g.route.durationS * ratio).toInt()
        _guidance.value = g.copy(stepIndex = stepIdx, toNextM = toNext.toInt(), remainingM = remaining.toInt(), remainingS = remS)
        // 音声: 次の曲がり角の 300 m 手前と 50 m 手前
        val next = g.route.steps.getOrNull(stepIdx + 1)
        if (voice && next != null) {
            val key300 = "${stepIdx + 1}@300"; val key50 = "${stepIdx + 1}@50"
            if (toNext in 60.0..320.0 && announced.add(key300)) NavService.speak("およそ ${roundDist(toNext)} 先、${next.instruction}")
            else if (toNext < 60.0 && announced.add(key50)) NavService.speak(next.instruction)
        }
    }

    private fun reroute(p: GeoPoint) {
        val g = _guidance.value ?: return
        lastReroute = nowMs()
        offRouteCount = 0
        _guidance.value = g.copy(rerouting = true)
        if (voice) NavService.speak("経路を探し直します")
        scope.launch {
            val r = runCatching { NavService.computeRoutes(p, g.destination.point, g.options) }.getOrNull()?.firstOrNull()
            val cur = _guidance.value ?: return@launch
            _guidance.value = if (r != null) { announced.clear(); NavGuidance(cur.destination, r, cur.options) } else cur.copy(rerouting = false)
        }
    }

    private fun roundDist(m: Double): String = if (m >= 1000) "${(m / 100).toInt() / 10.0} キロ" else "${((m / 50).toInt() * 50).coerceAtLeast(50)} メートル"

    // ---- 地理の計算 ----

    /** 2 点の距離 (m) */
    fun distance(a: GeoPoint, b: GeoPoint): Double {
        val r = 6371000.0
        val dLat = rad(b.lat - a.lat); val dLng = rad(b.lng - a.lng)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(rad(a.lat)) * cos(rad(b.lat)) * sin(dLng / 2) * sin(dLng / 2)
        return 2 * r * asin(min(1.0, sqrt(h)))
    }

    private fun rad(d: Double) = d * PI / 180.0

    /** 点を平面に (緯度 [lat0] のあたりの m) */
    private fun xy(p: GeoPoint, lat0: Double): Pair<Double, Double> =
        rad(p.lng) * 6371000.0 * cos(rad(lat0)) to rad(p.lat) * 6371000.0

    /** 一番近い区間と、その区間までの距離 (m) */
    fun nearestSegment(pts: List<GeoPoint>, p: GeoPoint): Pair<Int, Double> {
        var best = 0; var bestD = Double.MAX_VALUE
        val (px, py) = xy(p, p.lat)
        for (i in 0 until pts.size - 1) {
            val (ax, ay) = xy(pts[i], p.lat); val (bx, by) = xy(pts[i + 1], p.lat)
            val dx = bx - ax; val dy = by - ay
            val l2 = dx * dx + dy * dy
            val t = if (l2 <= 0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / l2).coerceIn(0.0, 1.0)
            val qx = ax + dx * t - px; val qy = ay + dy * t - py
            val d = sqrt(qx * qx + qy * qy)
            if (d < bestD) { bestD = d; best = i }
        }
        return best to bestD
    }

    fun pathLength(pts: List<GeoPoint>): Double = (0 until pts.size - 1).sumOf { distance(pts[it], pts[it + 1]) }

    /** 経路の始めから、区間 [seg] の上の [p] に一番近い点までの距離 */
    fun alongDistance(pts: List<GeoPoint>, seg: Int, p: GeoPoint): Double {
        var d = 0.0
        for (i in 0 until seg) d += distance(pts[i], pts[i + 1])
        val a = pts[seg]; val b = pts[seg + 1]
        val (ax, ay) = xy(a, p.lat); val (bx, by) = xy(b, p.lat); val (px, py) = xy(p, p.lat)
        val dx = bx - ax; val dy = by - ay
        val l2 = dx * dx + dy * dy
        val t = if (l2 <= 0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / l2).coerceIn(0.0, 1.0)
        return d + distance(a, b) * t
    }

    /** 経路の上での点 [q] の位置 (始めからの距離) */
    private fun alongOf(pts: List<GeoPoint>, q: GeoPoint): Double {
        val (seg, _) = nearestSegment(pts, q)
        return alongDistance(pts, seg, q)
    }

    /** 経路の上の位置 [along] がどの区間か */
    private fun currentStep(steps: List<NavStep>, pts: List<GeoPoint>, along: Double): Int {
        var acc = 0.0
        for ((i, s) in steps.withIndex()) {
            acc += s.distanceM
            if (along < acc - 5) return i
        }
        return max(0, steps.size - 1)
    }

    /** Google のエンコードされた折れ線を点の並びに */
    fun decodePolyline(s: String): List<GeoPoint> {
        val out = ArrayList<GeoPoint>()
        var i = 0; var lat = 0; var lng = 0
        while (i < s.length) {
            var shift = 0; var result = 0; var b: Int
            do { b = s[i++].code - 63; result = result or ((b and 0x1f) shl shift); shift += 5 } while (b >= 0x20 && i < s.length)
            lat += if (result and 1 != 0) (result shr 1).inv() else result shr 1
            shift = 0; result = 0
            do { b = s[i++].code - 63; result = result or ((b and 0x1f) shl shift); shift += 5 } while (b >= 0x20 && i < s.length)
            lng += if (result and 1 != 0) (result shr 1).inv() else result shr 1
            out += GeoPoint(lat / 1e5, lng / 1e5)
        }
        return out
    }

    /** 距離の表示 */
    fun formatDistance(m: Int): String = if (m >= 1000) "${(m / 100) / 10.0} km" else "${(m / 10) * 10} m"

    /** 時間の表示 */
    fun formatDuration(s: Int): String {
        val h = s / 3600; val mi = (s % 3600 + 59) / 60
        return if (h > 0) "${h} 時間 ${mi} 分" else "${mi} 分"
    }

    /** 曲がり方の向き (度。0 = まっすぐ、-90 = 左、90 = 右、180 = U ターン) */
    fun maneuverAngle(m: String): Float = when {
        m.contains("UTURN") -> 180f
        m.contains("SHARP_LEFT") -> -135f
        m == "TURN_LEFT" -> -90f
        m.contains("LEFT") -> -45f
        m.contains("SHARP_RIGHT") -> 135f
        m == "TURN_RIGHT" -> 90f
        m.contains("RIGHT") -> 45f
        else -> 0f
    }
}
