package com.obdmeter.ui.gauges

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import com.obdmeter.core.PidDef
import com.obdmeter.data.PolyPoint
import com.obdmeter.util.format
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 折れ線メーターの形。目盛りの通り道を、角 ([PolyPoint]: 中心から見た角度と距離) をつないだ折れ線にする
 * (BMW のデジタルメーター風)。角度は 12 時 = 0°・時計回り、距離はメーターの枠の端 = 1 (横は幅、縦は高さの半分が 1)
 */
internal object PolyShape {
    /** よく使う形 */
    enum class Preset(val label: String, val xy: List<Pair<Float, Float>>) {
        BMW_LEFT("BMW 風 (左・速度)", listOf(-0.2f to 0.95f, -0.65f to 0.8f, -0.9f to 0.05f, -0.15f to -0.85f, 0.95f to -0.98f)),
        BMW_RIGHT("BMW 風 (右・回転)", listOf(0.2f to 0.95f, 0.65f to 0.8f, 0.9f to 0.05f, 0.15f to -0.85f, -0.95f to -0.98f)),
        HEXAGON("六角形", listOf(-0.45f to 0.9f, -0.95f to 0f, -0.45f to -0.9f, 0.45f to -0.9f, 0.95f to 0f, 0.45f to 0.9f)),
        ARCH("台形", listOf(-0.95f to 0.85f, -0.6f to -0.8f, 0.6f to -0.8f, 0.95f to 0.85f)),
        LINE("横一直線", listOf(-0.95f to 0.3f, 0.95f to 0.3f)),
        ;

        val points: List<PolyPoint> get() = xy.map { (x, y) -> fromXY(x, y) }
    }

    /** 中心からの位置 (x, y: 枠の端 = ±1) → 角度と距離 */
    fun fromXY(x: Float, y: Float): PolyPoint {
        val a = Math_toDegrees(atan2(x.toDouble(), (-y).toDouble())).toFloat()
        return PolyPoint(round1(a), round3(sqrt(x * x + y * y)))
    }

    /** 角度と距離 → 中心からの位置 (x, y: 枠の端 = ±1) */
    fun toXY(p: PolyPoint): Pair<Float, Float> {
        val r = com.obdmeter.util.toRadians((p.angle - 90f).toDouble())
        return (cos(r) * p.dist).toFloat() to (sin(r) * p.dist).toFloat()
    }

    private fun Math_toDegrees(r: Double) = r * 180.0 / kotlin.math.PI
    private fun round1(v: Float) = kotlin.math.round(v * 10f) / 10f
    private fun round3(v: Float) = kotlin.math.round(v * 1000f) / 1000f

    /** 左右反転 (角度を 12 時をはさんで反対へ) */
    fun flipH(points: List<PolyPoint>): List<PolyPoint> = points.map { it.copy(angle = norm(-it.angle)) }

    /** 上下反転 (角度を 3 時をはさんで反対へ) */
    fun flipV(points: List<PolyPoint>): List<PolyPoint> = points.map { it.copy(angle = norm(180f - it.angle)) }

    /** 角度を -180〜180 にそろえる */
    private fun norm(a: Float): Float {
        var v = a % 360f
        if (v > 180f) v -= 360f
        if (v <= -180f) v += 360f
        return round1(v)
    }

    /** 手入力用の文字 ("角度:距離%" をカンマ区切り) */
    fun format(points: List<PolyPoint>): String = points.joinToString(", ") { p ->
        "${trim(p.angle)}:${trim(p.dist * 100f)}"
    }

    // Web では Float の文字が長くなる (-167.6999…) ので、小数 1 桁で整える
    private fun trim(v: Float): String = "%.1f".format(v.toDouble()).removeSuffix(".0").let { if (it == "-0") "0" else it }

    /** 手入力を読む ("-160:95, -120:90, …")。2 点未満・読めないときは null */
    fun parse(text: String): List<PolyPoint>? {
        val parts = text.split(',', '、', '\n', ';').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        return parts.map { s ->
            val ab = s.split(':', '：', ' ').map { it.trim().removeSuffix("%").removeSuffix("°") }.filter { it.isNotEmpty() }
            if (ab.size != 2) return null
            val a = ab[0].toFloatOrNull() ?: return null
            val d = ab[1].toFloatOrNull() ?: return null
            if (d <= 0f || d > 300f) return null
            PolyPoint(a, d / 100f)
        }
    }

