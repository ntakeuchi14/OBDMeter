package com.obdmeter.ui.gauges

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.max
import kotlin.math.min

/**
 * 最大値を更新したあとに大きく出す表示。
 * 更新が止まってから ([SETTLE_MS]) 出す (上がっている間は見ていられないので)
 */
object PeakPop {
    /** 最大値の更新が止まってから出すまで (ms) */
    const val SETTLE_MS = 1000L
    /** 少しだけの更新では出さない (目盛りの幅に対する割合) */
    const val MIN_RISE = 0.03

    /** 画面いっぱいに出す最大値 ([key] = メーター) */
    data class Info(
        val key: String, val name: String, val text: String, val unit: String,
        val color: Color, val font: FontFamily, val durationMs: Long,
        val shownAt: Long = com.obdmeter.util.nowMs(),
    )

    var current by mutableStateOf<Info?>(null)
        private set

    fun show(info: Info) { current = info }

    /** メーター [key] のを消す (また更新し始めた) */
    fun hide(key: String?) { if (key != null && current?.key == key) current = null }

    fun clear() { current = null }
}

/** 画面いっぱいの最大値 (ダッシュボードの一番手前に置く。タッチは受け取らない) */
@Composable
fun PeakPopOverlay(modifier: Modifier) {
    val info = PeakPop.current ?: return
    androidx.compose.runtime.key(info.shownAt) {
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(info.durationMs + 400)
            if (PeakPop.current === info) PeakPop.clear()
        }
        PeakPopText(info.text, info.unit, info.name, info.color, info.font, info.durationMs / 1000f, modifier, card = false)
    }
}

/** 大きな最大値 (出てきて、[sec] 秒たったら消える)。[name] があれば上に項目名 */
@Composable
internal fun PeakPopText(text: String, unit: String, name: String?, color: Color, font: FontFamily, sec: Float, modifier: Modifier, card: Boolean) {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        anim.animateTo(1f, tween(250, easing = FastOutSlowInEasing))
        kotlinx.coroutines.delay(max(0L, (sec * 1000).toLong() - 650L))
        anim.animateTo(0f, tween(400))
    }
    val a = anim.value
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier.alpha(a).background(Color.Black.copy(alpha = if (card) 0.55f else 0.6f)),
        contentAlignment = Alignment.Center,
    ) {
        val w = with(density) { maxWidth.toPx() }
        val h = with(density) { maxHeight.toPx() }
        // 幅・高さに収まる大きさ (文字の幅は高さの 0.62 倍くらい)
        val chars = max(4, text.length)
        val valuePx = min(w * 0.92f / (chars * 0.62f), h * (if (name != null || unit.isNotEmpty()) 0.5f else 0.7f))
        val small = valuePx * 0.32f
        val glow = Shadow(color.copy(alpha = 0.8f), Offset.Zero, valuePx * 0.18f)
        Column(
            Modifier.scale(0.7f + 0.3f * a),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (name != null) Text(name, color = Color.White.copy(alpha = 0.85f), textAlign = TextAlign.Center, maxLines = 1,
                style = TextStyle(fontSize = with(density) { small.toSp() }, fontWeight = FontWeight.Medium))
            Text(text, color = color, textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
                style = TextStyle(fontSize = with(density) { valuePx.toSp() }, fontFamily = font, fontWeight = FontWeight.Bold, shadow = glow))
            if (unit.isNotEmpty()) Text(unit, color = color.copy(alpha = 0.9f), textAlign = TextAlign.Center, maxLines = 1,
                style = TextStyle(fontSize = with(density) { small.toSp() }, fontFamily = font))
        }
    }
}
