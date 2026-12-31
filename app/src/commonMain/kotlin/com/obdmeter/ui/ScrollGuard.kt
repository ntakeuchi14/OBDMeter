package com.obdmeter.ui

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlin.time.TimeSource

/**
 * 設定画面のスクロール中の誤操作を防ぐ。
 *
 * スクロール中 (指を離したあとの慣性で動いている間も) と、止まってから少しの間に指を置いたときは、
 * その指を離してもボタン・スイッチ・選択などのタップとして扱わない
 * (慣性のスクロールを指で止めたときに、下にあったボタンが押されてしまうのを防ぐ)。
 * スクロールしている縦長の Column / LazyColumn に、verticalScroll より前 (外側) に付ける
 */
fun Modifier.guardTapsWhileScrolling(state: ScrollableState, graceMs: Long = 350): Modifier = composed {
    var endedAt by remember { mutableStateOf<TimeSource.Monotonic.ValueTimeMark?>(null) }
    var wasScrolling by remember { mutableStateOf(false) }
    val scrolling = state.isScrollInProgress
    LaunchedEffect(scrolling) {
        if (wasScrolling && !scrolling) endedAt = TimeSource.Monotonic.markNow()
        wasScrolling = scrolling
    }
    val grace by rememberUpdatedState(graceMs)
    this.pointerInput(state) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val recent = endedAt?.let { it.elapsedNow().inWholeMilliseconds < grace } == true
            if (!state.isScrollInProgress && !recent) return@awaitEachGesture
            // 子より先に「離した」を使用済みにして、タップにさせない (スクロールには影響しない)
            do {
                val ev = awaitPointerEvent(PointerEventPass.Initial)
                ev.changes.forEach { if (it.changedToUp()) it.consume() }
            } while (ev.changes.any { it.pressed })
        }
    }
}

/**
 * 誤操作しにくいスライダー (Material の Slider と同じ見た目・同じ引数)。
 *
 * - 触っただけ・タップしただけでは値を変えない (その位置へ飛ばない)
 * - 横へはっきり動かしたときだけ、動かした量に合わせてつまみを動かす
 * - 縦に動かしたときは、画面のスクロールになる
 *
 * この package では material3 の Slider の代わりにこれを使う (import しなければこちらになる)
 */
@Composable
fun Slider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors = SliderDefaults.colors(),
) {
    val cur by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)
    val range by rememberUpdatedState(valueRange)
    Box(modifier) {
        androidx.compose.material3.Slider(
            value = value, onValueChange = onValueChange, enabled = enabled,
            valueRange = valueRange, steps = steps, onValueChangeFinished = onValueChangeFinished, colors = colors,
        )
        // 上にかぶせて、スライダー本体には指を渡さない (横のドラッグだけここで受ける)
        if (enabled) Box(
            Modifier.matchParentSize().pointerInput(steps) {
                var raw = 0f
                detectHorizontalDragGestures(
                    onDragStart = { raw = cur },
                    onDragEnd = { finished?.invoke() },
                    onDragCancel = { finished?.invoke() },
                ) { ch, dx ->
                    ch.consume()
                    val r = range
                    // つまみの分だけ左右の端を除いた長さが、範囲いっぱい
                    val track = (size.width - 20.dp.toPx() * 2).coerceAtLeast(1f)
                    raw = (raw + dx / track * (r.endInclusive - r.start)).coerceIn(r.start, r.endInclusive)
                    val v = if (steps > 0) {
                        val unit = (r.endInclusive - r.start) / (steps + 1)
                        r.start + ((raw - r.start) / unit).roundToInt() * unit
                    } else raw
                    if (v != cur) change(v)
                }
            },
        )
    }
}
