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

    /** 画面いっぱいに出す最大値 ([key] = メーター。[visible] = false で消えていく) */
    data class Info(
        val key: String, val name: String, val text: String, val unit: String,
        val color: Color, val font: FontFamily, val bg: Color, val visible: Boolean = true,
    )

    var current by mutableStateOf<Info?>(null)
        private set

    fun show(info: Info) { current = info }

    /** メーター [key] のを消す */
    fun hide(key: String?) { val c = current; if (key != null && c != null && c.key == key && c.visible) current = c.copy(visible = false) }
}

/** メーターいっぱいに大きく出す表示の中身 */
data class CardPop(
    val text: String, val unit: String, val sub: String?, val color: Color, val font: FontFamily, val bg: Color, val visible: Boolean,
)

/** ダッシュボードで、メーターいっぱいに大きく出す表示 (メーター → 中身)。ほかのメーターより手前の層に描く */
object CardPops {
    val states = androidx.compose.runtime.mutableStateMapOf<String, CardPop>()
    fun put(key: String, pop: CardPop?) {
        if (pop == null) { if (key in states) states.remove(key) }
        else if (states[key] != pop) states[key] = pop
    }
}

/** タップで大きく出す要求 (メーター → 最後にタップした時刻) */
object TapPop {
    val requests = androidx.compose.runtime.mutableStateMapOf<String, Long>()
    fun request(key: String) { requests[key] = com.obdmeter.util.nowMs() }
}

/**
 * このメーターが今表示しているページにあるか。
 * ページ送り (HorizontalPager) は、となりのページを前もって組み立てたり、しばらく残したりするので、
 * 見えていないページのメーターが画面いっぱいの最大値を出さないようにする
 */
val LocalPageActive = androidx.compose.runtime.compositionLocalOf { true }

/** 画面いっぱいの最大値 (ダッシュボードの一番手前に置く。タッチは受け取らない) */
@Composable
fun PeakPopOverlay(modifier: Modifier) {
    val info = PeakPop.current ?: return
    PeakPopText(info.text, info.unit, info.name, info.color, info.font, info.visible, modifier, info.bg)
}

/** 大きな最大値 ([visible] で出てくる・消えていく)。[name] があれば上に項目名 */
@Composable
internal fun PeakPopText(text: String, unit: String, name: String?, color: Color, font: FontFamily, visible: Boolean, modifier: Modifier, bg: Color,
    /** 下に出すもう 1 行 (タップのときの最大値) */
    sub: String? = null) {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        anim.animateTo(if (visible) 1f else 0f, tween(if (visible) 250 else 400, easing = FastOutSlowInEasing))
    }
    val a = anim.value
    if (a <= 0f && !visible) return
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier.alpha(a).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        val w = with(density) { maxWidth.toPx() }
        val h = with(density) { maxHeight.toPx() }
        // 幅・高さに収まる大きさ (文字の幅は高さの 0.62 倍くらい)
        val chars = max(4, text.length)
        val valuePx = min(w * 0.92f / (chars * 0.62f), h * (if (sub != null) 0.38f else if (name != null || unit.isNotEmpty()) 0.5f else 0.7f))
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
            if (sub != null) {
                val subPx = min(valuePx * 0.5f, w * 0.85f / (max(4, sub.length) * 0.62f))
                Text(sub, color = color.copy(alpha = 0.95f), textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
                    style = TextStyle(fontSize = with(density) { subPx.toSp() }, fontFamily = font, fontWeight = FontWeight.Bold,
                        shadow = Shadow(color.copy(alpha = 0.6f), Offset.Zero, subPx * 0.15f)))
            }
        }
    }
}
