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
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.layout.onSizeChanged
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

/**
 * iDrive などでの地図の操作 (地図操作モード)。モードの間、表示中の地図は [commands] に従って拡大縮小・移動する
 */
object MapInput {
    sealed class Command {
        /** ズームを [steps] 段変える */
        data class Zoom(val steps: Float) : Command()
        /** 地図を動かす (地図の幅・高さに対する比率。+ = 右・下の方を見る) */
        data class Pan(val fx: Float, val fy: Float) : Command()
        /** 現在地に戻す */
        data object Recenter : Command()
    }
    /** 地図操作モード中 */
    val mode = kotlinx.coroutines.flow.MutableStateFlow(false)
    private val _commands = kotlinx.coroutines.flow.MutableSharedFlow<Command>(extraBufferCapacity = 64)
    val commands: kotlinx.coroutines.flow.SharedFlow<Command> = _commands
    fun send(c: Command) { _commands.tryEmit(c) }
}

/** 地図ごとの操作の状態 (現在地に追従しているか、動かした量) */
class MapControl {
    /** 現在地に追従している (false = 指や iDrive で動かした) */
    var follow by mutableStateOf(true)
    /** 地図を動かす量 (px。+ = 右・下の方を見る) と、なめらかに動かすか (iDrive など。指はそのまま) */
    data class Pan(val d: Offset, val animate: Boolean)
    private val _pans = kotlinx.coroutines.flow.MutableSharedFlow<Pan>(extraBufferCapacity = 128)
    val pans: kotlinx.coroutines.flow.SharedFlow<Pan> = _pans
    fun pan(d: Offset, animate: Boolean = false) { follow = false; _pans.tryEmit(Pan(d, animate)) }
}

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
    val options = MapOptions(look.mapDark, look.mapTraffic, look.mapType, look.mapBuildings)
    val control = remember { MapControl() }
    var boxSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val mapMode by MapInput.mode.collectAsState()
    // iDrive などからの操作 (地図操作モード)
    LaunchedEffect(control) {
        MapInput.commands.collect { c ->
            when (c) {
                is MapInput.Command.Zoom -> { val (z, t) = current(); set(z + c.steps, t) }
                is MapInput.Command.Pan -> { control.pan(Offset(c.fx * boxSize.width, c.fy * boxSize.height), animate = true); touchedAt = nowMs() }
                MapInput.Command.Recenter -> { control.follow = true; override = null }
            }
        }
    }
    // 動かした地図は、しばらくさわらなければ現在地に戻す (地図操作モードの間は戻さない)
    LaunchedEffect(touchedAt, control.follow, mapMode, look.mapOverrideSec) {
        if (control.follow || mapMode || look.mapOverrideSec <= 0f) return@LaunchedEffect
        kotlinx.coroutines.delay((look.mapOverrideSec * 1000).toLong())
        control.follow = true
    }
    Box(
        modifier.onSizeChanged { boxSize = it }.then(
            // 1 本指: なぞると地図を動かす (動かさずに離したタップは、ダッシュボードのタップに任せる)
            // 2 本指: つまむとズーム、上下になぞると傾き
            if (interactive) Modifier.pointerInput(Unit) {
                awaitPointerEventScope {
                    var dragging = false
                    var moved = Offset.Zero
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Main)
                        val pressed = e.changes.filter { it.pressed }
                        if (pressed.isEmpty()) { dragging = false; moved = Offset.Zero; continue }
                        if (pressed.size == 1) {
                            val ch = pressed[0]
                            val d = ch.position - ch.previousPosition
                            if (!dragging) {
                                moved += d
                                if (moved.getDistance() > viewConfiguration.touchSlop) dragging = true
                            }
                            if (dragging) {
                                // 指で引いた向きと反対の方を見る
                                control.pan(-d)
                                touchedAt = nowMs()
                                ch.consume()
                            }
                            continue
                        }
                        dragging = true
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
        NavMap(options, { speed -> autoCamera(look, speed).also { lastAuto = it }.let { override ?: it } }, listOf(override, look), control, Modifier.fillMaxSize())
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
            if (control.follow) {
                drawCircle(look.mapArrowColor.copy(alpha = 0.18f), r * 1.8f, c)
                drawPath(arrow, look.mapArrowColor)
                drawPath(arrow, Color.White, style = Stroke(r * 0.12f))
            } else {
                // 動かしている間は中心に十字 (現在地は地図の上の青い点)
                drawLine(Color.White.copy(alpha = 0.8f), Offset(c.x - r, c.y), Offset(c.x + r, c.y), r * 0.1f)
                drawLine(Color.White.copy(alpha = 0.8f), Offset(c.x, c.y - r), Offset(c.x, c.y + r), r * 0.1f)
            }
            // 地図操作モード中は枠を光らせる
            if (mapMode && interactive) {
                drawRect(Color(0xFF2F9BFF).copy(alpha = 0.35f), style = Stroke(minOf(w, h) * 0.03f))
                drawRect(Color(0xFF2F9BFF), style = Stroke(minOf(w, h) * 0.008f))
            }
        }
        if (mapMode && interactive) {
            Text(
                "地図操作中  回す: 拡大・縮小 / 倒す: 移動 / 押す: 終了",
                color = Color.White, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(6.dp).background(Color(0xCC1B2128), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
            )
        } else if (!control.follow && interactive) {
            // 動かした地図を現在地に戻す
            Box(Modifier.align(Alignment.BottomCenter).padding(6.dp)) { MapButton("現在地") { control.follow = true; touchedAt = nowMs() } }
        }
        // ナビゲーション中: 上に次に曲がる所、下に残り
        val guidance by com.obdmeter.nav.Navigator.guidance.collectAsState()
        guidance?.let { g -> NavBanner(g, Modifier.align(Alignment.TopStart).padding(6.dp)) }
        if (controlsVisible) {
            androidx.compose.foundation.layout.Row(
                Modifier.align(Alignment.TopCenter).padding(start = 6.dp, end = 6.dp, bottom = 6.dp, top = if (guidance != null) 64.dp else 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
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


/** ナビゲーションの案内 (次に曲がる所の矢印・距離・案内文と、目的地までの残り) */
@Composable
private fun NavBanner(g: com.obdmeter.nav.NavGuidance, modifier: Modifier) {
    val nav = com.obdmeter.nav.Navigator
    val next = g.route.steps.getOrNull(g.stepIndex + 1)
    androidx.compose.foundation.layout.Row(
        modifier.background(Color(0xE61B2128), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!g.arrived && !g.rerouting) {
            val angle = nav.maneuverAngle(next?.maneuver ?: "STRAIGHT")
            Canvas(Modifier.size(36.dp)) {
                // 曲がる向きの矢印 (下から伸びて、曲がる方へ)
                val s = size.minDimension
                val c = Offset(size.width / 2f, size.height * 0.62f)
                val stroke = s * 0.13f
                drawLine(Color.White, Offset(c.x, size.height * 0.95f), c, stroke)
                val rad = (angle - 90f) * kotlin.math.PI.toFloat() / 180f
                val tip = Offset(c.x + kotlin.math.cos(rad) * s * 0.42f, c.y + kotlin.math.sin(rad) * s * 0.42f)
                drawLine(Color.White, c, tip, stroke)
                val head = s * 0.2f
                val back = rad + kotlin.math.PI.toFloat()
                val p1 = Offset(tip.x + kotlin.math.cos(back - 0.6f) * head, tip.y + kotlin.math.sin(back - 0.6f) * head)
                val p2 = Offset(tip.x + kotlin.math.cos(back + 0.6f) * head, tip.y + kotlin.math.sin(back + 0.6f) * head)
                drawPath(Path().apply { moveTo(tip.x, tip.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); close() }, Color.White)
            }
            androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
        }
        Column {
            when {
                g.arrived -> Text("目的地に到着しました", color = Color.White, fontSize = 15.sp)
                g.rerouting -> Text("経路を探し直しています…", color = Color.White, fontSize = 14.sp)
                else -> {
                    Text(nav.formatDistance(g.toNextM), color = Color.White, fontSize = 18.sp)
                    Text(next?.instruction?.ifEmpty { null } ?: "道なりに進む", color = Color(0xFFDDE3E8), fontSize = 12.sp, maxLines = 2)
                }
            }
            if (!g.arrived) Text(
                "残り ${nav.formatDistance(g.remainingM)}・約 ${nav.formatDuration(g.remainingS)}",
                color = Color(0xFF9AA7B4), fontSize = 11.sp,
            )
        }
    }
}
