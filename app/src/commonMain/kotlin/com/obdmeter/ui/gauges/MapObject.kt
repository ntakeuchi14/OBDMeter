package com.obdmeter.ui.gauges

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import com.obdmeter.ui.NavMap
import com.obdmeter.ui.MapOptions
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.obdmeter.util.nowMs
import kotlin.math.max

/** 地図のボタンを出す合図 (ダッシュボードで地図をタップしたとき。キーはメーター) */
internal object MapControls {
    val shownAt = mutableStateMapOf<String, Long>()
    fun show(id: String) { shownAt[id] = nowMs() }
}

/** 速度 (km/h) からズーム・傾き (遅いとき〜速いときをなめらかにつなぐ) */
internal fun autoCamera(look: GaugeLook, speedKmh: Float?): Pair<Float, Float> {
    if (!look.mapAuto) return look.mapZoom to look.mapTilt
    val v = speedKmh ?: 0f
    val lo = look.mapSlowSpeed; val hi = max(look.mapFastSpeed, lo + 1f)
    val t = ((v - lo) / (hi - lo)).coerceIn(0f, 1f)
    val k = t * t * (3f - 2f * t)
    return (look.mapSlowZoom + (look.mapFastZoom - look.mapSlowZoom) * k) to (look.mapSlowTilt + (look.mapFastTilt - look.mapSlowTilt) * k)
}

/**
 * 地図オブジェクト: 現在地を中心にした地図 (カーナビのように進行方向が上)。
 * 中心に現在地の矢印を描き、設定に応じて左右・上下の端をフェードアウトさせる。
 * ズーム・傾きはふだん速度で自動。タップで出るボタンか 2 本指 (つまむ = ズーム、上下 = 傾き) で上書きでき、
 * しばらくさわらなければ自動に戻る
 */
@Composable
internal fun MapObject(look: GaugeLook, modifier: Modifier, id: String? = null, interactive: Boolean = false) {
    // 上書き (null = 自動・設定の値)
    var override by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var touchedAt by remember { mutableStateOf(0L) }
    var lastAuto by remember { mutableStateOf(autoCamera(look, null)) }
    fun current() = override ?: lastAuto
    fun set(z: Float, t: Float) {
        override = z.coerceIn(3f, 21f) to t.coerceIn(0f, 67f)
        touchedAt = nowMs()
    }
    // しばらくさわらなければ自動に戻す
    LaunchedEffect(touchedAt, look.mapOverrideSec) {
        if (override == null || look.mapOverrideSec <= 0f) return@LaunchedEffect
        kotlinx.coroutines.delay((look.mapOverrideSec * 1000).toLong())
        override = null
    }
    // ボタン: 地図をタップしたら 4 秒出す (さわっている間は出したまま)
    val shownAt = id?.let { MapControls.shownAt[it] } ?: 0L
    var controlsVisible by remember { mutableStateOf(false) }
    LaunchedEffect(shownAt, touchedAt) {
        val last = max(shownAt, touchedAt)
        if (last == 0L || !interactive || !look.mapControls) { controlsVisible = false; return@LaunchedEffect }
        val left = last + 4000L - nowMs()
        controlsVisible = left > 0
        if (left > 0) { kotlinx.coroutines.delay(left); controlsVisible = false }
    }
    val options = MapOptions(look.mapDark, look.mapTraffic, look.mapType, look.mapBuildings, look.mapLabels)
    Box(
        modifier.then(
            // 2 本指: つまむとズーム、上下になぞると傾き (1 本指はダッシュボードのタップなどに任せる)
            if (interactive) Modifier.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Main)
                        val pressed = e.changes.filter { it.pressed }
                        if (pressed.size < 2) continue
                        val a = pressed[0]; val b = pressed[1]
                        val dist = (a.position - b.position).getDistance()
                        val prevDist = (a.previousPosition - b.previousPosition).getDistance()
                        val dy = ((a.position.y - a.previousPosition.y) + (b.position.y - b.previousPosition.y)) / 2f
                        val (z, t) = current()
                        var nz = z; var nt = t
                        if (prevDist > 1f && dist > 1f) nz = z + kotlin.math.ln(dist / prevDist) / kotlin.math.ln(2f)
                        // 2 本指をそろえて上へ = 傾ける (Google マップと同じ向き)
                        if (kotlin.math.abs(dist - prevDist) < 6f) nt = t - dy * 0.25f
                        if (nz != z || nt != t) set(nz, nt)
                        e.changes.forEach { it.consume() }
                    }
                }
            } else Modifier
        )
    ) {
        NavMap(options, { speed -> autoCamera(look, speed).also { lastAuto = it }.let { override ?: it } }, listOf(override, look), Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            // フェード: 端の色から透明へ (地図の端をページの背景になじませる)
            val fc = look.mapFadeColor
            clipRect {
                if (look.mapFadeH) {
                    val fw = w * look.mapFadeWidth
                    drawRect(Brush.horizontalGradient(listOf(fc, fc.copy(alpha = 0f)), 0f, fw), Offset.Zero, Size(fw, h))
                    drawRect(Brush.horizontalGradient(listOf(fc.copy(alpha = 0f), fc), w - fw, w), Offset(w - fw, 0f), Size(fw, h))
                }
                if (look.mapFadeV) {
                    val fh = h * look.mapFadeWidth
                    drawRect(Brush.verticalGradient(listOf(fc, fc.copy(alpha = 0f)), 0f, fh), Offset.Zero, Size(w, fh))
                    drawRect(Brush.verticalGradient(listOf(fc.copy(alpha = 0f), fc), h - fh, h), Offset(0f, h - fh), Size(w, fh))
                }
            }
            // 現在地の矢印 (進行方向が上なので、いつも上向き)
            val r = minOf(w, h) * 0.05f * look.mapArrowSize
            val c = Offset(w / 2f, h / 2f)
            val arrow = Path().apply {
                moveTo(c.x, c.y - r)
                lineTo(c.x + r * 0.75f, c.y + r * 0.8f)
                lineTo(c.x, c.y + r * 0.35f)
                lineTo(c.x - r * 0.75f, c.y + r * 0.8f)
                close()
            }
            drawCircle(look.mapArrowColor.copy(alpha = 0.18f), r * 1.8f, c)
            drawPath(arrow, look.mapArrowColor)
            drawPath(arrow, Color.White, style = Stroke(r * 0.12f))
        }
        if (controlsVisible) {
            androidx.compose.foundation.layout.Row(Modifier.align(Alignment.TopCenter).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MapButton("＋") { val (z, t) = current(); set(z + 1f, t) }
                MapButton("－") { val (z, t) = current(); set(z - 1f, t) }
                // 傾き: 真上 → 斜め → 強めの斜め
                MapButton("傾") { val (z, t) = current(); set(z, when { t < 15f -> 30f; t < 45f -> 60f; else -> 0f }) }
                if (override != null) MapButton("自動") { override = null; touchedAt = nowMs() }
            }
        }
    }
}

@Composable
private fun MapButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).background(Color(0xCC1B2128), RoundedCornerShape(8.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Color.White, fontSize = if (label.length > 1) 11.sp else 18.sp) }
}
