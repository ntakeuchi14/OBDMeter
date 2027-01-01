package com.obdmeter.ui.gauges

import com.obdmeter.core.PidDef
import com.obdmeter.data.Sample
import kotlin.math.abs
import kotlin.math.max

// 折れ線グラフの計算 (描画はしない)

/** グラフの項目。[right] = 右の縦軸に属する */
class ChartSeries(
    val def: PidDef, val value: Double?, val right: Boolean = true,
    /** 値テーブルのゲージの色 (項目ごと)。null = メーター全体の色 */
    val color: androidx.compose.ui.graphics.Color? = null,
    /** 折れ線グラフの縦軸の番号 (1 始まり、奇数 = 右・偶数 = 左) */
    val axis: Int = if (right) 1 else 2,
)

/**
 * グラフの横軸の時間。記録の無い時間 (区間の間) を [pad] の幅に詰める。
 * 「詰めた時間」(c) と実際の時刻 (t) を相互に変換する。区間が無ければそのまま
 */
internal class TimeAxis(val segs: List<Pair<Long, Long>>, val pad: Long) {
    /** 各区間の、詰めた時間での開始位置 */
    val cs = LongArray(segs.size).also { arr ->
        var c = 0L
        segs.forEachIndexed { i, (a, b) -> arr[i] = c; c += (b - a) + pad }
    }

    private fun segAt(t: Long): Int {
        var lo = 0; var hi = segs.size - 1; var r = -1
        while (lo <= hi) { val m = (lo + hi) / 2; if (segs[m].first <= t) { r = m; lo = m + 1 } else hi = m - 1 }
        return r
    }

    fun toC(t: Long): Long {
        if (segs.isEmpty()) return t
        val i = segAt(t)
        if (i < 0) return cs[0] - (segs[0].first - t)
        val (a, b) = segs[i]
        return if (t <= b) cs[i] + (t - a)
        else if (i == segs.lastIndex) cs[i] + (b - a) + (t - b)
        else cs[i] + (b - a) + minOf(t - b, pad)
    }

    fun toReal(c: Long): Long {
        if (segs.isEmpty()) return c
        if (c < cs[0]) return segs[0].first - (cs[0] - c)
        var lo = 0; var hi = cs.size - 1; var i = 0
        while (lo <= hi) { val m = (lo + hi) / 2; if (cs[m] <= c) { i = m; lo = m + 1 } else hi = m - 1 }
        val (a, b) = segs[i]
        val off = c - cs[i]
        return if (off <= b - a) a + off else b + (off - (b - a))
    }

    /** 実時刻 [from]〜[to] と重なる区間 (重なる部分だけ)。区間が無ければ [from]〜[to] そのもの */
    fun overlaps(from: Long, to: Long): List<Pair<Long, Long>> =
        if (segs.isEmpty()) listOf(from to to)
        else segs.mapIndexedNotNull { i, (a, b) ->
            val bb = if (i == segs.lastIndex) maxOf(b, to) else b
            val s = maxOf(a, from); val e = minOf(bb, to)
            if (s <= e) s to e else null
        }
}

/**
 * 縦軸 (番号ごと) の範囲。番号は 1 始まりで、奇数 = 右・偶数 = 左、番号が大きいほど外側。
 * [rightAxes] / [leftAxes] は項目のある軸だけを内側から順に並べたもの (その順で詰めて置く)
 */
internal class ChartAxes(val ranges: Map<Int, Pair<Double, Double>>) {
    val rightAxes: List<Int> = ranges.keys.filter { it % 2 == 1 }.sorted()
    val leftAxes: List<Int> = ranges.keys.filter { it % 2 == 0 }.sorted()
    /** その軸が、同じ側の内側から何本目か (0 始まり) */
    fun slot(no: Int): Int = (if (no % 2 == 1) rightAxes else leftAxes).indexOf(no).coerceAtLeast(0)

    companion object {
        /** 項目の並びから、軸ごとに属する項目の 最小の最小〜最大の最大 を求める */
        fun of(series: List<ChartSeries>): ChartAxes =
            ChartAxes(series.groupBy { it.axis }.mapValues { (_, l) -> l.minOf { it.def.min } to l.maxOf { it.def.max } })
    }
}

/** 目盛りの間隔の候補 (ミリ秒) */
internal val TIME_STEPS = listOf(
    60_000L, 120_000L, 300_000L, 600_000L, 900_000L, 1_800_000L,
    3_600_000L, 7_200_000L, 10_800_000L, 21_600_000L, 43_200_000L,
    86_400_000L, 172_800_000L, 604_800_000L, 1_209_600_000L, 2_592_000_000L,
)

/** 1 画面の期間 [span] に対して、目盛りが 5 本以上になる一番大きい間隔 */
internal fun timeStep(span: Long): Long = TIME_STEPS.firstOrNull { it * 5 >= span } ?: TIME_STEPS.last()

/** [t] に一番近い記録 */
internal fun nearestSample(pts: List<Sample>, t: Long): Sample? = pts.minByOrNull { abs(it.t - t) }

/**
 * タップした時刻 [cursor] を、一番近い記録の時刻にそろえる (どの項目にも記録が無ければそのまま)
 */
internal fun snapCursor(data: Map<String, List<Sample>>, cursor: Long): Long =
    data.values.mapNotNull { nearestSample(it, cursor) }.minByOrNull { abs(it.t - cursor) }?.t ?: cursor

/**
 * 時刻 [time] での各項目の値。[time] から 1 画面の 1/20 (最低 2 秒) より離れた記録しか無い項目は null
 */
internal fun valuesAt(data: Map<String, List<Sample>>, keys: List<String>, time: Long, span: Long): Map<String, Double?> =
    keys.associateWith { k ->
        nearestSample(data[k].orEmpty(), time)?.takeIf { abs(it.t - time) <= max(span / 20, 2_000L) }?.v?.toDouble()
    }

/**
 * 階段状のグラフで、時刻 [time] での各項目の値 (その時刻以前の最後の記録の値。無ければ null)
 */
internal fun valuesAtStep(data: Map<String, List<Sample>>, keys: List<String>, time: Long): Map<String, Double?> =
    keys.associateWith { k -> data[k].orEmpty().lastOrNull { it.t <= time }?.v?.toDouble() }

/** 記録の無い時間とみなす間隔 (記録間隔の 3 倍、1 画面の 1/200、5 秒のうち一番長いもの) */
internal fun gapThreshold(intervalMs: Long, span: Long): Long = maxOf(intervalMs * 3, span / 200, 5_000L)