    /** 折れ線を細かい点の並びにしたもの (角は丸める)。[len] は始点からの長さ */
    class Track(val xs: FloatArray, val ys: FloatArray, val len: FloatArray) {
        val total: Float get() = len.last()
        val size: Int get() = xs.size

        /** 始点からの割合 [t] (0〜1) の位置と、その位置の向き (単位ベクトル) */
        fun at(t: Float): Pair<Offset, Offset> {
            val target = t.coerceIn(0f, 1f) * total
            var i = 1
            while (i < size - 1 && len[i] < target) i++
            val seg = (len[i] - len[i - 1]).coerceAtLeast(1e-6f)
            val k = ((target - len[i - 1]) / seg).coerceIn(0f, 1f)
            val x = xs[i - 1] + (xs[i] - xs[i - 1]) * k
            val y = ys[i - 1] + (ys[i] - ys[i - 1]) * k
            val dx = xs[i] - xs[i - 1]; val dy = ys[i] - ys[i - 1]
            val l = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-6f)
            return Offset(x, y) to Offset(dx / l, dy / l)
        }

        /** 始点から [t0]〜[t1] の部分の点 (法線方向に [off] ずらす。法線は [aim] の側) */
        fun points(t0: Float, t1: Float, off: Float, aim: Offset): List<Offset> {
            if (t1 <= t0) return emptyList()
            val a = t0 * total; val b = t1 * total
            val out = ArrayList<Offset>()
            val (p0, d0) = at(t0)
            out += p0 + normal(p0, d0, aim) * off
            for (i in 0 until size) if (len[i] > a && len[i] < b) {
                val j = (i + 1).coerceAtMost(size - 1); val h = (i - 1).coerceAtLeast(0)
                val dx = xs[j] - xs[h]; val dy = ys[j] - ys[h]
                val l = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-6f)
                val p = Offset(xs[i], ys[i])
                out += p + normal(p, Offset(dx / l, dy / l), aim) * off
            }
            val (p1, d1) = at(t1)
            out += p1 + normal(p1, d1, aim) * off
            return out
        }
    }

    /** 向き [dir] に直角で、[aim] (針の軸) の側を向く単位ベクトル */
    fun normal(p: Offset, dir: Offset, aim: Offset): Offset {
        val n = Offset(-dir.y, dir.x)
        val to = aim - p
        return if (n.x * to.x + n.y * to.y >= 0f) n else -n
    }

    /**
     * 角の位置 x・y (枠の端 = ±1) に掛ける長さ (横, 縦)。線・目盛りが枠からはみ出さないよう少し内側に寄せ、
     * 角が枠の外 (距離 100% 超え) にあるときは形を保ったまま全体を縮めて枠に収める
     */
    fun half(points: List<PolyPoint>, w: Float, h: Float, d: Float): Pair<Float, Float> {
        val inset = d * 0.04f
        val hw = (w / 2f - inset).coerceAtLeast(1f)
        val hh = (h / 2f - inset).coerceAtLeast(1f)
        var mx = 0f; var my = 0f
        for (p in points) { val (x, y) = toXY(p); mx = max(mx, kotlin.math.abs(x)); my = max(my, kotlin.math.abs(y)) }
        val k = min(1f, min(if (mx > 0f) 1f / mx else 1f, if (my > 0f) 1f / my else 1f))
        return hw * k to hh * k
    }

    /** 枠 ([w]×[h]、中心 [c]) の中の折れ線。[round] は角の丸め (短い方の辺の長さ [d] に対する比率) */
    fun track(points: List<PolyPoint>, round: Float, c: Offset, w: Float, h: Float, d: Float): Track {
        val (hx, hy) = half(points, w, h, d)
        val v = points.map { p -> toXY(p).let { (x, y) -> Offset(c.x + x * hx, c.y + y * hy) } }
        val pts = ArrayList<Offset>()
        if (v.isEmpty()) return Track(floatArrayOf(c.x, c.x), floatArrayOf(c.y, c.y), floatArrayOf(0f, 0f))
        pts += v[0]
        for (i in 1 until v.size - 1) {
            val a = v[i - 1]; val p = v[i]; val b = v[i + 1]
            val la = (a - p).getDistance(); val lb = (b - p).getDistance()
            val r = min(round * d, min(la, lb) * 0.5f)
            if (r < 0.5f || la < 1e-3f || lb < 1e-3f) { pts += p; continue }
            val p1 = p + (a - p) * (r / la)
            val p2 = p + (b - p) * (r / lb)
            // 角を 2 次ベジェで丸める
            for (k in 0..10) {
                val t = k / 10f; val u = 1f - t
                pts += Offset(u * u * p1.x + 2 * u * t * p.x + t * t * p2.x, u * u * p1.y + 2 * u * t * p.y + t * t * p2.y)
            }
        }
        if (v.size > 1) pts += v.last()
        // 長い辺は細かく分ける (法線をなめらかにつなぐため)
        val dense = ArrayList<Offset>()
        dense += pts[0]
        for (i in 1 until pts.size) {
            val a = pts[i - 1]; val b = pts[i]
            val n = max(1, ((b - a).getDistance() / (d * 0.03f).coerceAtLeast(1f)).toInt())
            for (k in 1..n) dense += a + (b - a) * (k / n.toFloat())
        }
        val xs = FloatArray(dense.size) { dense[it].x }
        val ys = FloatArray(dense.size) { dense[it].y }
        val len = FloatArray(dense.size)
        for (i in 1 until dense.size) len[i] = len[i - 1] + (dense[i] - dense[i - 1]).getDistance()
        if (dense.size == 1) return Track(floatArrayOf(xs[0], xs[0]), floatArrayOf(ys[0], ys[0]), floatArrayOf(0f, 0f))
        return Track(xs, ys, len)
    }
}

/**
 * 折れ線メーター: 目盛りが折れ線に沿って並び、針は折れ線の上を動く。現在値までの帯が内側へ向かって光る
 * (BMW のデジタルメーター風)。数値の表示は別の部品で置く
 */
@Composable
fun PolyGauge(
    def: PidDef,
    value: Double?,
    unsupported: Boolean,
    look: GaugeLook,
    image: ImageBitmap?,
    modifier: Modifier = Modifier,
    fonts: GaugeFontSet,
    peak: Double? = null,
    peakReturn: Float = 0f,
) {
    val tm = rememberTextMeasurer()
    val warp = look.scaleWarp
    val f = ScaleWarp.warp(warp, animated(def, if (unsupported) null else value, look.smoothing))
    val warn = isWarn(def, value)
    // 重い部分は絵にして使い回す: 動かない部分 (帯の全体・外枠・目盛り・数字) と、光った帯 (現在値の位置で切り抜いて使う)
    val fxTrack = remember { FxLayer("poly-track") }
    val fxStatic = remember { FxLayer("poly-static") }
    val fxLit = remember { FxLayer("poly-lit") }
    val trackCache = remember { arrayOfNulls<Any>(2) }
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val d = min(w, h)
        drawFace(look)
        image?.let { drawImageFit(it, Offset(w / 2 + w * look.imageOffsetX, h / 2 + h * look.imageOffsetY), max(w, h) * look.imageScale, look.imageFilter(), look.imageGlowSpec(kotlin.math.min(w, h))) }
        val c = Offset(w / 2f, h / 2f)
        // 針の軸 (針と帯・目盛りの向きを決める)
        val aim = Offset(c.x + w * look.pivotX, c.y + h * look.pivotY)
        // 折れ線 (形と大きさが変わったときだけ作り直す)
        val trKey = listOf(look.polyPoints, look.polyRound, w, h)
        val tr = if (trackCache[0] == trKey) trackCache[1] as PolyShape.Track
            else PolyShape.track(look.polyPoints, look.polyRound, c, w, h, d).also { trackCache[0] = trKey; trackCache[1] = it }
        fun wf(v: Double): Float = ScaleWarp.warp(warp, fraction(def, v))
        fun path(pts: List<Offset>) = Path().apply { pts.firstOrNull()?.let { moveTo(it.x, it.y) }; for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y) }

        // 帯: 折れ線から内側へ、だんだん薄くなる光 (全体は薄く、現在値まではメーターの色で)
        val band = d * look.polyBand
        // 層を細かく重ねて、なめらかに薄くする
        val layers = 24
        val step = band / layers
        fun DrawScope.drawBand(t0: Float, t1: Float, color: Color, strength: Float) {
            if (t1 <= t0 || band <= 0f) return
            for (k in 0 until layers) {
                val a = (1f - k / layers.toFloat()).let { it * it } * strength * 0.45f
                if (a <= 0.002f) continue
                drawPath(path(tr.points(t0, t1, step * (k + 0.5f), aim)), color.copy(alpha = (color.alpha * a).coerceIn(0f, 1f)),
                    style = Stroke(step * 2.2f, join = StrokeJoin.Round))
            }
        }
        val accent = if (warn) GaugeColors.Warn else look.accent
        val lw = d * 0.008f * look.polyLine

        val staticKey = listOf(look.copy(polyShowPoints = false), def.min, def.max, fonts.label, aim)
        // 帯の全体 (薄く)
        if (look.showTrack && band > 0f) fxTrack.draw(this, staticKey) {
            drawBand(0f, 1f, look.trackColor ?: look.accent.copy(alpha = 0.35f), look.polyBandStrength * 0.6f)
        }
        // 現在値までの帯: 光った帯の絵を、始点から現在値までの形で切り抜いて描く
        if (look.showValueArc && f > 0.0005f && band > 0f) {
            val outer = tr.points(0f, f, -step * 3f, aim)
            val inner = tr.points(0f, f, band + step * 3f, aim)
            val region = Path().apply {
                moveTo(outer[0].x, outer[0].y)
                for (i in 1 until outer.size) lineTo(outer[i].x, outer[i].y)
                for (i in inner.indices.reversed()) lineTo(inner[i].x, inner[i].y)
                close()
            }
            clipPath(region) {
                fxLit.draw(this, listOf(look.copy(polyShowPoints = false), accent, aim)) { drawBand(0f, 1f, accent, look.polyBandStrength) }
            }
        }
        // 動かない部分 (外枠・目盛り・数字)
        fxStatic.draw(this, staticKey) {
            // 外枠の線
            if (lw > 0f) {
                val all = path(tr.points(0f, 1f, 0f, aim))
                if (look.scaleGlow > 0f) drawPath(all, look.tickColor.copy(alpha = 0.35f * look.scaleGlow), style = Stroke(lw + d * 0.02f * look.scaleGlow, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(all, look.tickColor, style = Stroke(lw, cap = StrokeCap.Round, join = StrokeJoin.Round))
                look.redZone?.let { z ->
                    val s = wf(z.start); val e = wf(z.endInclusive)
                    if (e > s) drawPath(path(tr.points(s, e, -lw, aim)), look.redZoneColor, style = Stroke(lw * 3f, join = StrokeJoin.Round))
                }
            }
            // 目盛りと数字 (折れ線に直角、内側へ)
            val scale = TickScale.of(def.min, def.max, look.majorDivisions)
            val majors = ScaleWarp.majors(def.min, def.max, look.majorDivisions)
            val majorLen = d * 0.05f * look.majorTickLength
            val minorLen = d * 0.025f * look.minorTickLength
            val labelSize = d * 0.07f * look.labelSize
            fun tickAt(t: Float, len: Float, width: Float) {
                val (p, dir) = tr.at(t)
                val n = PolyShape.normal(p, dir, aim)
                drawLine(look.tickColor, p, p + n * len, width, cap = StrokeCap.Butt)
            }
            if (look.showTicks) {
                for ((i, v) in majors.withIndex()) {
                    tickAt(wf(v), majorLen, d * 0.01f)
                    val next = majors.getOrNull(i + 1) ?: continue
                    for (k in 1..look.minorDivisions) {
                        val mv = v + (next - v) * k / (look.minorDivisions + 1)
                        tickAt(wf(mv), minorLen, d * 0.006f)
                    }
                }
            }
            if (look.showLabels) {
                // 最大値が切れ目に来ないとき、最大値の数字と近すぎる 1 つ前の数字は出さない (最大値の数字は残す)
                val regular = scale.values(def.max)
                val skip = if (majors.size > regular.size && regular.isNotEmpty() && def.max - regular.last() < scale.step * 0.5) regular.last() else null
                for (v in majors) {
                    if (v == skip) continue
                    val (p, dir) = tr.at(wf(v))
                    val n = PolyShape.normal(p, dir, aim)
                    val r = (if (look.showTicks) majorLen else d * 0.03f) + labelSize * 0.75f + d * look.labelGap
                    drawCenteredGlowText(tm, scale.label(v), p + n * r,
                        TextStyle(color = look.labelColor, fontFamily = fonts.label, fontSize = labelSize.toSp()), look.scaleGlow, labelSize)
                }
            }
        }

        // 編集中: 角と針の向きの中心に印
        if (look.polyShowPoints) {
            val (hx, hy) = PolyShape.half(look.polyPoints, w, h, d)
            for (p in look.polyPoints) {
                val (x, y) = PolyShape.toXY(p)
                val o = Offset(c.x + x * hx, c.y + y * hy)
                drawCircle(Color.White.copy(alpha = 0.85f), d * 0.025f, o, style = Stroke(d * 0.006f))
                drawCircle(Color(0xFF2F9BFF).copy(alpha = 0.6f), d * 0.018f, o)
            }
            drawCircle(Color.White.copy(alpha = 0.6f), d * 0.012f, aim)
        }

        // 最大値の位置 (描く時間が過ぎたら、今の針の位置へゆっくり戻す)
        val pf = peak?.let { val p0 = wf(it); p0 + (f - p0) * peakReturn }
        // 針の形 (折れ線の上の位置 [t] から針の軸の方へ)
        fun needle(t: Float, lenMul: Float, widthMul: Float, color: Color, glow: Float) {
            val (p, dir) = tr.at(t)
            val n = PolyShape.normal(p, dir, aim)
            // 直角: 折れ線に直角 (内側) へ。そうでなければ針・目盛りの向きの中心へ
            val to = if (look.polyNeedlePerpendicular) n else (aim - p).let { v -> val l = v.getDistance(); if (l < 1e-3f) n else v / l }
            val a = p - to * (d * 0.02f)
            val b = p + to * (d * 0.2f * lenMul)
            val nw = d * 0.014f * widthMul
            if (glow > 0f) {
                drawLine(color.copy(alpha = 0.25f * glow), a, b, nw + d * 0.03f * glow, cap = StrokeCap.Round)
                drawLine(color.copy(alpha = 0.45f * glow), a, b, nw + d * 0.012f * glow, cap = StrokeCap.Round)
            }
            drawLine(color, a, b, nw, cap = StrokeCap.Round)
        }
        // 最大値の印: 外枠の外側から内側へ向いた三角形
        if (pf != null && look.peakMark) {
            val (p, dir) = tr.at(pf)
            val n = PolyShape.normal(p, dir, aim)
            val half = d * 0.022f
            val tip = p + n * (d * 0.01f)
            val base = p - n * (d * 0.035f)
            drawPath(Path().apply {
                moveTo(tip.x, tip.y)
                lineTo(base.x + dir.x * half, base.y + dir.y * half)
                lineTo(base.x - dir.x * half, base.y - dir.y * half)
                close()
            }, look.peakColor)
        }
        // 最大値の針 (本当の針の 1 つ奥)
        if (pf != null && look.peakNeedle && !unsupported) {
            needle(pf, look.needleLength * look.peakNeedleLength, look.needleWidth * look.peakNeedleWidth, look.peakNeedleColor, 0f)
        }
        // 最大値を数字で (中心から、ずれは短い方の辺に対する割合)
        if (peak != null && look.showPeakValue) {
            drawCenteredText(tm, "MAX " + def.format(peak), Offset(aim.x + d * look.peakTextX, aim.y + d * look.peakTextY),
                TextStyle(color = look.peakTextColor, fontSize = (d * 0.05f * look.peakTextSize).toSp(), fontFamily = fonts.value))
        }

        // 針: 折れ線の上の現在値の位置から、針の軸の方へ
        if (look.showNeedle && !unsupported) {
            needle(f, look.needleLength, look.needleWidth, if (warn) GaugeColors.Warn else look.needleColor, look.needleGlow)
        }
    }
}
