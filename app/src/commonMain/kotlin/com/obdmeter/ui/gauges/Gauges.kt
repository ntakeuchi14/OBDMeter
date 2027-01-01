package com.obdmeter.ui.gauges

import kotlinx.coroutines.launch
import androidx.compose.ui.draw.drawWithContent
import com.obdmeter.ui.drawSoftShadow
import com.obdmeter.util.format

import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.obdmeter.core.Condition
import com.obdmeter.core.PidDef
import com.obdmeter.data.FontEntry
import com.obdmeter.data.GaugeStyle
import com.obdmeter.data.RingStyle
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

object GaugeColors {
    val Background = Color(0xFF0E1116)
    val Card = Color(0xFF161A21)
    val CardBorder = Color(0xFF242A33)
    val Track = Color(0xFF2A303A)
    val Tick = Color(0xFF8A93A0)
    val Text = Color(0xFFE8EAED)
    /** 補足説明の文字色。暗い背景でも読める明るさにする */
    val SubText = Color(0xFFB3BAC5)
    val Accent = Color(0xFF4FC3F7)
    val Warn = Color(0xFFFF5A36)
    val WarnZone = Color(0x66FF5A36)
    val Ring = Color(0xFFB0B6BE)
    /** ベゼル (太い艶消しのリング) の既定の色 */
    val Bezel = Color(0xFF2E3034)
    val Peak = Color(0xFFFFCA28)
}

/**
 * メーター 1 個の見た目をすべてまとめたもの (保存形式の GaugeDesign から作る)。
 * 角度は Compose の向き (3 時 = 0°、時計回り) に変換済み。
 */
/** 時計の針 1 本 ([color] = null は針の色) */
data class HandLook(val color: Color?, val length: Float, val width: Float)

/** アナログ時計 (針は表示しないものは null) */
data class ClockLook(val hour: HandLook?, val minute: HandLook?, val second: HandLook?, val secondSmooth: Boolean)

data class GaugeLook(
    /** アナログ時計にする (null = ふつうのメーター) */
    val clock: ClockLook? = null,
    val accent: Color = GaugeColors.Accent,
    val startAngle: Float = 150f,
    val sweep: Float = 240f,
    val majorDivisions: Int? = null,
    val minorDivisions: Int = 0,
    val midTick: Boolean = false,
    val midTickLength: Float = 0.7f,
    /** 目盛りの外側に最小から最大まで線を引く */
    val scaleOutline: Boolean = false,
    /** 目盛りの可変間隔 ([ScaleWarp.pairs])。null = 等間隔 */
    val scaleWarp: List<Float>? = null,
    /** 主目盛り・小目盛りの長さ (標準 = 1.0) */
    val majorTickLength: Float = 1f,
    val minorTickLength: Float = 1f,
    /** 数字と目盛りの距離の増減 (直径に対する比率) */
    val labelGap: Float = 0f,
    val majorTickWidth: Float = 1f,
    val minorTickWidth: Float = 1f,
    val labelEvery: Int = 1,
    val labelAnchor: String = "RADIAL",
    val labelOffsetX: Float = 0f,
    val labelOffsetY: Float = 0f,
    val unitAtLastLabel: Boolean = false,
    val showLabels: Boolean = true,
    val tickRadius: Float = 1f,
    val tickColor: Color = GaugeColors.Tick,
    val labelColor: Color = GaugeColors.SubText,
    val labelSize: Float = 1f,
    val ring: RingStyle = RingStyle.NONE,
    val ringColor: Color = GaugeColors.Ring,
    val showTrack: Boolean = true,
    val showValueArc: Boolean = true,
    val arcWidth: Float = 1f,
    val redZone: ClosedFloatingPointRange<Double>? = null,
    val redZoneColor: Color = GaugeColors.WarnZone,
    val showNeedle: Boolean = true,
    val needleColor: Color = GaugeColors.Text,
    val needleLength: Float = 1f,
    val needleWidth: Float = 1f,
    val needleTail: Float = 0.12f,
    val needleStart: Float = 0f,
    val needleImage: String? = null,
    val needleImageScale: Float = 1f,
    val needleImageAngle: Float = 0f,
    val needleImagePivotX: Float = 0.5f,
    val needleImagePivotY: Float = 0.5f,
    val knobColor: Color? = null,
    val knobSize: Float = 1f,
    val pivotX: Float = 0f,
    val pivotY: Float = 0f,
    val scaleRoundness: Float = 1f,
    val recessDepth: Float = 0f,
    val recessCorner: Float = 0.08f,
    val glassStrength: Float = 0f,
    val glassAngle: Float = -40f,
    val glassSize: Float? = null,
    val ringThickness: Float = 1f,
    val ringDepth: Float = 0.6f,
    val ringInner: Float = 0.4f,
    val valueOffsetX: Float = 0f,
    val imageOffsetX: Float = 0f,
    val imageOffsetY: Float = 0f,
    /** 文字盤の背景色 (背景画像が無いときだけ塗る) */
    val faceColor: Color? = null,
    val faceScale: Float = 1f,
    val faceHole: Float = 0f,
    val polyPoints: List<com.obdmeter.data.PolyPoint> = emptyList(),
    val polyRound: Float = 0.12f,
    val polyBand: Float = 0.16f,
    val polyBandStrength: Float = 0.8f,
    val polyLine: Float = 1f,
    val polyNeedlePerpendicular: Boolean = false,
    /** 折れ線メーター: 角に印を出す (編集画面のプレビューで角を動かすとき) */
    val polyShowPoints: Boolean = false,
    val panelStyle: com.obdmeter.data.PanelStyle = com.obdmeter.data.PanelStyle.FLAT,
    val panelDepth: Float = 0.6f,
    val panelGloss: Boolean = false,
    val valueBgColor: Color? = null,
    val valueBgW: Float = 0.5f,
    val valueBgH: Float = 0.2f,
    val valueBgX: Float = 0f,
    val valueBgY: Float = 0f,
    val valueBgCorner: Float = 0.16f,
    val valueBgPanelStyle: com.obdmeter.data.PanelStyle = com.obdmeter.data.PanelStyle.FLAT,
    val valueBgPanelDepth: Float = 0.6f,
    val valueBgGloss: Boolean = false,
    val valueBgRecess: Float = 0f,
    val needleShadow: Boolean = false,
    val objectShadow: Boolean = false,
    val shadowStrength: Float = 1f,
    /** 名前・単位の位置のずれ (メーターの大きさに対する比率) と色 */
    val nameOffsetX: Float = 0f,
    val nameOffsetY: Float = 0f,
    val nameColor: Color = GaugeColors.SubText,
    val unitOffsetX: Float = 0f,
    val unitOffsetY: Float = 0f,
    val unitColor: Color = GaugeColors.SubText,
    /** ランプの点灯条件 (null = 警告値で点灯) */
    val lampCondition: Condition? = null,
    /** ランプ: 数値を玉の中に出す */
    val lampValueInside: Boolean = false,
    /** 数値の代わりに出す文字 (条件, 文字)。上から順に見る */
    val valueTexts: List<Pair<Condition, String>> = emptyList(),
    val lampOnColor: Color = GaugeColors.Warn,
    val lampOffColor: Color = Color(0xFF2A2F36),
    /** 値テーブル */
    val tableMaxRows: Int = 5,
    val tableValueBg: Color? = null,
    val tableValueImage: String? = null,
    val tableNameRatio: Float = 0.4f,
    val tableUnitRatio: Float = 0.2f,
    val tableUnitInline: Boolean = false,
    val tableNameInline: Boolean = false,
    val tableNamePos: String = "TOP_START",
    val tableNameSize: Float = 1f,
    val tableUnitSize: Float = 1f,
    val tableMarginBottom: Float = 0f,
    val tableMarginRight: Float = 0f,
    val tableRowGap: Float = 0f,
    val tableColGap: Float = 0f,
    val tableGauge: String = "NONE",
    val tableGaugePos: String = "BELOW",
    val tableGaugeWidth: Float = 1f,
    /** 折れ線グラフの 1 画面の期間 (ミリ秒) */
    val chartSpanMs: Long = 3_600_000L,
    val barAngle: Float = 0f,
    val barSegments: Int = 0,
    val barSegmentGap: Float = 0.25f,
    val barArc: Boolean = false,
    val barTaper: Float = 0f,
    val barOffColor: Color? = null,
    val barZoneColors: Boolean = false,
    val barMidColor: Color = Color(0xFFFFC107),
    val barMidFrom: Double? = null,
    val glow: Float = 0f,
    val scaleGlow: Float = 0f,
    val needleGlow: Float = 0f,
    val smoothing: Float = 0.5f,
    val showTicks: Boolean = true,
    val arcRoundCap: Boolean = false,
    val trackColor: Color? = null,
    val arcTipDot: Boolean = false,
    val arcTipColor: Color = Color.White,
    val ghostDigits: Boolean = false,
    val ghostAlpha: Float = 0.15f,
    val chartIntervalMs: Long = 60_000L,
    val chartSkipGaps: Boolean = true,
    /** 折れ線グラフを階段状に描く (次の記録まで前の値が続く。変化したときだけ記録するグラフ) */
    val chartStep: Boolean = false,
    val legendPosition: com.obdmeter.data.LegendPosition = com.obdmeter.data.LegendPosition.TOP,
    val legendAlign: com.obdmeter.data.LegendAlign = com.obdmeter.data.LegendAlign.START,
    val legendScale: Float = 1f,
    val monitorWindow: Int = 1,
    val monitorSortByTime: Boolean = false,
    /** 変動監視: 変動時の前後の値を残す設定がある (ZIP のボタンを出す) */
    val monitorCapture: Boolean = false,
    val legendBgAlpha: Float = 0.5f,
    /** 折れ線グラフの線の色 (項目の順。足りない分は自動) */
    val chartColors: List<Color?> = emptyList(),
    val showPeak: Boolean = false,
    /** アナログ: 現在値の弧の発光 */
    val arcGlow: Float = 0f,
    /** バー: 色分けの変わり目に数値を出す */
    val barZoneLabels: Boolean = false,
    val peakKeep: Boolean = false,
    /** エンジン停止中は最大値を記録しない (ページ間で引き継ぐときの区別に使う) */
    val peakEngineRunningOnly: Boolean = false,
    /** 最大値の位置に印を描く */
    val peakMark: Boolean = true,
    /** 最大値の位置に針を残す (アナログ) */
    val peakNeedle: Boolean = false,
    val peakNeedleColor: Color = GaugeColors.Peak.copy(alpha = 0.55f),
    /** 最大値の針の長さ・太さ (針の設定に対する倍率) */
    val peakNeedleLength: Float = 1f,
    val peakNeedleWidth: Float = 1f,
    /** 最大値の印・針を描く時間 (秒、0 = ずっと)。最大値が更新されるとまたこの時間だけ描く */
    val peakHoldSec: Float = 0f,
    val peakColor: Color = GaugeColors.Peak,
    val peakMarkWidth: Float = 1f,
    val peakMarkLength: Float = 1f,
    val showPeakValue: Boolean = false,
    val peakTextColor: Color = GaugeColors.Peak,
    val peakTextSize: Float = 1f,
    val peakTextX: Float = 0f,
    val peakTextY: Float = 0f,
    val peakPop: String = "OFF",
    val peakPopSec: Float = 3f,
    val peakPopMin: Double? = null,
    val peakPopColor: Color = GaugeColors.Peak,
    /** 背景 (濃さ込み) */
    val peakPopBg: Color = Color.Black.copy(alpha = 0.6f),
    val tapPop: Boolean = false,
    val tapPopColor: Color = GaugeColors.Text,
    val tapPopBg: Color = Color.Black.copy(alpha = 0.6f),
    val tapPopSec: Float = 3f,
    val peakPopLive: Boolean = false,
    val showValue: Boolean = true,
    val valueColor: Color = GaugeColors.Text,
    val valuePosition: Float = 0.42f,
    val valueSize: Float = 1f,
    val showName: Boolean = true,
    val showUnit: Boolean = true,
    val image: String? = null,
    val imageScale: Float = 1f,
    /** 画像オブジェクト: 回転 (度)・反転・縦横比を保つ */
    val imageRotation: Float = 0f,
    val imageFlipH: Boolean = false,
    val imageFlipV: Boolean = false,
    val imageKeepAspect: Boolean = true,
    /** 画像オブジェクトの影の距離・ぼかし (短い辺に対する比率) */
    val imageShadowDistance: Float = 0.04f,
    val imageShadowBlur: Float = 0.03f,
    /** 画像オブジェクト: 埋め込む (内側の縁に影) */
    val imageInset: Boolean = false,
    val mapZoom: Float = 16f,
    val mapTilt: Float = 0f,
    val mapDark: Boolean = true,
    val mapFadeH: Boolean = false,
    val mapFadeV: Boolean = false,
    val mapFadeWidth: Float = 0.2f,
    val mapFadeColor: Color = Color.Black,
    val mapArrowColor: Color = Color(0xFF2F9BFF),
    val mapArrowSize: Float = 1f,
    val mapAuto: Boolean = true,
    val mapSlowSpeed: Float = 30f,
    val mapSlowZoom: Float = 17f,
    val mapSlowTilt: Float = 0f,
    val mapFastSpeed: Float = 80f,
    val mapFastZoom: Float = 14.5f,
    val mapFastTilt: Float = 45f,
    val mapOverrideSec: Float = 10f,
    val mapControls: Boolean = true,
    val mapTraffic: Boolean = false,
    val mapType: String = "NORMAL",
    val mapBuildings: Boolean = true,
    val imageBrightness: Float = 0f,
    val imageContrast: Float = 1f,
    /** 画像の着色 (null = しない) と強さ */
    val imageTint: Color? = null,
    val imageTintStrength: Float = 1f,
    /** 画像の発光 (強さ・色・広がり) */
    val imageGlow: Float = 0f,
    val imageGlowColor: Color = Color.White,
    val imageGlowSize: Float = 0.05f,
    val showCard: Boolean = true,
    /** 取り込んだフォントの id (null = 既定) */
    val valueFont: String? = null,
    val labelFont: String? = null,
)

/** 取り込んだフォントの一覧 (id → 項目)。アプリの最上位で渡す */
val LocalFontLibrary = staticCompositionLocalOf<Map<String, FontEntry>> { emptyMap() }

/** 描画に使うフォント。value は数値、label は目盛りの数字・名前・単位 */
class GaugeFontSet(val value: FontFamily, val label: FontFamily?, valueSet: Boolean = true) {
    /** 最大値の文字・大きく出す表示のフォント: 数値のフォント、なければ目盛りの数字のフォント、どちらも無ければ数値の標準 */
    val text: FontFamily = if (valueSet) value else label ?: value
}

@Composable
fun rememberGaugeFonts(look: GaugeLook): GaugeFontSet {
    val lib = LocalFontLibrary.current
    val value = com.obdmeter.ui.rememberFontFamily(look.valueFont?.let { lib[it] })
    val label = com.obdmeter.ui.rememberFontFamily(look.labelFont?.let { lib[it] })
    return remember(value, label) { GaugeFontSet(value ?: FontFamily.Monospace, label, value != null) }
}

/**
 * メーター自体の影。カードを出していればカードの形、なければアナログは文字盤 (背景色・リング・画像があるとき)、
 * バー・デジタル・ランプは背景色の形に合わせて、下へずらしてぼかす
 */
internal fun DrawScope.drawObjectShadow(style: GaugeStyle, look: GaugeLook) {
    val m = min(size.width, size.height)
    val path = Path()
    val pad = 2.dp.toPx()
    if (look.showCard) {
        val r = 14.dp.toPx()
        path.addRoundRect(androidx.compose.ui.geometry.RoundRect(androidx.compose.ui.geometry.Rect(Offset.Zero, size), CornerRadius(r, r)))
    } else {
        val inner = androidx.compose.ui.geometry.Rect(pad, pad, size.width - pad, size.height - pad)
        when (style) {
            GaugeStyle.ANALOG -> {
                if (look.faceColor == null && look.ring == RingStyle.NONE && look.image == null) return
                val d = min(inner.width, inner.height)
                val fr = if (look.ring == RingStyle.NONE && look.faceColor != null) d / 2 * look.faceScale else d / 2
                path.addOval(androidx.compose.ui.geometry.Rect(inner.center, fr))
            }
            GaugeStyle.BAR, GaugeStyle.DIGITAL, GaugeStyle.LAMP, GaugeStyle.BUTTON, GaugeStyle.POLY -> {
                if (look.faceColor == null) return
                val sc = look.faceScale
                val sz = androidx.compose.ui.geometry.Size(inner.width * sc, inner.height * sc)
                val r = min(inner.width, inner.height) * 0.08f * sc
                val tl = Offset(inner.center.x - sz.width / 2, inner.center.y - sz.height / 2)
                path.addRoundRect(androidx.compose.ui.geometry.RoundRect(androidx.compose.ui.geometry.Rect(tl, sz), CornerRadius(r, r)))
            }
            else -> return
        }
    }
    drawSoftShadow(path, m * 0.01f, m * 0.035f, m * 0.045f, 0.55f * look.shadowStrength)
}

/** メーターのどの部分を描くか (アナログの針だけ別の層にして、ほかのメーターより手前に出す) */
enum class GaugeLayer { ALL, BODY, NEEDLE }

/** メーター 1 個分。スタイルに応じて描き分ける。 */
@Composable
fun GaugeCard(
    def: PidDef,
    value: Double?,
    style: GaugeStyle,
    unsupported: Boolean,
    look: GaugeLook,
    modifier: Modifier = Modifier,
    /** 値が変わるとピーク値をリセットする (メーターの長押しで増やす) */
    peakResetKey: Int = 0,
    /** ピーク値をページ切り替え後も覚えておくときの、メーターを区別する名前 ([GaugeLook.peakKeep] のとき使う) */
    peakKey: String? = null,
    /** false の間はピーク値を更新しない (エンジン停止中など) */
    peakAllowed: Boolean = true,
    /** ボタン: 点灯しているか (null = 押した直後だけ点灯) */
    buttonOn: Boolean? = null,
    /** 折れ線グラフの項目 (空なら [def] だけ) */
    series: List<ChartSeries> = emptyList(),
    /** 折れ線グラフをドラッグで操作できるか (編集中・フロート表示では false) */
    interactive: Boolean = false,
    /** 折れ線グラフの記録の置き場所 ([com.obdmeter.data.HistorySlot]) */
    historySlot: String? = null,
    /** 描く部分 (アナログの針を別の層にするとき) */
    layer: GaugeLayer = GaugeLayer.ALL,
    needleState: MutableFloatState? = null,
    /** 大きく出す表示 (タップ・最大値の更新) をここに描かず、[CardPops] に置いて一番手前に描いてもらう */
    popsOnTop: Boolean = false,
) {
    val shape = RoundedCornerShape(14.dp)
    if (layer == GaugeLayer.NEEDLE) {
        // 針の層: カードの背景は描かず、本体と同じ余白で針とノブだけ描く
        Box(modifier.padding(if (look.showCard) 8.dp else 2.dp)) {
            val fonts = rememberGaugeFonts(look)
            if (style == GaugeStyle.ANALOG) {
                // 最大値針も針の層に描く (本体の層が置いた値を使う)
                val peakNeedle = needleState?.let { PeakNeedles.values[it] }
                AnalogGauge(def, if (unsupported) null else value, unsupported, look, null, Modifier.fillMaxSize(), peakNeedle, fonts,
                    GaugeLayer.NEEDLE, needleState, needleState?.let { PeakNeedles.returns[it] } ?: 0f)
            }
        }
        return
    }
    // ピーク値 (生の値で記録する。表示用のならし前の値)
    // 「ページを切り替えても維持」のときは、アプリの中 ([PeakStore]) に項目ごとに覚えておき、ページに戻ったら
    // (別のページの同じ項目のメーターでも) そこから続ける
    // 同じ項目でも、最大値の消え方 (描く時間・エンジン停止中の扱い) が違うメーターどうしは別々に覚える
    // (描く時間で消えるアナログと、消えないデジタルが同じ項目でも、デジタルまで消えないように)
    val keepKey = if (look.showPeak && look.peakKeep && peakKey != null)
        "${def.key}|hold=${look.peakHoldSec}|eng=${look.peakEngineRunningOnly}" else null
    val lastReset = remember { intArrayOf(peakResetKey) }
    if (lastReset[0] != peakResetKey) {
        // 長押しでリセットした
        lastReset[0] = peakResetKey
        keepKey?.let { PeakStore.values.remove(it) }
    }
    val peakHolder = remember(def.key, peakResetKey, def.min, def.max, keepKey, PeakStore.generation) {
        doubleArrayOf(keepKey?.let { PeakStore.values[it] } ?: Double.NaN)
    }
    // 最大値を更新した時刻 (印・針を描く時間を数える)
    val peakAt = remember(def.key, peakResetKey, def.min, def.max, keepKey, PeakStore.generation) {
        longArrayOf(keepKey?.let { PeakStore.times[it] } ?: com.obdmeter.util.nowMs())
    }
    // ページ間で引き継ぐときは、アプリの中に覚えている値が正 (隣のページは先に作られていることがあり、
    // その間に別のページで更新・リセットされた最大値をここで取り込む)
    if (keepKey != null) {
        peakHolder[0] = PeakStore.values[keepKey] ?: Double.NaN
        PeakStore.times[keepKey]?.let { peakAt[0] = it }
    }
    // 最大値を大きく出す: 上がり始めたときの最大値 (上がり続けている間は同じ)
    val popWanted = look.showPeak && look.peakPop != "OFF"
    val riseBase = remember { doubleArrayOf(Double.NaN) }
    if (look.showPeak && peakAllowed && value != null && !unsupported && (peakHolder[0].isNaN() || value > peakHolder[0])) {
        // 上がり始め: その前の最大値から数える (最大値が無い (接続直後・リセット直後) ときは最初の値から)
        if (peakHolder[0].isNaN() || com.obdmeter.util.nowMs() - peakAt[0] > PeakPop.SETTLE_MS)
            riseBase[0] = if (peakHolder[0].isNaN()) value else peakHolder[0]
        peakHolder[0] = value
        peakAt[0] = com.obdmeter.util.nowMs()
        keepKey?.let { PeakStore.values[it] = value; PeakStore.times[it] = peakAt[0] }
    }
    val peak = peakHolder[0].takeIf { look.showPeak && !it.isNaN() }
    // 描く時間を決めていれば、最大値を更新してからその時間が過ぎたら、印・針をゆっくり今の針の位置へ戻し、
    // 戻りきったら最大値もリセットする (次の値からまた記録する)。その間に最大値を超えたら、そこから数え直す
    val holdMs = (look.peakHoldSec * 1000).toLong()
    val peakReturn = remember { androidx.compose.animation.core.Animatable(0f) }
    if (holdMs > 0L && peak != null) {
        val at = peakAt[0]
        androidx.compose.runtime.LaunchedEffect(at, holdMs) {
            peakReturn.snapTo(0f)
            val left = at + holdMs - com.obdmeter.util.nowMs()
            if (left > 0) kotlinx.coroutines.delay(left)
            peakReturn.animateTo(1f, androidx.compose.animation.core.tween(PEAK_RETURN_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            if (peakAt[0] == at) {
                peakHolder[0] = Double.NaN
                keepKey?.let { PeakStore.values.remove(it); PeakStore.times.remove(it) }
            }
            peakReturn.snapTo(0f)
        }
    } else if (holdMs <= 0L && peakReturn.value != 0f) {
        androidx.compose.runtime.LaunchedEffect(Unit) { peakReturn.snapTo(0f) }
    }
    val ret = peakReturn.value
    // 最大値を更新して、更新が止まったら (値が下がって落ち着いたら) しばらく大きく出す
    // (接続直後・リセット直後の最初の値や、少しだけの更新では出さない)
    // タップで今の値と最大値を大きく出す (最大値の更新で大きく出しているときはそちらを優先して、タップの方は消す)
    val tapAt = if (peakKey != null && look.tapPop) TapPop.requests[peakKey] ?: 0L else 0L
    var tapVisible by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(tapAt) {
        if (tapAt == 0L) return@LaunchedEffect
        tapVisible = true
        kotlinx.coroutines.delay((look.tapPopSec * 1000).toLong())
        tapVisible = false
    }
    var popVisible by remember { mutableStateOf(false) }
    val popFonts = rememberGaugeFonts(look)
    // ページを切り替えたら (メーターが消えたら・見えないページになったら) 画面いっぱいの表示も消す
    val pageActive = LocalPageActive.current
    androidx.compose.runtime.DisposableEffect(peakKey, pageActive) { onDispose { PeakPop.hide(peakKey) } }
    // 見えていないページ (前もって組み立てたとなりのページなど) のメーターは大きく出さない
    if (popWanted && peak != null && pageActive) {
        val at = peakAt[0]
        androidx.compose.runtime.LaunchedEffect(at) {
            val screen = look.peakPop == "SCREEN" && peakKey != null
            fun show(p: Double) {
                if (screen) PeakPop.show(PeakPop.Info(peakKey!!, def.shortName, def.format(p), def.unitText, look.peakPopColor, popFonts.text, look.peakPopBg))
                else popVisible = true
            }
            fun hide() { PeakPop.hide(peakKey); popVisible = false }
            val base = riseBase[0]
            val p = peakHolder[0]
            val showing = popVisible || (PeakPop.current?.let { it.key == peakKey && it.visible } == true)
            // 上がっている間も出すときは最大値を超えたらすぐ、そうでなければ目盛りの幅の 3% 以上上がったら
            val enough = !base.isNaN() && !p.isNaN() && (look.peakPopMin == null || p >= look.peakPopMin) &&
                (if (look.peakPopLive) p > base else p - base >= (def.max - def.min) * PeakPop.MIN_RISE)
            val ms = (look.peakPopSec * 1000).toLong()
            if (look.peakPopLive) {
                // 上がっている間も出し続け (値は今の最大値)、更新が止まってから決めた時間で消す
                if (!enough && !showing) return@LaunchedEffect
                show(p)
                kotlinx.coroutines.delay(PeakPop.SETTLE_MS + ms)
                hide()
            } else {
                // 上がっている間は出さない。更新が止まってから決めた時間だけ出す
                hide()
                if (!enough) return@LaunchedEffect
                kotlinx.coroutines.delay(PeakPop.SETTLE_MS)
                show(p)
                kotlinx.coroutines.delay(ms)
                hide()
            }
        }
    }
    // 最大値針は針の層 (ほかのメーターより手前、本当の針の 1 つ奥) に描くので、その層へ値を渡す
    if (needleState != null) {
        val pn = peak?.takeIf { look.peakNeedle && style == GaugeStyle.ANALOG }
        SideEffect {
            if (pn != null) { PeakNeedles.values[needleState] = pn; PeakNeedles.returns[needleState] = ret }
            else { PeakNeedles.values.remove(needleState); PeakNeedles.returns.remove(needleState) }
        }
        androidx.compose.runtime.DisposableEffect(needleState) { onDispose { PeakNeedles.values.remove(needleState); PeakNeedles.returns.remove(needleState) } }
    }
    Box(
        // メーター自体の影 (カード、なければ文字盤・背景色の形)
        (if (look.objectShadow) modifier.drawBehind { drawObjectShadow(style, look) } else modifier).let { m ->
            if (look.showCard) {
                m.background(GaugeColors.Card, shape).border(1.dp, GaugeColors.CardBorder, shape).padding(8.dp)
            } else {
                m.padding(2.dp)
            }
        }.then(
            // 描いた文字の範囲を覚えておく (通常表示中のタップの振り分けに使う)
            if (peakKey != null) Modifier.drawWithContent { TextHits.begin(); drawContent(); TextHits.end(peakKey) } else Modifier
        )
    ) {
        val v = rememberDisplayValue(def, if (unsupported) null else value, look.smoothing)
        val image = rememberGaugeImage(look.image)
        val fonts = rememberGaugeFonts(look)
        when (style) {
            GaugeStyle.ANALOG -> AnalogGauge(def, v, unsupported, look, image, Modifier.fillMaxSize(), peak, fonts,
                if (layer == GaugeLayer.BODY) GaugeLayer.BODY else GaugeLayer.ALL, needleState, ret)
            GaugeStyle.BAR -> BarGauge(def, v, unsupported, look, image, Modifier.fillMaxSize(), peak, fonts, ret)
            GaugeStyle.DIGITAL -> DigitalGauge(def, v, unsupported, look, image, Modifier.fillMaxSize(), peak, fonts)
            // ランプは条件判定をならし前の値で行う
            GaugeStyle.LAMP -> LampGauge(def, if (unsupported) null else value, unsupported, look, image, Modifier.fillMaxSize(), fonts)
            // ボタン: ランプの見た目で、押した直後だけ点灯する。名前 (表示名) だけ出す
            GaugeStyle.BUTTON -> LampGauge(
                def, null, false, look.copy(showValue = false, showUnit = false), image, Modifier.fillMaxSize(), fonts,
                forceOn = buttonOn ?: (peakKey != null && ButtonActions.lit(peakKey)),
            )
            GaugeStyle.TABLE -> TableGauge(
                series.ifEmpty { listOf(ChartSeries(def, value)) }, look, fonts, Modifier.fillMaxSize(),
            )
            GaugeStyle.MONITOR -> MonitorGauge(
                series.ifEmpty { listOf(ChartSeries(def, value)) }, look, fonts, interactive, Modifier.fillMaxSize(), historySlot,
            )
            GaugeStyle.CHART -> ChartGauge(
                series.ifEmpty { listOf(ChartSeries(def, value)) }, look, fonts, interactive, Modifier.fillMaxSize(), historySlot,
            )
            GaugeStyle.IMAGE -> PictureObject(look, image, Modifier.fillMaxSize(), placeholder = !interactive)
            GaugeStyle.MAP -> MapObject(look, Modifier.fillMaxSize(), id = peakKey, interactive = interactive)
            GaugeStyle.POLY -> PolyGauge(def, v, unsupported, look, image, Modifier.fillMaxSize(), fonts, peak, ret)
        }
        // 背景からのくぼみ (バー・デジタル・地図: 角の丸い四角の穴)
        if (look.recessDepth > 0f && (style == GaugeStyle.BAR || style == GaugeStyle.DIGITAL || style == GaugeStyle.MAP)) {
            val fx = remember { FxLayer("recessRect") }
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                // 穴の形は、中身 (パネル・地図) の形に合わせる
                val (rect, corner) = recessRectOf(size, look, style)
                fx.draw(this, listOf(look.recessDepth, rect, corner)) {
                    drawRecessRect(rect, corner, look.recessDepth)
                }
            }
        }
        // メーターいっぱいに大きく出す表示: 最大値の更新 (優先) か、タップしたときの今の値と最大値
        val peakShowing = popVisible || (PeakPop.current?.let { it.key == peakKey && it.visible } == true)
        if (look.tapPop) androidx.compose.runtime.LaunchedEffect(peakShowing) { if (peakShowing) tapVisible = false }
        val cardPop: CardPop? = when {
            popWanted && peak != null && look.peakPop == "CARD" && popVisible ->
                CardPop(def.format(peak), def.unitText, null, look.peakPopColor, fonts.text, look.peakPopBg, true)
            look.tapPop && tapVisible && !peakShowing ->
                CardPop(if (value != null && !unsupported) def.format(value) else "--", def.unitText, peak?.let { "MAX " + def.format(it) },
                    look.tapPopColor, fonts.text, look.tapPopBg, true)
            else -> null
        }
        // 消えるときも中身はそのまま (フェードで消すため)
        var lastPop by remember { mutableStateOf<CardPop?>(null) }
        if (cardPop != null) lastPop = cardPop
        val shownPop = cardPop ?: lastPop?.copy(visible = false)
        if (popsOnTop && peakKey != null) {
            // ほかのメーターより手前に描いてもらう (ダッシュボード)
            androidx.compose.runtime.SideEffect { CardPops.put(peakKey, shownPop) }
            androidx.compose.runtime.DisposableEffect(peakKey) { onDispose { CardPops.put(peakKey, null) } }
        } else if (shownPop != null) {
            PeakPopText(shownPop.text, shownPop.unit, null, shownPop.color, shownPop.font, shownPop.visible, Modifier.fillMaxSize(), shownPop.bg, sub = shownPop.sub)
        }
    }
}

@Composable
fun rememberGaugeImage(name: String?): ImageBitmap? = com.obdmeter.ui.rememberGaugeImage(name)


/**
 * 生の値をそのまま描くと、アイドリングの ±数 rpm の揺れで数字と針が震えて見える。
 * 指数移動平均でならし、[DISPLAY_INTERVAL_MS] ごとに表示用の値を更新し、
 * さらに [PidDef.displayStep] 単位 (回転数なら 10rpm) に丸める。
 */
@Composable
private fun rememberDisplayValue(def: PidDef, value: Double?, smoothing: Float = 0.5f): Double? {
    val latest by rememberUpdatedState(value)
    var shown by remember(def.key) { mutableStateOf(value) }
    LaunchedEffect(def.key, smoothing) {
        var ema = Double.NaN
        // なめらかさ: 0 → ならさず短い間隔で更新、0.5 → 従来 (半分ずつ近づける・200ms)、1 → ゆっくり
        val alpha = smoothingAlpha(smoothing)
        val interval = displayIntervalMs(smoothing)
        while (true) {
            val x = latest
            if (x == null) {
                ema = Double.NaN
                shown = null
            } else {
                ema = if (ema.isNaN()) x else ema + (x - ema) * alpha
                val step = def.displayStep
                shown = if (step > 0) com.obdmeter.util.jround(ema / step) * step else ema
            }
            delay(interval)
        }
    }
    return shown
}



@Composable
internal fun animated(def: PidDef, value: Double?, smoothing: Float = 0.5f): Float {
    // 値が一瞬途切れても針を 0 に戻さず、最後の位置で止めておく (ちらつき防止)
    val last = remember { floatArrayOf(0f) }
    val target = value?.let { fraction(def, it) }?.also { last[0] = it } ?: last[0]
    // 表示値の更新間隔と同じ長さで等速に動かし、次の値へ途切れなくつなぐ
    return animateFloatAsState(target, tween(displayIntervalMs(smoothing).toInt(), easing = LinearEasing), label = "gauge").value
}

/** 画像を縦横比を保ったまま、[center] を中心に一辺 [box] の正方形に収めて描く */
/** 背景画像の明るさ・コントラストの色の変換 (そのままなら null) */
internal fun GaugeLook.imageFilter(): androidx.compose.ui.graphics.ColorFilter? =
    imageColorFilter(imageBrightness, imageContrast, imageTint, imageTintStrength)

/**
 * 画像の色の変換: 着色 (明るさだけを残して [tint] の色に染め、元の色と [tintStrength] の割合で混ぜる) のあと、
 * コントラスト (中間の灰色を中心に広げる)・明るさ (全体に足す)。何もしなければ null
 */
internal fun imageColorFilter(brightness: Float, contrast: Float, tint: Color?, tintStrength: Float): androidx.compose.ui.graphics.ColorFilter? {
    val s = if (tint == null) 0f else tintStrength.coerceIn(0f, 1f)
    if (brightness == 0f && contrast == 1f && s == 0f) return null
    val c = contrast
    val t = 128f * (1f - c) + 255f * brightness
    // 着色: 各色 = (1 - s) × 元の色 + s × 明るさ × 着色の色
    val lum = floatArrayOf(0.299f, 0.587f, 0.114f)
    val tc = floatArrayOf(tint?.red ?: 1f, tint?.green ?: 1f, tint?.blue ?: 1f)
    val m = FloatArray(20)
    for (row in 0..2) {
        for (col in 0..2) {
            val id = if (row == col) 1f else 0f
            m[row * 5 + col] = c * ((1f - s) * id + s * tc[row] * lum[col])
        }
        m[row * 5 + 4] = t
    }
    m[18] = 1f
    return androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(m))
}

/** 画像の発光の指定 ([radius] = 広がり px) */
internal class ImageGlow(val color: Color, val strength: Float, val radius: Float)

/** メーターの画像の発光 (広がりは [base] (メーターの短い辺) に対する割合)。発光しなければ null */
internal fun GaugeLook.imageGlowSpec(base: Float): ImageGlow? =
    if (imageGlow <= 0f) null else ImageGlow(imageGlowColor, imageGlow, base * imageGlowSize)

/**
 * 画像の発光の層: 画像の形を発光の色で塗り、少しずつずらして重ねてぼかしたもの (周りに [pad] の余白付き)。
 * 重ねる回数が多いので、小さく作って [FxBitmapCache] に取っておき、描くときに広げて貼る
 */
internal fun DrawScope.imageGlowLayer(image: ImageBitmap, dw: Int, dh: Int, glow: ImageGlow): Pair<ImageBitmap, Int> {
    val pad = kotlin.math.ceil(glow.radius * 1.2f + 2f).toInt()
    val key = listOf("imgGlow", image, dw, dh, glow.color, glow.strength, glow.radius)
    FxBitmapCache.get(key)?.firstOrNull()?.let { return it to pad }
    val k = if (glow.radius > 6f) (6f / glow.radius).coerceIn(0.15f, 1f) else 1f
    val bw = kotlin.math.ceil((dw + pad * 2) * k).toInt().coerceAtLeast(1)
    val bh = kotlin.math.ceil((dh + pad * 2) * k).toInt().coerceAtLeast(1)
    val sw = kotlin.math.ceil(dw * k).toInt().coerceAtLeast(1)
    val sh = kotlin.math.ceil(dh * k).toInt().coerceAtLeast(1)
    val tint = androidx.compose.ui.graphics.ColorFilter.tint(glow.color, androidx.compose.ui.graphics.BlendMode.SrcIn)
    val taps = buildList {
        add(Offset.Zero)
        val rings = 6
        for (ring in 1..rings) {
            val n = 8 + ring * 4
            val r = glow.radius * k * ring / rings
            for (j in 0 until n) {
                val a = 2 * kotlin.math.PI * j / n + ring * 0.37
                add(Offset((cos(a) * r).toFloat(), (sin(a) * r).toFloat()))
            }
        }
    }
    // 重ねると濃くなるので、1 枚ずつは薄く (全部重なった中心が強さくらいになるように)
    val each = 1f - (1f - (0.95f * glow.strength).coerceIn(0f, 0.999f)).toDouble().pow(1.0 / taps.size).toFloat() * 1f
    val bmp = ImageBitmap(bw, bh)
    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(this, layoutDirection, androidx.compose.ui.graphics.Canvas(bmp),
        androidx.compose.ui.geometry.Size(bw.toFloat(), bh.toFloat())) {
        val p = pad * k
        for (t in taps) {
            drawImage(image, IntOffset.Zero, IntSize(image.width, image.height),
                IntOffset((p + t.x).roundToInt(), (p + t.y).roundToInt()), IntSize(sw, sh), alpha = each, colorFilter = tint)
        }
    }
    FxBitmapCache.put(key, listOf(bmp))
    return bmp to pad
}

/** 画像の発光を、画像を描く場所 ([dst]・[dstSize]) の周りに貼る */
internal fun DrawScope.drawImageGlowAt(image: ImageBitmap, dst: IntOffset, dstSize: IntSize, glow: ImageGlow) {
    val (layer, pad) = imageGlowLayer(image, dstSize.width, dstSize.height, glow)
    drawImage(layer, IntOffset.Zero, IntSize(layer.width, layer.height),
        IntOffset(dst.x - pad, dst.y - pad), IntSize(dstSize.width + pad * 2, dstSize.height + pad * 2),
        blendMode = androidx.compose.ui.graphics.BlendMode.Plus)
}

internal fun DrawScope.drawImageFit(image: ImageBitmap, center: Offset, box: Float, filter: androidx.compose.ui.graphics.ColorFilter? = null,
    glow: ImageGlow? = null) {
    val iw = image.width.toFloat()
    val ih = image.height.toFloat()
    val scale = min(box / iw, box / ih)
    val w = (iw * scale).roundToInt()
    val h = (ih * scale).roundToInt()
    if (glow != null && w > 0 && h > 0) {
        drawImageGlowAt(image, IntOffset((center.x - w / 2f).roundToInt(), (center.y - h / 2f).roundToInt()), IntSize(w, h), glow)
    }
    drawImage(
        image,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(image.width, image.height),
        dstOffset = IntOffset((center.x - w / 2f).roundToInt(), (center.y - h / 2f).roundToInt()),
        dstSize = IntSize(w, h),
        colorFilter = filter,
    )
}

// ---------------------------------------------------------------------------
// アナログ (針) メーター
// ---------------------------------------------------------------------------

@Composable
fun AnalogGauge(
    def: PidDef,
    value: Double?,
    unsupported: Boolean,
    look: GaugeLook,
    image: ImageBitmap?,
    modifier: Modifier = Modifier,
    peak: Double? = null,
    fonts: GaugeFontSet = GaugeFontSet(FontFamily.Monospace, null),
    /** 描く部分 (針を別の層にして、ほかのメーターより手前に出すため) */
    layer: GaugeLayer = GaugeLayer.ALL,
    /** 本体と針の層で針の位置を共有する (本体が書き、針の層が読む) */
    needleState: MutableFloatState? = null,
    /** 最大値の印・針を今の針の位置へ戻している割合 (0 = 最大値の位置、1 = 今の針の位置) */
    peakReturn: Float = 0f,
) {
    // 時計のときは目盛りを 0〜12 (時) にする
    val def = if (look.clock != null) def.copy(min = 0.0, max = 12.0) else def
    // くぼみ・ガラスの反射は重いので、一度画像に描いておき、毎回はその画像を貼るだけにする
    val fx = remember { GaugeFxCache() }
    val tm = rememberTextMeasurer()
    // 目盛りの可変間隔: 値の割合 → 目盛り上の位置 (等間隔なら そのまま)
    val warp = look.scaleWarp
    fun wf(v: Double): Float = ScaleWarp.warp(warp, fraction(def, v))
    val f = if (layer == GaugeLayer.NEEDLE && needleState != null) needleState.floatValue else ScaleWarp.warp(warp, animated(def, value, look.smoothing))
    // 針の画像 (本体の層だけ描くときは読まない)
    val needleImg = if (layer != GaugeLayer.BODY) rememberGaugeImage(look.needleImage) else null
    if (layer == GaugeLayer.BODY && needleState != null) SideEffect { needleState.floatValue = f }
    // 最大値の印・針の位置 (戻している間は今の針の位置へ近づける)
    val pf = peak?.let { val p = wf(it); p + (f - p) * peakReturn.coerceIn(0f, 1f) }
    val warn = isWarn(def, value)
    Canvas(modifier) {
        val d = min(size.width, size.height)
        val center = Offset(size.width / 2, size.height / 2)
        val outer = d / 2
        // 針の回転の中心 (目盛り・弧もここを中心に描く)。文字盤・リング・名前・数値はメーターの中心のまま
        val pc = Offset(center.x + d * look.pivotX, center.y + d * look.pivotY)
        val shifted = look.pivotX != 0f || look.pivotY != 0f
        // 目盛りの縦横比 (縦の半径 / 横の半径。1 = 真円)。目盛り・弧は楕円の上に並べる (角度は楕円の媒介変数)
        val q = look.scaleRoundness
        val innerCircle by lazy { Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, outer - ringWidthFor(look, d))) } }

        val ringWidth = ringWidthFor(look, d)
        // 目盛り・弧の基準半径
        val gaugeR = (outer - ringWidth - d * 0.01f) * look.tickRadius
        val rawStroke = d * 0.045f * look.arcWidth
        // 現在値の弧が無い (OFF か太さ 0) ときは、レッドゾーンを目盛りの範囲の外側寄せに描く
        val arcHidden = !look.showValueArc || rawStroke <= 0f
        // 目盛りの外側に弧の場所を空けるのは、弧か背景の弧を描くときだけ
        val stroke = if (arcHidden && !look.showTrack) 0f else rawStroke
        val arcR = gaugeR - stroke / 2
        val arcTopLeft = Offset(pc.x - arcR, pc.y - arcR * q)
        val arcSize = Size(arcR * 2, arcR * 2 * q)
        // 端を丸くするときは、丸みの分だけ角度を内側に詰めて全体の範囲を変えない
        val capInset = if (look.arcRoundCap && arcR > 0f) com.obdmeter.util.toDegrees((stroke / 2 / arcR).toDouble()).toFloat()
            .coerceAtMost(abs(look.sweep) / 4) else 0f
        // 反時計回りのときは振れ幅が負 (角度が減る向き)
        val dir = if (look.sweep < 0f) -1f else 1f
        val start = look.startAngle + capInset * dir
        val sweep = look.sweep - capInset * 2 * dir
        val cap = if (look.arcRoundCap) StrokeCap.Round else StrokeCap.Butt
        // 目盛りの位置 (レッドゾーンを内側に描くときにも使う)
        val tickOuter = gaugeR - stroke - d * 0.008f
        fun hand(frac: Float, lengthMul: Float, widthMul: Float, color: Color, tailMul: Float) {
            val a = com.obdmeter.util.toRadians((start + sweep * frac).toDouble())
            // 楕円の目盛りのときは、針は目盛りの点の向きに向け、長さも目盛りまでに合わせる
            val ux = cos(a).toFloat()
            val uy = q * sin(a).toFloat()
            val un = kotlin.math.sqrt(ux * ux + uy * uy).coerceAtLeast(1e-6f)
            val ca = ux / un
            val sa = uy / un
            val len = tickOuter * lengthMul * un
            // 根元を外側にずらすときは、中心を空けて外側だけに描く (尾は無し)
            val tail = if (look.needleStart > 0f) -min(tickOuter * look.needleStart * un, len * 0.95f) else tickOuter * lengthMul * tailMul
            val baseW = d * 0.016f * widthMul
            // 中心を空けた短い針は、先細りを弱くして棒に近い形にする
            val tipW = baseW * (if (look.needleStart > 0f) 0.75f else 0.35f)
            val needle = Path().apply {
                // 尾の端 → 根元 → 先端 → 根元 → 尾の端 (針の向きに垂直な方向へ幅を取る)
                moveTo(pc.x - tail * ca - baseW * sa, pc.y - tail * sa + baseW * ca)
                lineTo(pc.x + len * ca - tipW * sa, pc.y + len * sa + tipW * ca)
                lineTo(pc.x + len * ca + tipW * sa, pc.y + len * sa - tipW * ca)
                lineTo(pc.x - tail * ca + baseW * sa, pc.y - tail * sa - baseW * ca)
                close()
            }
            // 針の影 (文字盤から少し浮いているように、右下へずらしてぼかす)
            if (look.needleShadow) drawSoftShadow(needle, d * 0.012f, d * 0.02f, d * 0.012f, 0.45f * look.shadowStrength)
            // 針の発光 (針の色で、外側ほど薄く広げる。ぼかしを使わないので軽い)
            if (look.needleGlow > 0f) {
                val g = look.needleGlow
                drawPath(needle, color.copy(alpha = 0.08f * g), style = Stroke(d * 0.09f * g + 2f, join = StrokeJoin.Round, cap = StrokeCap.Round))
                drawPath(needle, color.copy(alpha = 0.14f * g), style = Stroke(d * 0.055f * g + 2f, join = StrokeJoin.Round, cap = StrokeCap.Round))
                drawPath(needle, color.copy(alpha = 0.22f * g), style = Stroke(d * 0.03f * g + 2f, join = StrokeJoin.Round, cap = StrokeCap.Round))
                drawPath(needle, color.copy(alpha = 0.35f * g), style = Stroke(d * 0.012f * g + 1f, join = StrokeJoin.Round, cap = StrokeCap.Round))
            }
            drawPath(needle, color)
        }

        if (layer != GaugeLayer.NEEDLE) {

        // 背景色で文字盤を塗り、その上に背景画像 (透過した画像なら背景色が透けて見える)。目盛りや針は上から描く
        look.faceColor?.let { c ->
            val fc = if (image != null) Offset(center.x + d * look.imageOffsetX, center.y + d * look.imageOffsetY) else center
            val fr = (outer - ringWidth / 2) * look.faceScale
            val rect = androidx.compose.ui.geometry.Rect(fc, fr)
            // センター穴: 背景色を輪にして、中心は下 (カードの背景) が見えるようにする
            val facePath = Path().apply {
                addOval(rect)
                if (look.faceHole > 0f) { addOval(androidx.compose.ui.geometry.Rect(fc, fr * look.faceHole)); fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd }
            }
            drawPath(facePath, c)
            drawPanel(facePath, rect, look.panelStyle, look.panelDepth, look.panelGloss)
        }
        if (image != null) {
            drawImageFit(image, Offset(center.x + d * look.imageOffsetX, center.y + d * look.imageOffsetY), d * look.imageScale, look.imageFilter(), look.imageGlowSpec(d))
        }

        // 外周リング
        if (ringWidth > 0f) drawRing(look, center, outer, ringWidth)
        // 針の中心をずらしたときは、目盛り・弧をリングの内側で切る
        val clipScale = shifted
        if (clipScale) { drawContext.canvas.save(); drawContext.canvas.clipPath(innerCircle) }

        // ---- 現在値の弧の飾り (破線・範囲で色分け・発光。バー表示と同じ設定) ----
        val segs = look.barSegments
        val gapFrac = if (segs > 0) look.barSegmentGap / segs else 0f
        val arcBase = if (warn && !look.barZoneColors) GaugeColors.Warn else look.accent
        fun zoneCol(p: Float): Color {
            if (!look.barZoneColors) return arcBase
            val v = def.min + (def.max - def.min) * ScaleWarp.unwarp(warp, p)
            val z = look.redZone
            if (z != null && v >= z.start && v <= z.endInclusive) return look.redZoneColor
            val m = look.barMidFrom
            if (m != null && v >= m) return look.barMidColor
            return look.accent
        }
        fun offCol(p: Float): Color = look.trackColor ?: look.barOffColor
            ?: if (look.barZoneColors || look.arcGlow > 0f) zoneCol(p).copy(alpha = 0.13f) else GaugeColors.Track
        fun arcPiece(p0: Float, p1: Float, color: Color, glow: Boolean, pieceCap: StrokeCap) {
            if (p1 <= p0) return
            val a0 = start + sweep * p0
            val sw = sweep * (p1 - p0)
            if (glow && look.arcGlow > 0f) {
                val g = look.arcGlow
                // 破線のときは角のまま光らせる (丸いにじみがマスの外にはみ出さないように)
                val gc = if (segs > 0) StrokeCap.Butt else StrokeCap.Round
                drawArc(color.copy(alpha = 0.14f * g), a0, sw, false, arcTopLeft, arcSize, style = Stroke(stroke + d * 0.05f * g, cap = gc))
                drawArc(color.copy(alpha = 0.28f * g), a0, sw, false, arcTopLeft, arcSize, style = Stroke(stroke + d * 0.02f * g, cap = gc))
            }
            drawArc(color, a0, sw, false, arcTopLeft, arcSize, style = Stroke(stroke, cap = pieceCap))
        }
        /** [lo, hi] を塗る (破線ならマスごと、実線なら色の切れ目ごと) */
        fun fillArc(lo: Float, hi: Float, colorAt: (Float) -> Color, glow: Boolean) {
            if (segs > 0) {
                for (i in 0 until segs) {
                    val mid = (i + 0.5f) / segs
                    if (mid < lo || mid > hi) continue
                    arcPiece(i.toFloat() / segs + gapFrac / 2, (i + 1f) / segs - gapFrac / 2, colorAt(mid), glow, StrokeCap.Butt)
                }
            } else if (hi > lo) {
                val cuts = mutableListOf(lo, hi)
                if (look.barZoneColors) {
                    look.barMidFrom?.let { cuts += wf(it) }
                    look.redZone?.let { cuts += wf(it.start); cuts += wf(it.endInclusive) }
                }
                val pts = cuts.filter { it in lo..hi }.distinct().sorted()
                for (j in 0 until pts.size - 1) {
                    // 端を丸くするときは、全体の両端だけ丸くする
                    val c = if (look.arcRoundCap && pts.size == 2) StrokeCap.Round else StrokeCap.Butt
                    arcPiece(pts[j], pts[j + 1], colorAt((pts[j] + pts[j + 1]) / 2), glow, c)
                }
            }
        }
        val styledArc = segs > 0 || look.barZoneColors || look.arcGlow > 0f

        if (look.showTrack && stroke > 0f) {
            if (segs > 0) fillArc(0f, 1f, ::offCol, false)
            else drawArc(look.trackColor ?: GaugeColors.Track, start, sweep, false, arcTopLeft, arcSize, style = Stroke(stroke, cap = cap))
        }
        val majorLen = d * 0.05f * look.majorTickLength
        val minorLen = d * 0.025f * look.minorTickLength
        val zoneInsideW = d * 0.025f
        // 色分けするときは、レッドゾーンは弧の色で表すので帯は描かない (弧が無いときは帯で描く)
        look.redZone?.takeIf { arcHidden || !look.barZoneColors }?.let { z ->
            val s = wf(z.start)
            val e = wf(z.endInclusive)
            if (e > s) {
                if (arcHidden) {
                    // 目盛りの範囲内の外側寄せに帯で描く (目盛りは上から重ねて描く)
                    val zr = tickOuter - zoneInsideW / 2
                    drawArc(look.redZoneColor, start + sweep * s, sweep * (e - s), false,
                        Offset(pc.x - zr, pc.y - zr * q), Size(zr * 2, zr * 2 * q),
                        style = Stroke(zoneInsideW, cap = StrokeCap.Butt))
                } else {
                    drawArc(look.redZoneColor, start + sweep * s, sweep * (e - s), false, arcTopLeft, arcSize,
                        style = Stroke(max(stroke, d * 0.02f), cap = StrokeCap.Butt))
                }
            }
        }
        if (value != null && look.showValueArc && stroke > 0f) {
            val arcColor = if (warn) GaugeColors.Warn else look.accent
            if (styledArc) fillArc(0f, f, ::zoneCol, true)
            else drawArc(arcColor, start, sweep * f, false, arcTopLeft, arcSize, style = Stroke(stroke, cap = cap))
            // 弧の先の丸い点 (ピーク値を出すときは、点をピーク値の位置に置いて印にする)
            if (look.arcTipDot && !(peak != null && look.peakMark)) {
                val ta = com.obdmeter.util.toRadians((start + sweep * f).toDouble())
                val tp = Offset(pc.x + arcR * cos(ta).toFloat(), pc.y + q * arcR * sin(ta).toFloat())
                drawCircle(look.arcTipColor, stroke * 0.32f, tp)
            }
        }

        // 目盛り (主・小) と数字。発光させるときは光のにじみが重いので、一度画像に描いておく
        val scale = TickScale.of(def.min, def.max, look.majorDivisions)
        val labelSize = (d * 0.07f * look.labelSize).toSp()
        // 最大値が主目盛りの切れ目に来ないときも、最大値に目盛りと数字を必ず入れる
        val regular = scale.values(def.max)
        val endExtra = regular.isNotEmpty() && def.max - regular.last() > scale.step * 0.01
        val majors = if (endExtra) regular + def.max else regular
        // 最大値のすぐ手前の主目盛りは、数字が重なるので数字を出さない (目盛りは描く)
        val hideLabelAt = if (endExtra && def.max - regular.last() < scale.step * 0.5) regular.lastIndex else -1
        // 可変間隔で狭くした区間は数字が重なるので、近すぎる数字は間引く (最大値の数字は残す)
        val labelHidden = BooleanArray(majors.size)
        if (warp != null && majors.size > 1) {
            val labelR0 = tickOuter - (if (look.showTicks) majorLen else d * 0.05f) - d * 0.06f * look.labelSize - d * look.labelGap
            val minGap = d * 0.07f * look.labelSize * 1.6f
            fun dist(i: Int, j: Int) = abs(wf(majors[i]) - wf(majors[j])) * abs(sweep) * (kotlin.math.PI.toFloat() / 180f) * max(labelR0, 1f)
            var last = -1
            for (i in majors.indices) {
                if (i == hideLabelAt) continue
                if (last >= 0 && dist(i, last) < minGap) {
                    if (i == majors.lastIndex) labelHidden[last] = true else { labelHidden[i] = true; continue }
                }
                last = i
            }
        }
        // 数字の真ん中の位置 (目盛りの内側、または目盛りの内側の端の右に左寄せ)
        val labelStyle = TextStyle(color = look.labelColor, fontFamily = fonts.label, fontSize = labelSize)
        fun labelText(i: Int, t: Double) = if (look.clock != null && t == 0.0) "12" else scale.label(t)
        fun labelShown(i: Int) = look.showLabels && i != hideLabelAt && !labelHidden[i] && (i % look.labelEvery == 0 || i == majors.lastIndex)
        fun labelCenter(t: Double, text: String): Pair<Offset, Float> {
            val a = com.obdmeter.util.toRadians((start + sweep * wf(t)).toDouble())
            val ox = d * look.labelOffsetX; val oy = d * look.labelOffsetY
            return if (look.labelAnchor == "RIGHT") {
                val inner = tickOuter - (if (look.showTicks) majorLen else d * 0.05f)
                val w = tm.measure(text, labelStyle).size.width.toFloat()
                val x0 = pc.x + inner * cos(a).toFloat() + d * 0.02f + d * look.labelGap
                Offset(x0 + w / 2 + ox, pc.y + q * inner * sin(a).toFloat() + oy) to w
            } else {
                val labelR = tickOuter - (if (look.showTicks) majorLen else d * 0.05f) - d * 0.06f * look.labelSize - d * look.labelGap
                val w = if (look.unitAtLastLabel) tm.measure(text, labelStyle).size.width.toFloat() else 0f
                Offset(pc.x + labelR * cos(a).toFloat() + ox, pc.y + q * labelR * sin(a).toFloat() + oy) to w
            }
        }
        fun DrawScope.tick(a: Offset, b: Offset, w: Float) {
            if (look.scaleGlow > 0f) {
                drawLine(look.tickColor.copy(alpha = 0.16f * look.scaleGlow), a, b, strokeWidth = w + d * 0.03f * look.scaleGlow, cap = StrokeCap.Round)
                drawLine(look.tickColor.copy(alpha = 0.30f * look.scaleGlow), a, b, strokeWidth = w + d * 0.012f * look.scaleGlow, cap = StrokeCap.Round)
            }
            drawLine(look.tickColor, a, b, strokeWidth = w)
        }
        val drawScale: DrawScope.() -> Unit = {
        // 目盛りの外側の線 (最小 → 最大。外側の縁を目盛りの外端にそろえる)
        if (look.scaleOutline) {
            val lw = d * 0.008f
            val r = tickOuter - lw / 2
            val tl = Offset(pc.x - r, pc.y - r * q)
            val sz = Size(r * 2, r * 2 * q)
            if (look.scaleGlow > 0f) {
                drawArc(look.tickColor.copy(alpha = 0.16f * look.scaleGlow), start, sweep, false, tl, sz, style = Stroke(lw + d * 0.03f * look.scaleGlow, cap = StrokeCap.Round))
                drawArc(look.tickColor.copy(alpha = 0.30f * look.scaleGlow), start, sweep, false, tl, sz, style = Stroke(lw + d * 0.012f * look.scaleGlow, cap = StrokeCap.Round))
            }
            drawArc(look.tickColor, start, sweep, false, tl, sz, style = Stroke(lw, cap = StrokeCap.Butt))
        }
        for ((i, t) in majors.withIndex()) {
            // 時計の 12 は 0 と同じ場所なので、0 を「12」として描き、最後の 12 は描かない
            if (look.clock != null && i == majors.lastIndex && t >= def.max) continue
            val a = com.obdmeter.util.toRadians((start + sweep * wf(t)).toDouble())
            if (look.showTicks) tick(
                Offset(pc.x + (tickOuter - majorLen) * cos(a).toFloat(), pc.y + q * (tickOuter - majorLen) * sin(a).toFloat()),
                Offset(pc.x + tickOuter * cos(a).toFloat(), pc.y + q * tickOuter * sin(a).toFloat()),
                d * 0.012f * look.majorTickWidth)
            if (labelShown(i)) {
                // 数字は主目盛りの内側 (主目盛りを描かないときも、標準の長さの位置を基準にする)
                val text = labelText(i, t)
                drawCenteredGlowText(tm, text, labelCenter(t, text).first, labelStyle, look.scaleGlow, d * 0.07f * look.labelSize)
            }
            // 小目盛り
            if (look.showTicks && look.minorDivisions > 0 && (i < majors.lastIndex)) {
                val next = majors[i + 1]
                // 小目盛りの数が奇数なら、真ん中 (主目盛りの中間の値) を長めに描ける
                val mid = if (look.midTick && look.minorDivisions % 2 == 1) (look.minorDivisions + 1) / 2 else -1
                // 最大値までの半端な区間は、ほかの区間と同じ間隔で、最大値の手前まで描く
                val seg = if (endExtra && i == majors.lastIndex - 1) scale.step else next - t
                for (k in 1..look.minorDivisions) {
                    val tv = t + seg * k / (look.minorDivisions + 1)
                    if (tv >= next - seg * 1e-6) break
                    val b = com.obdmeter.util.toRadians((start + sweep * wf(tv)).toDouble())
                    val len = if (k == mid) max(minorLen, majorLen * look.midTickLength) else minorLen
                    tick(
                        Offset(pc.x + (tickOuter - len) * cos(b).toFloat(), pc.y + q * (tickOuter - len) * sin(b).toFloat()),
                        Offset(pc.x + tickOuter * cos(b).toFloat(), pc.y + q * tickOuter * sin(b).toFloat()),
                        (if (k == mid) d * 0.009f else d * 0.006f) * look.minorTickWidth)
                }
            }
        }
        }
        if (look.scaleGlow > 0f) {
            fx.scale.draw(this, listOf(
                look.tickColor, look.labelColor, look.majorDivisions, look.minorDivisions, look.midTick, look.midTickLength, look.scaleOutline,
                look.majorTickLength, look.minorTickLength, look.labelGap, warp,
                look.majorTickWidth, look.minorTickWidth, look.labelEvery, look.labelAnchor, look.labelOffsetX, look.labelOffsetY,
                look.labelSize, look.showTicks, look.showLabels, look.scaleGlow, start, sweep, def.min, def.max, pc, q, tickOuter,
                fonts.label, d,
            ), drawScale)
        } else drawScale()

        // 弧の先の丸い点を付けるときは、その点をピーク値の印にする (弧の上、ピーク値の位置)
        if (pf != null && look.peakMark && look.arcTipDot && stroke > 0f) {
            val pa = com.obdmeter.util.toRadians((start + sweep * pf).toDouble())
            val pp = Offset(pc.x + arcR * cos(pa).toFloat(), pc.y + q * arcR * sin(pa).toFloat())
            drawCircle(look.peakColor, stroke * 0.32f, pp)
        }
        // ピーク値の印 (目盛りの外側から内側に向いた三角形)
        if (pf != null && look.peakMark && !(look.arcTipDot && stroke > 0f)) {
            val pa = com.obdmeter.util.toRadians((start + sweep * pf).toDouble())
            // 楕円の上の点の向き
            val ux = cos(pa).toFloat()
            val uy = q * sin(pa).toFloat()
            val un = kotlin.math.sqrt(ux * ux + uy * uy).coerceAtLeast(1e-6f)
            val ca = ux / un
            val sa = uy / un
            val tip = (gaugeR - stroke - d * 0.01f) * un
            val base = (gaugeR + d * 0.005f) * un
            val half = d * 0.022f
            val path = Path().apply {
                moveTo(pc.x + tip * ca, pc.y + tip * sa)
                lineTo(pc.x + base * ca - half * sa, pc.y + base * sa + half * ca)
                lineTo(pc.x + base * ca + half * sa, pc.y + base * sa - half * ca)
                close()
            }
            drawPath(path, look.peakColor)
        }

        if (clipScale) drawContext.canvas.restore()

        // 名前・数値・単位 (目盛りを大きく外へ出しても、文字の位置は従来の範囲 (外周の 120%) までで決める)
        val textR = min(gaugeR, (outer - ringWidth - d * 0.01f) * 1.2f)
        if (look.showName) {
            drawCenteredGlowText(tm, def.shortName,
                Offset(center.x + d * look.nameOffsetX, center.y - textR * 0.38f + d * look.nameOffsetY),
                TextStyle(color = look.nameColor, fontFamily = fonts.label, fontSize = (d * 0.07f * look.tableNameSize).toSp(), fontWeight = FontWeight.Medium),
                look.scaleGlow, d * 0.07f * look.tableNameSize)
        }
        val valueY = center.y + textR * look.valuePosition
        val valueX = center.x + textR * look.valueOffsetX
        // 数値の後ろの背景 (デジタルメーターと同じ背景色・立体感・くぼみ)
        look.valueBgColor?.let { bg ->
            val sz = Size(d * look.valueBgW, d * look.valueBgH)
            val rect = androidx.compose.ui.geometry.Rect(
                Offset(valueX + d * look.valueBgX - sz.width / 2, valueY + d * look.valueBgY - sz.height / 2), sz)
            val corner = min(sz.width, sz.height) * look.valueBgCorner
            drawRoundRect(bg, rect.topLeft, sz, CornerRadius(corner, corner))
            val path = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(rect, CornerRadius(corner, corner))) }
            drawPanel(path, rect, look.valueBgPanelStyle, look.valueBgPanelDepth, look.valueBgGloss)
            if (look.valueBgRecess > 0f) drawRecessRect(rect, corner, look.valueBgRecess)
        }
        if (look.showValue) {
            val valueText = if (unsupported) "非対応" else look.formatValue(def, value)
            val vColor = if (warn) GaugeColors.Warn else look.valueColor
            val vSize = d * (if (unsupported) 0.09f else 0.13f) * look.valueSize
            val style = TextStyle(color = vColor, fontSize = vSize.toSp(), fontWeight = FontWeight.Bold, fontFamily = fonts.value,
                shadow = glowShadow(vColor, look.glow, vSize))
            if (look.ghostDigits && !unsupported) {
                // 消えている 7 セグ (8) を中央に置き、数値はその右端にそろえる
                val ghost = tm.measure(ghostText(def), style.copy(color = look.valueColor.copy(alpha = look.ghostAlpha), shadow = androidx.compose.ui.graphics.Shadow.None))
                val gx = valueX - ghost.size.width / 2f
                val gy = valueY - ghost.size.height / 2f
                drawTextHit(ghost, topLeft = Offset(gx, gy))
                val vl = tm.measure(valueText, style)
                drawTextHit(vl, topLeft = Offset(gx + ghost.size.width - vl.size.width, gy))
            } else {
                drawCenteredText(tm, valueText, Offset(valueX, valueY), style)
            }
        }
        if (look.showUnit && look.unitAtLastLabel && majors.isNotEmpty() && labelShown(majors.lastIndex)) {
            // 単位を最大値の数字のすぐ右に (下端を数字の下端にそろえる)
            val t = majors.last()
            val text = labelText(majors.lastIndex, t)
            val (c, w) = labelCenter(t, text)
            val uStyle = TextStyle(color = look.unitColor, fontFamily = fonts.label, fontSize = (d * 0.055f * look.tableUnitSize).toSp())
            val ul = tm.measure(def.unitText + scale.unitSuffix, uStyle)
            val lh = tm.measure(text, labelStyle).size.height
            drawCenteredGlowText(tm, def.unitText + scale.unitSuffix,
                Offset(c.x + w / 2 + d * 0.01f + ul.size.width / 2f + d * look.unitOffsetX, c.y + (lh - ul.size.height) / 2f * 0.6f + d * look.unitOffsetY),
                uStyle, look.scaleGlow, d * 0.055f * look.tableUnitSize)
        } else if (look.showUnit) {
            drawCenteredGlowText(tm, def.unitText + scale.unitSuffix,
                Offset(valueX + d * look.unitOffsetX, valueY + d * 0.1f * max(look.valueSize, 0.6f) + d * look.unitOffsetY),
                TextStyle(color = look.unitColor, fontFamily = fonts.label, fontSize = (d * 0.055f * look.tableUnitSize).toSp()),
                look.scaleGlow, d * 0.055f * look.tableUnitSize)
        }
        if (peak != null && look.showPeakValue) {
            drawCenteredText(tm, "MAX " + def.format(peak),
                // ずれは文字盤の大きさに対する割合 (メーターの縦横比が変わっても同じ位置になるように)
                Offset(valueX + d * look.peakTextX, valueY + d * 0.17f * max(look.valueSize, 0.6f) + d * look.peakTextY),
                TextStyle(color = look.peakTextColor, fontSize = (d * 0.05f * look.peakTextSize).toSp(), fontFamily = fonts.text))
        }
        // 背景からのくぼみ (縁から内側へ落ちる影と、下の縁の光)
        if (look.recessDepth > 0f) fx.recess.draw(this, listOf(center, outer, look.recessDepth)) { drawRecess(center, outer, look.recessDepth) }
        }

        // 針 (根元が太く先が細い形) と中心のノブ。数値などより手前に描く
        if (layer != GaugeLayer.BODY) {
        if (shifted) { drawContext.canvas.save(); drawContext.canvas.clipPath(innerCircle) }
        // 最大値の針 (最大値の位置に残す針。本当の針の 1 つ奥)
        if (pf != null && look.peakNeedle && look.clock == null) {
            hand(pf, look.needleLength * look.peakNeedleLength, look.needleWidth * look.peakNeedleWidth, look.peakNeedleColor, look.needleTail)
        }
        val clock = look.clock
        if (value != null && look.showNeedle && clock != null) {
            // 時計: 値はその日の 0 時からの秒数。時・分針はなめらかに、秒針は設定で 1 秒ごと
            val sec = ((value % 60.0) + 60.0) % 60.0
            val hf = (((value / 3600.0) % 12.0 + 12.0) % 12.0 / 12.0).toFloat()
            val mf = ((((value / 60.0) % 60.0) + 60.0) % 60.0 / 60.0).toFloat()
            val sf = ((if (clock.secondSmooth) sec else kotlin.math.floor(sec)) / 60.0).toFloat()
            for ((h, fr) in listOf(clock.hour to hf, clock.minute to mf, clock.second to sf)) {
                if (h == null) continue
                hand(fr, h.length * look.needleLength, h.width * look.needleWidth, h.color ?: look.needleColor, look.needleTail)
            }
        } else if (value != null && look.showNeedle) {
            if (needleImg != null) {
                // 針の画像: 画像の中心を軸にして、針の角度に回す (縦横比はそのまま、大きさはメーターの直径に対する比率)
                val a = start + sweep * f
                // 回転軸 (画像の中の位置) が針の軸 pc に来るように、画像の中心をずらす
                val box = d * look.needleImageScale
                val k = min(box / needleImg.width, box / needleImg.height)
                val ic = Offset(pc.x + (0.5f - look.needleImagePivotX) * needleImg.width * k, pc.y + (0.5f - look.needleImagePivotY) * needleImg.height * k)
                withTransform({ rotate(a + 90f - look.needleImageAngle, pc) }) { drawImageFit(needleImg, ic, box) }
            } else hand(f, look.needleLength, look.needleWidth, if (warn) GaugeColors.Warn else look.needleColor, look.needleTail)
        }
        if (look.showNeedle && look.knobSize > 0f) {
            val kr = d * 0.035f * look.knobSize
            if (look.needleShadow) drawSoftShadow(Path().apply { addOval(androidx.compose.ui.geometry.Rect(pc, kr)) },
                d * 0.01f, d * 0.016f, d * 0.012f, 0.45f * look.shadowStrength)
            val kc = look.knobColor ?: look.needleColor
            drawCircle(kc, kr, pc)
            // ノブの立体感 (左上が明るく右下が暗い)
            drawCircle(
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.35f)),
                    start = Offset(pc.x - kr, pc.y - kr), end = Offset(pc.x + kr, pc.y + kr),
                ),
                kr, pc,
            )
            drawCircle(Color(0xFF20242B), kr * 0.4f, pc)
        }
        if (shifted) drawContext.canvas.restore()
        // ガラスの反射 (針より手前)
        if (look.glassStrength > 0f) {
            val gr = look.glassSize?.let { outer * it } ?: (outer - ringWidth)
            fx.glass.draw(this, listOf(center, gr, look.glassStrength, look.glassAngle)) { drawGlass(center, gr, look.glassStrength, look.glassAngle) }
        }

        }
    }
}


internal fun DrawScope.drawCenteredText(tm: TextMeasurer, text: String, center: Offset, style: TextStyle) {
    val layout = tm.measure(text, style)
    drawTextHit(layout, topLeft = Offset(center.x - layout.size.width / 2f, center.y - layout.size.height / 2f))
}

/**
 * 目盛りの数字・名前・単位の発光 ([glow] 0〜1、[size] は文字の大きさ px)。目盛りの線と同じくらい光って見えるように、
 * 広くぼかした光を下に重ねてから、近いぼかしの文字を描く
 */
internal fun DrawScope.drawCenteredGlowText(tm: TextMeasurer, text: String, center: Offset, style: TextStyle, glow: Float, size: Float) {
    val c = style.color
    if (glow > 0f) {
        val wide = style.copy(shadow = androidx.compose.ui.graphics.Shadow(c.copy(alpha = 1f), Offset.Zero, size * 0.35f * glow + 2f))
        drawCenteredText(tm, text, center, wide)
        drawCenteredText(tm, text, center, wide)
    }
    drawCenteredText(tm, text, center, style.copy(shadow = glowShadow(c, glow, size)))
}

/** [drawCenteredText] と同じだが、幅が [maxWidth] を超えるときは文字を縮める */
internal fun DrawScope.drawCenteredTextFit(tm: TextMeasurer, text: String, center: Offset, style: TextStyle, maxWidth: Float) {
    var layout = tm.measure(text, style)
    if (layout.size.width > maxWidth && maxWidth > 0f) {
        layout = tm.measure(text, style.copy(fontSize = style.fontSize * (maxWidth / layout.size.width)))
    }
    drawTextHit(layout, topLeft = Offset(center.x - layout.size.width / 2f, center.y - layout.size.height / 2f))
}

// ---------------------------------------------------------------------------
// バーメーター
// ---------------------------------------------------------------------------

@Composable
fun BarGauge(
    def: PidDef,
    value: Double?,
    unsupported: Boolean,
    look: GaugeLook,
    image: ImageBitmap?,
    modifier: Modifier = Modifier,
    peak: Double? = null,
    fonts: GaugeFontSet = GaugeFontSet(FontFamily.Monospace, null),
    peakReturn: Float = 0f,
) {
    val tm = rememberTextMeasurer()
    val f = animated(def, value, look.smoothing)
    val warn = isWarn(def, value)
    Canvas(modifier) {
        val h = size.height
        val w = size.width
        drawFace(look)
        image?.let { drawImageFit(it, Offset(w / 2 + w * look.imageOffsetX, h / 2 + h * look.imageOffsetY), max(w, h) * look.imageScale, look.imageFilter(), look.imageGlowSpec(min(w, h))) }
        val unit = min(h, w * 0.5f)
        if (look.showName) {
            val name = tm.measure(def.shortName,
                TextStyle(color = look.nameColor, fontFamily = fonts.label, fontSize = (unit * 0.16f * look.tableNameSize).toSp(), fontWeight = FontWeight.Medium))
            drawTextHit(name, topLeft = Offset(4f + w * look.nameOffsetX, h * look.nameOffsetY))
        }

        if (look.showValue) {
            val vColor = if (warn) GaugeColors.Warn else look.valueColor
            val valueStyle = TextStyle(
                color = vColor,
                fontSize = (unit * (if (unsupported) 0.2f else 0.34f) * look.valueSize).toSp(),
                fontWeight = FontWeight.Bold, fontFamily = fonts.value,
                shadow = glowShadow(vColor, look.glow, unit * 0.34f * look.valueSize),
            )
            val valueLayout = tm.measure(if (unsupported) "非対応" else look.formatValue(def, value), valueStyle)
            val unitLayout = tm.measure(if (look.showUnit) def.unitText else "",
                TextStyle(color = look.unitColor, fontFamily = fonts.label, fontSize = (unit * 0.14f * look.tableUnitSize).toSp()))
            // 縦横の位置調整 (アナログと共通の設定。既定は右寄せ・中央)
            val valueY = h * (0.52f + (look.valuePosition - 0.42f) * 0.5f) - valueLayout.size.height / 2f
            val dx = w * look.valueOffsetX * 0.5f
            drawTextHit(unitLayout, topLeft = Offset(
                w - unitLayout.size.width - 4f + dx + w * look.unitOffsetX,
                valueY + valueLayout.size.height - unitLayout.size.height * 1.15f + h * look.unitOffsetY,
            ))
            val valueRight = w - unitLayout.size.width - 10f + dx
            if (look.ghostDigits && !unsupported) {
                // 消えている 7 セグ (8) を後ろにうっすら
                val ghost = tm.measure(ghostText(def), valueStyle.copy(color = look.valueColor.copy(alpha = look.ghostAlpha), shadow = androidx.compose.ui.graphics.Shadow.None))
                drawTextHit(ghost, topLeft = Offset(valueRight - ghost.size.width, valueY))
            }
            drawTextHit(valueLayout, topLeft = Offset(valueRight - valueLayout.size.width, valueY))
        }

        drawBar(def, value, f, warn, look, peak, tm, fonts, unit, peakReturn)
    }
}


/** 発光のにじみ (文字の影) */
// 発光なしは null ではなく Shadow.None にする (Android は null だと前に描いた文字の光が残ることがある)
internal fun glowShadow(color: Color, glow: Float, size: Float): androidx.compose.ui.graphics.Shadow =
    if (glow <= 0f) androidx.compose.ui.graphics.Shadow.None else androidx.compose.ui.graphics.Shadow(color.copy(alpha = 0.9f), Offset.Zero, size * 0.12f * glow + 2f)

/**
 * バー本体。直線 (角度付き) か弧、実線か破線 (マス)、先細り、範囲ごとの色分け、発光に対応する。
 * 位置 p (0〜1) ごとに太さ・色が決まり、[p0, p1] の帯を 1 つの Path として塗る。
 */
internal fun DrawScope.drawBar(
    def: PidDef, value: Double?, f: Float, warn: Boolean, look: GaugeLook, peak: Double?,
    tm: TextMeasurer, fonts: GaugeFontSet, unit: Float, peakReturn: Float = 0f,
    /**
     * 値テーブルの小さなゲージ用。横向きのバーの置き場所 (0 = 上下の真ん中, 1 = 下の端, -1 = 上の端) と、
     * 弧を枠いっぱいに収めず、円の中心を枠の真ん中に置く (真ん中の数値をぐるっと囲む)
     */
    centered: Boolean = false,
    barEdge: Int = 0,
    arcAroundCenter: Boolean = false,
) {
    val w = size.width
    val h = size.height
    val barHidden = !look.showValueArc || look.arcWidth <= 0f
    val arc = look.barArc
    val baseThick = if (look.arcWidth <= 0f) 0f else
        if (arc) max(min(w, h) * 0.14f * look.arcWidth, 4f) else max(h * 0.12f * look.arcWidth, 4f)
    // バーが無いときのレッドゾーンは細い帯で描く
    val zoneH = if (barHidden) max(h * 0.04f, 3f) else baseThick
    val thick = max(baseThick, zoneH)
    val taper = look.taperOrZero()
    fun th(p: Float) = baseThick * (1f - taper * (1f - p))
    val segs = look.barSegments
    val gapFrac = if (segs > 0) look.barSegmentGap / segs else 0f

    // ---- 形ごとの帯の Path ----
    val bandPath: (Float, Float, Float?) -> Path
    var pointAt: (Float, Float) -> Offset   // (位置, 内側からの距離) → 座標
    var lineLen = w
    if (!arc) {
        val angle = look.barAngle
        val rad = com.obdmeter.util.toRadians(angle.toDouble())
        val pivot = if (centered && angle == 0f) Offset(w / 2, when (barEdge) { 1 -> h - thick / 2 - 1f; -1 -> thick / 2 + 1f; else -> h / 2 })
            else if (angle == 0f) Offset(w / 2, h - thick / 2 - h * 0.08f) else Offset(w / 2, h / 2)
        lineLen = if (angle == 0f) w else {
            val c = abs(cos(rad)).toFloat()
            val sn = abs(sin(rad)).toFloat()
            val byW = if (c > 1e-3f) (w - thick * sn) / c else Float.MAX_VALUE
            val byH = if (sn > 1e-3f) (h - thick * c) / sn else Float.MAX_VALUE
            min(byW, byH) * 0.94f
        }.coerceAtLeast(4f)
        val ux = cos(rad).toFloat(); val uy = sin(rad).toFloat()
        // 帯の「下側」(太さの基準) は進行方向の右手 (横向きなら下)
        val nx = -uy; val ny = ux
        val origin = Offset(pivot.x - ux * lineLen / 2 + nx * thick / 2, pivot.y - uy * lineLen / 2 + ny * thick / 2)
        pointAt = { p, d -> Offset(origin.x + ux * lineLen * p - nx * d, origin.y + uy * lineLen * p - ny * d) }
        bandPath = { p0, p1, fixed ->
            Path().apply {
                val t0 = fixed ?: th(p0); val t1 = fixed ?: th(p1)
                val off0 = (thick - (fixed ?: baseThick)) / 2
                val o0 = if (taper > 0f && fixed == null) 0f else off0
                moveTo(pointAt(p0, o0).x, pointAt(p0, o0).y)
                lineTo(pointAt(p1, o0).x, pointAt(p1, o0).y)
                lineTo(pointAt(p1, o0 + t1).x, pointAt(p1, o0 + t1).y)
                lineTo(pointAt(p0, o0 + t0).x, pointAt(p0, o0 + t0).y)
                close()
            }
        }
    } else {
        // 弧: 開始〜終了角度の範囲が枠いっぱいに収まる中心と半径を求める
        val start = look.startAngle
        val sweep = look.sweep
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        var k = 0
        while (k <= 90) {
            val a = com.obdmeter.util.toRadians((start + sweep * k / 90f).toDouble())
            val x = cos(a).toFloat(); val y = sin(a).toFloat()
            minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y)
            k++
        }
        val bw = (maxX - minX).coerceAtLeast(0.2f)
        val bh = (maxY - minY).coerceAtLeast(0.2f)
        // 変わり目の数値を出すときは、弧の外側に数値の分の余白を空ける
        val labelRoom = if (look.barZoneColors && look.barZoneLabels) unit * 0.09f * look.labelSize * 1.6f + max(thick * 0.25f, 3f) else 0f
        val margin = thick * 0.6f + 2f + labelRoom
        val r = if (arcAroundCenter) (min(w, h) / 2 - margin).coerceAtLeast(8f)
            else min((w - margin * 2) / bw, (h - margin * 2) / bh).coerceAtLeast(8f)
        val cx = if (arcAroundCenter) w / 2 else w / 2 - (minX + maxX) / 2 * r
        val cy = if (arcAroundCenter) h / 2 else h / 2 - (minY + maxY) / 2 * r
        val rIn = r - thick / 2
        pointAt = { p, d ->
            val a = com.obdmeter.util.toRadians((start + sweep * p).toDouble())
            Offset(cx + cos(a).toFloat() * (rIn + d), cy + sin(a).toFloat() * (rIn + d))
        }
        bandPath = { p0, p1, fixed ->
            Path().apply {
                val n = max(2, ((p1 - p0) * sweep / 3f).toInt() + 1)
                val o0 = if (taper > 0f && fixed == null) 0f else (thick - (fixed ?: baseThick)) / 2
                for (i in 0..n) {
                    val p = p0 + (p1 - p0) * i / n
                    val pt = pointAt(p, o0)
                    if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                }
                for (i in n downTo 0) {
                    val p = p0 + (p1 - p0) * i / n
                    val pt = pointAt(p, o0 + (fixed ?: th(p)))
                    lineTo(pt.x, pt.y)
                }
                close()
            }
        }
    }

    // ---- 色 ----
    val litBase = if (warn && !look.barZoneColors) GaugeColors.Warn else look.accent
    fun zoneColor(p: Float): Color {
        if (!look.barZoneColors) return litBase
        val v = def.min + (def.max - def.min) * p
        val z = look.redZone
        if (z != null && v >= z.start && v <= z.endInclusive) return look.redZoneColor
        val m = look.barMidFrom
        if (m != null && v >= m) return look.barMidColor
        return look.accent
    }
    fun offColor(p: Float): Color = look.barOffColor ?: if (look.barZoneColors || look.glow > 0f) zoneColor(p).copy(alpha = 0.13f) else GaugeColors.Track
    fun lit(path: Path, color: Color) {
        if (look.glow > 0f) {
            val gw = baseThick * 0.5f * look.glow + 2f
            drawPath(path, color.copy(alpha = 0.18f * look.glow), style = Stroke(gw * 2, join = StrokeJoin.Round))
            drawPath(path, color.copy(alpha = 0.30f * look.glow), style = Stroke(gw, join = StrokeJoin.Round))
        }
        drawPath(path, color)
    }
    /** [lo, hi] を塗る (破線ならマスごと)。[colorAt] は位置ごとの色 */
    fun fill(lo0: Float, hi0: Float, colorAt: (Float) -> Color, glowOn: Boolean, fixed: Float? = null) {
        val lo = min(lo0, hi0); val hi = max(lo0, hi0)
        if (segs > 0) {
            for (i in 0 until segs) {
                val mid = (i + 0.5f) / segs
                if (mid < lo || mid > hi) continue
                val path = bandPath(i.toFloat() / segs + gapFrac / 2, (i + 1f) / segs - gapFrac / 2, fixed)
                if (glowOn) lit(path, colorAt(mid)) else drawPath(path, colorAt(mid))
            }
        } else if (hi > lo) {
            // 実線: 色の切れ目ごとに分けて塗る
            val cuts = mutableListOf(lo, hi)
            if (look.barZoneColors) {
                look.barMidFrom?.let { cuts += fraction(def, it) }
                look.redZone?.let { cuts += fraction(def, it.start); cuts += fraction(def, it.endInclusive) }
            }
            val pts = cuts.filter { it in lo..hi }.distinct().sorted()
            for (j in 0 until pts.size - 1) {
                if (pts[j + 1] - pts[j] <= 1e-4f) continue
                val path = bandPath(pts[j], pts[j + 1], fixed)
                val c = colorAt((pts[j] + pts[j + 1]) / 2)
                if (glowOn) lit(path, c) else drawPath(path, c)
            }
        }
    }

    // 横の実線 (先細りなし) は今までどおり角丸で描く
    val simpleLine = !arc && segs <= 0 && taper <= 0f
    if (simpleLine) {
        val angle = look.barAngle
        val pivot = if (centered && angle == 0f) Offset(w / 2, when (barEdge) { 1 -> h - thick / 2 - 1f; -1 -> thick / 2 + 1f; else -> h / 2 })
            else if (angle == 0f) Offset(w / 2, h - thick / 2 - h * 0.08f) else Offset(w / 2, h / 2)
        val len = lineLen
        val r = CornerRadius(baseThick / 2, baseThick / 2)
        withTransform({
            translate(pivot.x - len / 2, pivot.y - thick / 2)
            rotate(angle, Offset(len / 2, thick / 2))
        }) {
            val top = (thick - baseThick) / 2
            if (look.showTrack && baseThick > 0f) drawRoundRect(look.barOffColor ?: GaugeColors.Track, Offset(0f, top), Size(len, baseThick), r)
            look.redZone?.let { z ->
                val s0 = fraction(def, z.start); val e0 = fraction(def, z.endInclusive)
                if (e0 > s0 && !look.barZoneColors) drawRect(look.redZoneColor, Offset(len * s0, (thick - zoneH) / 2), Size(len * (e0 - s0), zoneH))
            }
            if (value != null && !barHidden) {
                if (def.min < 0 && def.max > 0) {
                    val zero = fraction(def, 0.0)
                    val x0 = len * min(zero, f)
                    drawRoundRect(litBase, Offset(x0, top), Size((len * abs(f - zero)).coerceAtLeast(3f), baseThick), r)
                    drawLine(look.tickColor, Offset(len * zero, top - 4f), Offset(len * zero, top + baseThick + 4f), 2f)
                } else if (look.barZoneColors) {
                    // 色分けは帯ごと
                } else {
                    if (look.glow > 0f) {
                        drawRoundRect(litBase.copy(alpha = 0.25f * look.glow), Offset(-4f, top - 4f), Size(len * f + 8f, baseThick + 8f),
                            CornerRadius(baseThick / 2 + 4f, baseThick / 2 + 4f))
                    }
                    drawRoundRect(litBase, Offset(0f, top), Size(len * f, baseThick), r)
                }
            }
        }
        if (value != null && !barHidden && look.barZoneColors && !(def.min < 0 && def.max > 0)) fill(0f, f, ::zoneColor, true)
    } else {
        if (look.showTrack && baseThick > 0f) fill(0f, 1f, ::offColor, false)
        // レッドゾーンの帯 (色分けするときはマスの色で表すので描かない)
        if (!look.barZoneColors) look.redZone?.let { z ->
            val s0 = fraction(def, z.start); val e0 = fraction(def, z.endInclusive)
            if (e0 > s0) {
                if (barHidden) fill(s0, e0, { look.redZoneColor }, false, fixed = zoneH)
                else if (segs <= 0) fill(s0, e0, { look.redZoneColor.copy(alpha = 0.55f) }, false)
                else fill(s0, e0, { look.redZoneColor.copy(alpha = 0.35f) }, false)
            }
        }
        if (value != null && !barHidden) {
            if (def.min < 0 && def.max > 0) {
                val zero = fraction(def, 0.0)
                fill(zero, f, ::zoneColor, true)
                val a = pointAt(zero, -4f); val b = pointAt(zero, thick + 4f)
                drawLine(look.tickColor, a, b, 2f)
            } else {
                fill(0f, f, ::zoneColor, true)
            }
        }
    }
    // 色分けの変わり目の数値 (中間の色・レッドゾーンが始まるところ)。バーの上 (弧なら外側) に出す
    if (look.barZoneColors && look.barZoneLabels) {
        val marks = listOfNotNull(
            look.barMidFrom?.let { it to look.barMidColor },
            look.redZone?.let { it.start to look.redZoneColor },
        ).filter { it.first > def.min && it.first < def.max }
        val gap = max(thick * 0.25f, 3f)
        for ((v, c) in marks) {
            val p = fraction(def, v)
            val t = tm.measure(def.format(v), TextStyle(color = c.copy(alpha = 1f), fontSize = (unit * 0.09f * look.labelSize).toSp(),
                fontFamily = fonts.value, fontWeight = FontWeight.Bold))
            val half = if (arc) max(t.size.width, t.size.height) / 2f else t.size.height / 2f
            // 変わり目の小さな線
            drawLine(c.copy(alpha = 1f), pointAt(p, thick), pointAt(p, thick + gap * 0.8f), max(1.5f, thick * 0.08f))
            val ctr = pointAt(p, thick + gap + half)
            drawTextHit(t, topLeft = Offset(ctr.x - t.size.width / 2f, ctr.y - t.size.height / 2f))
        }
    }
    if (peak != null) {
        val pp = fraction(def, peak).let { p -> p + (f - p) * peakReturn.coerceIn(0f, 1f) }
        // 印はその位置のバーの太さに合わせる (先細りの細いところでは短く・細く)
        val h = max(th(pp), 2f)
        val o = if (taper > 0f) 0f else (thick - baseThick) / 2
        // 太さ・長さの設定は、バーの中心を基準に伸び縮みさせる (標準はバーの上下に少しはみ出す長さ)
        val center = o + h * 0.5f
        val half = h * 0.85f * look.peakMarkLength
        val a = pointAt(pp, center - half)
        val b = pointAt(pp, center + half)
        if (look.peakMark) drawLine(look.peakColor, a, b, max(1f, max(2f, h * 0.25f) * look.peakMarkWidth))
        if (look.showPeakValue) {
            val t = tm.measure("MAX " + def.format(peak),
                TextStyle(color = look.peakTextColor, fontSize = (unit * 0.12f * look.peakTextSize).toSp(), fontFamily = fonts.text))
            drawTextHit(t, topLeft = Offset(4f + size.width * look.peakTextX, size.height * look.peakTextY))
        }
    }
}

private fun GaugeLook.taperOrZero() = barTaper.coerceIn(0f, 1f)

// ---------------------------------------------------------------------------
// デジタル (数値) 表示
// ---------------------------------------------------------------------------

@Composable
fun DigitalGauge(
    def: PidDef,
    value: Double?,
    unsupported: Boolean,
    look: GaugeLook,
    image: ImageBitmap?,
    modifier: Modifier = Modifier,
    peak: Double? = null,
    fonts: GaugeFontSet = GaugeFontSet(FontFamily.Monospace, null),
) {
    val tm = rememberTextMeasurer()
    val warn = isWarn(def, value)
    Canvas(modifier) {
        drawFace(look)
        image?.let {
            drawImageFit(it, Offset(size.width * (0.5f + look.imageOffsetX), size.height * (0.5f + look.imageOffsetY)),
                max(size.width, size.height) * look.imageScale, look.imageFilter(), look.imageGlowSpec(min(size.width, size.height)))
        }
        val unit = min(size.height, size.width * 0.6f)
        if (look.showName) {
            val name = tm.measure(def.shortName,
                TextStyle(color = look.nameColor, fontFamily = fonts.label, fontSize = (unit * 0.14f * look.tableNameSize).toSp(), fontWeight = FontWeight.Medium))
            drawTextHit(name, topLeft = Offset(4f + size.width * look.nameOffsetX, size.height * look.nameOffsetY))
        }
        // valuePosition は中心からのずれ (アナログと共通の値を流用。既定 0.42 → 中央やや下)
        val cy = size.height * (0.5f + (look.valuePosition - 0.42f) * 0.5f)
        val cx = size.width * (0.5f + look.valueOffsetX * 0.5f)
        if (look.showValue) {
            val vColor = if (warn) GaugeColors.Warn else look.valueColor
            val style = TextStyle(color = vColor,
                fontSize = (unit * (if (unsupported) 0.2f else 0.38f) * look.valueSize).toSp(),
                fontWeight = FontWeight.Bold, fontFamily = fonts.value,
                shadow = glowShadow(vColor, look.glow, unit * 0.38f * look.valueSize))
            val text = if (unsupported) "非対応" else look.formatValue(def, value)
            if (look.ghostDigits && !unsupported) {
                // 消えている 7 セグ (8) を中央に置き、数値はその右端にそろえる
                val gs = style.copy(color = look.valueColor.copy(alpha = look.ghostAlpha), shadow = androidx.compose.ui.graphics.Shadow.None)
                var ghost = tm.measure(ghostText(def), gs)
                var vs = style
                val maxW = size.width * 0.96f
                if (ghost.size.width > maxW && maxW > 0f) {
                    val k = maxW / ghost.size.width
                    ghost = tm.measure(ghostText(def), gs.copy(fontSize = gs.fontSize * k))
                    vs = style.copy(fontSize = style.fontSize * k)
                }
                val gx = cx - ghost.size.width / 2f
                val gy = cy - ghost.size.height / 2f
                drawTextHit(ghost, topLeft = Offset(gx, gy))
                val vl = tm.measure(text, vs)
                drawTextHit(vl, topLeft = Offset(gx + ghost.size.width - vl.size.width, gy))
            } else {
                // 幅に収まらないときは縮める (メーターの形によってはみ出さないように)
                drawCenteredTextFit(tm, text, Offset(cx, cy), style, maxWidth = size.width * 0.96f)
            }
        }
        if (look.showUnit) {
            drawCenteredText(tm, def.unitText,
                Offset(cx + size.width * look.unitOffsetX, cy + unit * 0.3f * max(look.valueSize, 0.6f) + size.height * look.unitOffsetY),
                TextStyle(color = look.unitColor, fontFamily = fonts.label, fontSize = (unit * 0.13f * look.tableUnitSize).toSp()))
        }
        if (peak != null) {
            val t = tm.measure("MAX " + def.format(peak),
                TextStyle(color = look.peakTextColor, fontSize = (unit * 0.12f * look.peakTextSize).toSp(), fontFamily = fonts.text))
            drawTextHit(t, topLeft = Offset(size.width - t.size.width - 4f + size.width * look.peakTextX, size.height * look.peakTextY))
        }
    }
}


/** バー・デジタル表示の背景色 (角丸の四角) */
internal fun DrawScope.drawFace(look: GaugeLook) {
    val c = look.faceColor ?: return
    val s = look.faceScale
    val r = min(size.width, size.height) * 0.08f * s
    val sz = androidx.compose.ui.geometry.Size(size.width * s, size.height * s)
    val tl = Offset((size.width - sz.width) / 2, (size.height - sz.height) / 2)
    drawRoundRect(c, topLeft = tl, size = sz, cornerRadius = CornerRadius(r, r))
    val path = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(androidx.compose.ui.geometry.Rect(tl, sz), CornerRadius(r, r))) }
    drawPanel(path, androidx.compose.ui.geometry.Rect(tl, sz), look.panelStyle, look.panelDepth, look.panelGloss)
}

/**
 * 背景の立体感 ([path] の形、[bounds] はその外接矩形)。
 * 埋め込み: 計器の液晶窓のように、上 (と少し左) の縁から内側へ短く落ちる影と、切り欠きの細い暗い縁で、
 * 表示部が文字盤の裏に沈んでいるように見せる。浮き出し: 上の縁を明るく、下の縁から外へ影を落とす。
 * [gloss] ならガラスの映り込みを上半分に重ねる
 */
internal fun DrawScope.drawPanel(
    path: Path,
    bounds: androidx.compose.ui.geometry.Rect,
    style: com.obdmeter.data.PanelStyle,
    depth: Float,
    gloss: Boolean,
) {
    if (style == com.obdmeter.data.PanelStyle.FLAT && !gloss) return
    if (bounds.width <= 0f || bounds.height <= 0f) return
    val k = depth.coerceIn(0f, 1f)
    val m = min(bounds.width, bounds.height)
    clipPath(path) {
        when (style) {
            com.obdmeter.data.PanelStyle.INSET -> {
                // 上の縁から落ちる影 (窓の深さ)
                val sh = (m * 0.16f * (0.4f + k)).coerceAtLeast(2f)
                drawRect(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f * k), Color.Black.copy(alpha = 0.18f * k), Color.Transparent),
                        bounds.top, bounds.top + sh),
                    bounds.topLeft, androidx.compose.ui.geometry.Size(bounds.width, sh),
                )
                // 左の縁の影 (上より浅く)
                val sw = sh * 0.45f
                drawRect(
                    Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.30f * k), Color.Transparent), bounds.left, bounds.left + sw),
                    bounds.topLeft, androidx.compose.ui.geometry.Size(sw, bounds.height),
                )
                // 下の縁はわずかに暗く (窓の奥のふち)
                val bh = sh * 0.3f
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.12f * k)), bounds.bottom - bh, bounds.bottom),
                    androidx.compose.ui.geometry.Offset(bounds.left, bounds.bottom - bh), androidx.compose.ui.geometry.Size(bounds.width, bh),
                )
                // 切り欠きの細い暗い縁
                drawPath(path, Color.Black.copy(alpha = 0.45f * k), style = Stroke(maxOf(1.5f, m * 0.02f)))
            }
            com.obdmeter.data.PanelStyle.RAISED -> {
                val sh = (m * 0.12f * (0.4f + k)).coerceAtLeast(2f)
                drawRect(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f * k), Color.Transparent), bounds.top, bounds.top + sh),
                    bounds.topLeft, androidx.compose.ui.geometry.Size(bounds.width, sh),
                )
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f * k)), bounds.bottom - sh, bounds.bottom),
                    androidx.compose.ui.geometry.Offset(bounds.left, bounds.bottom - sh), androidx.compose.ui.geometry.Size(bounds.width, sh),
                )
            }
            com.obdmeter.data.PanelStyle.FLAT -> {}
        }
        if (gloss) {
            val h = bounds.height * 0.5f
            drawRect(
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.04f), Color.Transparent),
                    bounds.top, bounds.top + h),
                bounds.topLeft, androidx.compose.ui.geometry.Size(bounds.width, h),
            )
        }
    }
    if (style == com.obdmeter.data.PanelStyle.INSET) {
        // 窓のすぐ下の文字盤側がほんの少し明るい (切り欠きのふちに光が当たる)
        drawLine(Color.White.copy(alpha = 0.25f * k), Offset(bounds.left + m * 0.04f, bounds.bottom + 1f),
            Offset(bounds.right - m * 0.04f, bounds.bottom + 1f), 1.2f)
    }
}


/**
 * 外周リング。
 * メタル: 実物のメーターのベゼルのような 2 段構成。外側の段は凸面 (上が明るく下が暗い)、
 * 内側の段は凹面 (上が暗く下が明るい) にして、文字盤に向かって一段下がって見えるようにする。
 * 陰影の強さは [GaugeLook.ringDepth]、内側の段の幅は [GaugeLook.ringInner]。
 */
/** 外周リングの幅 (メーターの直径 [d] に対して) */
internal fun ringWidthFor(look: GaugeLook, d: Float): Float = when (look.ring) {
    RingStyle.NONE -> 0f
    RingStyle.LINE -> d * 0.012f
    RingStyle.BOLD -> d * 0.035f
    RingStyle.METAL -> d * 0.05f
    RingStyle.BEZEL -> d * 0.09f
} * look.ringThickness

internal fun DrawScope.drawRing(look: GaugeLook, center: Offset, outer: Float, w: Float) {
    val c = look.ringColor
    val depth = look.ringDepth.coerceIn(0f, 1f)
    // 光は真上よりやや左から当たる
    val top = Offset(center.x - outer * 0.25f, center.y - outer)
    val bottom = Offset(center.x + outer * 0.25f, center.y + outer)
    when (look.ring) {
        RingStyle.NONE -> return
        RingStyle.LINE -> { drawCircle(c, outer - w / 2, center, style = Stroke(w)); return }
        RingStyle.BOLD -> {
            drawCircle(c, outer - w / 2, center, style = Stroke(w))
            if (depth > 0f) {
                drawCircle(
                    Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.45f * depth), Color.Transparent, Color.Black.copy(alpha = 0.55f * depth)),
                        start = top, end = bottom,
                    ),
                    outer - w / 2, center, style = Stroke(w),
                )
            }
        }
        RingStyle.BEZEL -> {
            // 太い艶消しのベゼル: 断面が丸い (中ほどが少し明るい)。外縁に細い明るい縁、内側は文字盤へ落ち込む
            val inner = outer - w
            val r0 = (inner / outer).coerceIn(0f, 0.999f)
            fun at(t: Float) = r0 + (1f - r0) * t
            drawCircle(
                Brush.radialGradient(
                    0f to Color.Transparent,
                    at(0f) to lerp(c, Color.Black, 0.65f * depth),
                    at(0.15f) to lerp(c, Color.Black, 0.3f * depth),
                    at(0.5f) to lerp(c, Color.White, 0.1f * depth),
                    at(0.86f) to lerp(c, Color.Black, 0.2f * depth),
                    at(0.94f) to lerp(c, Color.White, 0.3f * depth),
                    1f to lerp(c, Color.Black, 0.55f * depth),
                    center = center, radius = outer,
                ),
                outer - w / 2, center, style = Stroke(w),
            )
            // 光は左上から (上がうっすら明るく、下が暗い)
            drawCircle(
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.16f * depth), Color.Transparent, Color.Black.copy(alpha = 0.3f * depth)),
                    start = top, end = bottom,
                ),
                outer - w / 2, center, style = Stroke(w),
            )
            // 文字盤との境目の細い影
            drawCircle(Color.Black.copy(alpha = 0.6f * depth), inner + w * 0.02f, center, style = Stroke(max(1f, w * 0.05f)))
        }
        RingStyle.METAL -> {
            val innerW = w * look.ringInner.coerceIn(0f, 0.8f)
            val outerW = w - innerW
            // 外側の段 (凸): 上が白っぽく、下に行くほど暗い
            drawCircle(
                Brush.linearGradient(
                    listOf(
                        lerp(c, Color.White, 0.85f * depth),
                        lerp(c, Color.White, 0.35f * depth),
                        c,
                        lerp(c, Color.Black, 0.25f * depth),
                        lerp(c, Color.White, 0.25f * depth),
                    ),
                    start = top, end = bottom,
                ),
                outer - outerW / 2, center, style = Stroke(outerW),
            )
            // 外側の段の外縁の影
            drawCircle(Color.Black.copy(alpha = 0.5f * depth), outer - outerW * 0.03f, center, style = Stroke(max(1f, outerW * 0.06f)))
            if (innerW > 0f) {
                // 内側の段 (凹): 地の色を少し暗くし、上が暗く下が明るい
                val ci = lerp(c, Color.Black, 0.45f)
                drawCircle(
                    Brush.linearGradient(
                        listOf(
                            lerp(ci, Color.Black, 0.5f * depth),
                            ci,
                            lerp(ci, Color.White, 0.35f * depth),
                        ),
                        start = top, end = bottom,
                    ),
                    outer - outerW - innerW / 2, center, style = Stroke(innerW),
                )
                // 段の境目の細い影
                drawCircle(Color.Black.copy(alpha = 0.45f * depth), outer - outerW, center, style = Stroke(max(1f, w * 0.025f)))
            }
        }
    }
    if (depth <= 0f) return
    // 文字盤への落ち影 (リングの内側をうっすら暗く)
    val inner = outer - w
    if (inner > 0f) {
        drawCircle(
            Brush.radialGradient(
                0f to Color.Transparent,
                0.88f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.55f * depth),
                center = center, radius = inner,
            ),
            inner, center,
        )
    }
}

/**
 * 表示用の単位。全角の「℃」「℉」は多くのフォントに無く、標準フォントで代わりに描かれて
 * 見た目がそろわないので、「°C」「°F」(半角の度記号 + 英字) に置き換える
 */
internal val com.obdmeter.core.PidDef.unitText: String
    get() = unit.replace("℃", "°C").replace("℉", "°F")


/**
 * 背景からのくぼみ。メーターがダッシュボードの丸い穴に沈んでいるように見せる ([depth] = 強さ 0〜1、光は左上から)。
 * 実物の追加メーターの見え方に合わせて、外から順に
 *  1. 穴の縁 (外周): 左下〜下だけ細く光る
 *  2. 縁の斜面 (ベゼル): 外から内へ下っていく黒い輪。下側の斜面は上を向くので光り (左下が一番明るい)、上側の斜面は下を向くので暗い
 *  3. 文字盤との境目: 細い暗い線
 *  4. 文字盤: 上の斜面が落とす影で、上側が暗い (奥にあるので、上の壁が厚く見える)
 */
internal fun DrawScope.drawRecess(center: Offset, r: Float, depth: Float) {
    if (r <= 0f) return
    val k = depth.coerceIn(0f, 1f)
    // 縁の斜面の幅と、文字盤の半径
    val bezel = r * (0.07f + 0.08f * k)
    val ri = r - bezel
    // 光の来る向き (画面の角度。0° = 右、90° = 下、時計回り): 左下の斜面を照らす
    val lightDeg = 135.0
    fun facing(deg: Double): Float = cos(com.obdmeter.util.toRadians(deg - lightDeg)).toFloat()

    // 4. 文字盤: 上の斜面が落とす影 (下へずらした円の外側を重ねて塗り、境目をぼかす) と、縁全体のうっすらした暗さ
    val face = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, ri)) }
    clipPath(face) {
        drawCircle(
            Brush.radialGradient(
                0f to Color.Transparent, 0.75f to Color.Transparent, 0.95f to Color.Black.copy(alpha = 0.18f * k),
                1f to Color.Black.copy(alpha = 0.35f * k),
                center = center, radius = ri,
            ),
            ri, center,
        )
        val steps = 14
        val maxShift = ri * (0.05f + 0.12f * k)
        for (i in 1..steps) {
            val sh = maxShift * i / steps
            val hole = Path().apply {
                fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                addRect(androidx.compose.ui.geometry.Rect(center, ri * 2f))
                // 上 (と少し左) の壁の影
                addOval(androidx.compose.ui.geometry.Rect(Offset(center.x + sh * 0.25f, center.y + sh), ri))
            }
            drawPath(hole, Color.Black.copy(alpha = 0.055f * k))
        }
    }

    // 2. 縁の斜面: 黒い輪 (外ほど背景に近く、内ほど暗い) に、向きで明るさを変えた帯 (なめらかに回る色) を重ねる
    val sheen = Color(0xFF99ADC7)
    val rings = 16
    for (j in 0 until rings) {
        val t = (j + 0.5f) / rings // 0 = 外 〜 1 = 内
        val rr = r - bezel * t
        val w = bezel / rings + 0.6f
        drawCircle(Color.Black.copy(alpha = ((0.55f + 0.35f * t) * k).coerceIn(0f, 1f)), rr, center, style = Stroke(w))
        // 斜面の光り方: 内側寄りが一番光る (丸みのある斜面)
        val profile = kotlin.math.exp(-((t - 0.55f) * (t - 0.55f)) / 0.12f)
        val stops = (0..36).map { i ->
            val f = facing(i * 10.0)
            val c = if (f > 0f) sheen.copy(alpha = (0.5f * f.toDouble().pow(1.5).toFloat() * profile * k).coerceIn(0f, 1f))
            else Color.Black.copy(alpha = (0.45f * -f * k).coerceIn(0f, 1f))
            (i / 36f) to c
        }.toTypedArray()
        drawCircle(Brush.sweepGradient(*stops, center = center), rr, center, style = Stroke(w))
    }

    // 3. 文字盤との境目の細い暗い線
    drawCircle(Color.Black.copy(alpha = 0.7f * k), ri, center, style = Stroke(maxOf(1f, r * 0.008f)))

    // 1. 穴の縁 (外周): 左下〜下だけ細く光る
    val lw = maxOf(1f, r * 0.012f)
    val lip = (0..36).map { i ->
        val f = facing(i * 10.0)
        (i / 36f) to Color.White.copy(alpha = (0.55f * ((f - 0.2f) / 0.8f).coerceIn(0f, 1f) * k))
    }.toTypedArray()
    drawCircle(Brush.sweepGradient(*lip, center = center), r - lw / 2, center, style = Stroke(lw))
}

/**
 * 背景からのくぼみ (四角): [rect] の角の丸い四角の穴に、バー・デジタル・地図が沈んでいるように見せる。
 * 丸い穴 ([drawRecess]) と同じ作り: 穴の縁の細い光 (左下)、縁の斜面 (黒い枠、左下が光り上が暗い)、境目の線、中の上側に落ちる影
 */
/** 四角いくぼみの縁の斜面の幅 ([half] = 短い辺の半分) */
internal fun recessBezel(half: Float, depth: Float): Float = half * (0.07f + 0.08f * depth.coerceIn(0f, 1f))

/**
 * 四角いくぼみの穴の形: バー・デジタルで背景色 (パネル) があればその四角 (大きさ・角の丸みもパネルと同じ)、なければ枠いっぱい
 */
internal fun recessRectOf(size: Size, look: GaugeLook, style: GaugeStyle): Pair<androidx.compose.ui.geometry.Rect, Float> {
    val m = min(size.width, size.height)
    if (style != GaugeStyle.MAP && look.faceColor != null) {
        val s = look.faceScale
        val sz = Size(size.width * s, size.height * s)
        val tl = Offset((size.width - sz.width) / 2, (size.height - sz.height) / 2)
        return androidx.compose.ui.geometry.Rect(tl, sz) to m * 0.08f * s
    }
    return androidx.compose.ui.geometry.Rect(Offset.Zero, size) to m * look.recessCorner
}

internal fun DrawScope.drawRecessRect(rect: androidx.compose.ui.geometry.Rect, corner: Float, depth: Float) {
    val half = min(rect.width, rect.height) / 2
    if (half <= 0f) return
    val k = depth.coerceIn(0f, 1f)
    val bezel = recessBezel(half, depth)
    fun outline(inset: Float, dx: Float = 0f, dy: Float = 0f) = Path().apply {
        val r = androidx.compose.ui.geometry.Rect(rect.left + inset + dx, rect.top + inset + dy, rect.right - inset + dx, rect.bottom - inset + dy)
        val c = max(0f, corner - inset)
        addRoundRect(androidx.compose.ui.geometry.RoundRect(r, androidx.compose.ui.geometry.CornerRadius(c, c)))
    }
    val center = rect.center
    val lightDeg = 135.0
    fun facing(deg: Double): Float = cos(com.obdmeter.util.toRadians(deg - lightDeg)).toFloat()

    // 4. 中: 縁全体のうっすらした暗さと、上の斜面が落とす影
    val inner = outline(bezel)
    clipPath(inner) {
        val e = half * 0.25f
        val n = 8
        for (i in 0 until n) {
            val t = i / n.toFloat()
            drawPath(outline(bezel + e * t), Color.Black.copy(alpha = 0.35f * k * (1f - t) * (1f - t) / n * 3f), style = Stroke(e / n + 0.6f))
        }
        val steps = 14
        val maxShift = half * (0.05f + 0.12f * k)
        for (i in 1..steps) {
            val sh = maxShift * i / steps
            val hole = Path().apply {
                fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                addRect(rect.inflate(half))
                addPath(outline(bezel, sh * 0.25f, sh))
            }
            drawPath(hole, Color.Black.copy(alpha = 0.055f * k))
        }
    }

    // 2. 縁の斜面: 黒い枠に、向きで明るさを変えた帯を重ねる
    val sheen = Color(0xFF99ADC7)
    val rings = 16
    for (j in 0 until rings) {
        val t = (j + 0.5f) / rings
        val w = bezel / rings + 0.6f
        val p = outline(bezel * t)
        drawPath(p, Color.Black.copy(alpha = ((0.55f + 0.35f * t) * k).coerceIn(0f, 1f)), style = Stroke(w))
        val profile = kotlin.math.exp(-((t - 0.55f) * (t - 0.55f)) / 0.12f)
        val stops = (0..36).map { i ->
            val f = facing(i * 10.0)
            val c = if (f > 0f) sheen.copy(alpha = (0.5f * f.toDouble().pow(1.5).toFloat() * profile * k).coerceIn(0f, 1f))
            else Color.Black.copy(alpha = (0.45f * -f * k).coerceIn(0f, 1f))
            (i / 36f) to c
        }.toTypedArray()
        drawPath(p, Brush.sweepGradient(*stops, center = center), style = Stroke(w))
    }

    // 3. 中との境目の細い暗い線
    drawPath(inner, Color.Black.copy(alpha = 0.7f * k), style = Stroke(maxOf(1f, half * 0.008f)))

    // 1. 穴の縁: 左下〜下だけ細く光る
    val lw = maxOf(1f, half * 0.012f)
    val lip = (0..36).map { i ->
        val f = facing(i * 10.0)
        (i / 36f) to Color.White.copy(alpha = (0.55f * ((f - 0.2f) / 0.8f).coerceIn(0f, 1f) * k))
    }.toTypedArray()
    drawPath(outline(lw / 2), Brush.sweepGradient(*lip, center = center), style = Stroke(lw))
}

/**
 * ガラスの反射。半径 [r] の円の中に、光の来る側 ([angle]: 12 時 = 0°、時計回り) の縁に沿った三日月形の映り込みと、
 * 斜めに横切るうっすらした帯を描く。[strength] = 強さ (0〜1)
 */
internal fun DrawScope.drawGlass(center: Offset, r: Float, strength: Float, angle: Float) {
    if (r <= 0f) return
    val k = strength.coerceIn(0f, 1f)
    val rad = com.obdmeter.util.toRadians(angle.toDouble())
    // 光の来る向き (中心から光源へ)
    val lx = sin(rad).toFloat()
    val ly = -cos(rad).toFloat()
    val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, r)) }
    clipPath(circle) {
        // 全体のうっすらした明るさ (光の側ほど明るい)
        drawCircle(
            Brush.linearGradient(
                listOf(Color.White.copy(alpha = 0.10f * k), Color.Transparent, Color.Transparent),
                start = Offset(center.x + lx * r, center.y + ly * r), end = Offset(center.x - lx * r, center.y - ly * r),
            ),
            r, center,
        )
        // 光の側の縁に沿った三日月形の映り込み (幅を変えて重ね、内側の境目をぼかす)
        val brush = Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0.07f * k), Color.White.copy(alpha = 0.02f * k), Color.Transparent),
            start = Offset(center.x + lx * r, center.y + ly * r), end = Offset(center.x, center.y),
        )
        val steps = 10
        for (i in 1..steps) {
            val shift = r * 0.30f * i / steps
            val crescent = Path().apply {
                fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                addOval(androidx.compose.ui.geometry.Rect(center, r))
                addOval(androidx.compose.ui.geometry.Rect(Offset(center.x - lx * shift, center.y - ly * shift), r * 1.02f))
            }
            drawPath(crescent, brush)
        }
        // 斜めに横切る帯 (光の向きに垂直。中心より光の側)
        val bandC = Offset(center.x + lx * r * 0.18f, center.y + ly * r * 0.18f)
        val bw = r * 0.35f
        drawRect(
            Brush.linearGradient(
                0f to Color.Transparent, 0.5f to Color.White.copy(alpha = 0.10f * k), 1f to Color.Transparent,
                start = Offset(bandC.x + lx * bw, bandC.y + ly * bw), end = Offset(bandC.x - lx * bw, bandC.y - ly * bw),
            ),
            Offset(center.x - r, center.y - r), androidx.compose.ui.geometry.Size(r * 2, r * 2),
        )
    }
}


/** 表示する数値の文字。代わりの文字 ([GaugeLook.valueTexts]) の条件に合えばその文字、合わなければ数値 */
internal fun GaugeLook.formatValue(def: PidDef, value: Double?): String {
    val text = def.format(value)
    if (value != null && valueTexts.isNotEmpty()) {
        // 条件は表示する桁数に丸めた値で見る (針・数値のなめらかな動きの途中の 0.0003 なども「0」として扱う)
        val shown = text.toDoubleOrNull() ?: value
        for ((c, t) in valueTexts) if (runCatching { c.test(shown) }.getOrDefault(false)) return t
    }
    return text
}


/** 重い飾り (くぼみ・ガラスの反射) を画像にしておく入れ物。描く内容 ([key]) か大きさが変わったときだけ描き直す */
/**
 * 重い飾り (くぼみ・ガラス・目盛り・画像の影) を描いた画像の置き場 (アプリ全体で共有)。
 * ページを切り替えてメーターを作り直しても、同じ設定・大きさなら作り直さずに使う。古いものから消す (大きさの合計で制限)
 */
internal object FxBitmapCache {
    private const val MAX_BYTES = 32L * 1024 * 1024
    private val map = LinkedHashMap<Any, List<ImageBitmap>>()
    private var bytes = 0L
    private fun size(l: List<ImageBitmap>) = l.sumOf { it.width.toLong() * it.height * 4 }

    fun get(key: Any): List<ImageBitmap>? = map.remove(key)?.also { map[key] = it }

    fun put(key: Any, value: List<ImageBitmap>) {
        map.remove(key)?.let { bytes -= size(it) }
        map[key] = value
        bytes += size(value)
        while (bytes > MAX_BYTES && map.size > 1) {
            val first = map.keys.first()
            bytes -= size(map.remove(first)!!)
        }
    }
}

internal class FxLayer(private val kind: String = "") {
    private var key: Any? = null
    private var image: ImageBitmap? = null

    fun draw(scope: DrawScope, key: Any, block: DrawScope.() -> Unit) {
        val w = kotlin.math.ceil(scope.size.width).toInt()
        val h = kotlin.math.ceil(scope.size.height).toInt()
        if (w <= 0 || h <= 0) return
        val k = listOf(kind, key, w, h)
        var img = image
        if (img == null || this.key != k) {
            img = FxBitmapCache.get(k)?.firstOrNull() ?: ImageBitmap(w, h).also { b ->
                androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
                    scope, scope.layoutDirection, androidx.compose.ui.graphics.Canvas(b), scope.size, block,
                )
                FxBitmapCache.put(k, listOf(b))
            }
            image = img
            this.key = k
        }
        scope.drawImage(img)
    }
}

internal class GaugeFxCache {
    val recess = FxLayer("recess")
    val glass = FxLayer("glass")
    val scale = FxLayer("scale")
}


/** ページを切り替えても維持するピーク値 (項目キー → 値。維持する設定のメーターどうしで共有)。アプリを終了すると消える */
/** 最大値針の値 (本体の層が置き、針の層が読む。キーは本体と針の層で共有する針の位置) */
internal object PeakNeedles {
    val values = androidx.compose.runtime.mutableStateMapOf<Any, Double>()
    /** 今の針の位置へ戻している割合 */
    val returns = androidx.compose.runtime.mutableStateMapOf<Any, Float>()
}

/** 最大値の印・針を今の針の位置へ戻す時間 (ミリ秒) */
private const val PEAK_RETURN_MS = 1200

internal object PeakStore {
    val values = HashMap<String, Double>()
    /** 最大値を更新した時刻 (印・針を描く時間を数えるため) */
    val times = HashMap<String, Long>()

    /** 全部のメーターの最大値をリセットした回数 (変わると、表示中のメーターも最大値をやり直す) */
    var generation by androidx.compose.runtime.mutableIntStateOf(0)

    fun resetAll() {
        values.clear()
        times.clear()
        generation++
    }
}

/** ボタンの動作と、押した直後の点灯 */
object ButtonActions {
    private val litUntil = androidx.compose.runtime.mutableStateMapOf<String, Long>()
    private val scope = kotlinx.coroutines.MainScope()

    /** ボタン (メーターの id) が点灯中か */
    fun lit(id: String): Boolean = litUntil.containsKey(id)

    fun press(g: com.obdmeter.data.GaugeConfig, toggleGlow: () -> Unit = {}) {
        when (g.design.buttonAction) {
            com.obdmeter.data.ButtonAction.RESET_PEAKS -> PeakStore.resetAll()
            com.obdmeter.data.ButtonAction.TOGGLE_GLOW -> toggleGlow()
        }
        val id = g.id.toString()
        val until = com.obdmeter.util.nowMs() + 400
        litUntil[id] = until
        scope.launch {
            kotlinx.coroutines.delay(450)
            if (litUntil[id] == until) litUntil.remove(id)
        }
    }
}


/** 文字を描いて、その範囲を [TextHits] に残す (通常表示中のタップで、文字の部分も「見えている部分」にするため) */
internal fun DrawScope.drawTextHit(layout: androidx.compose.ui.text.TextLayoutResult, topLeft: Offset) {
    // 色と光 (影) は毎回はっきり指定する。文字の配置は大きさ・フォントが同じなら使い回されるので、
    // 指定しないと前に描いたときの色・光が残ることがある (発光を OFF にしても光が残るなど)
    val st = layout.layoutInput.style
    drawText(layout, color = st.color, topLeft = topLeft, shadow = st.shadow ?: androidx.compose.ui.graphics.Shadow.None)
    TextHits.current?.add(androidx.compose.ui.geometry.Rect(topLeft, androidx.compose.ui.geometry.Size(layout.size.width.toFloat(), layout.size.height.toFloat())))
}

/** メーターごとの、描いた文字の範囲 (メーターの id → メーターの中の位置、px)。最後に描いたときのもの */
object TextHits {
    internal var current: MutableList<androidx.compose.ui.geometry.Rect>? = null
    private val byGauge = HashMap<String, List<androidx.compose.ui.geometry.Rect>>()

    internal fun begin() { current = ArrayList() }
    internal fun end(id: String) { current?.let { byGauge[id] = it }; current = null }

    /** メーター [id] の中の位置 ([x], [y]) に文字があるか ([slop] だけ広げて判定) */
    fun hit(id: String, x: Float, y: Float, slop: Float): Boolean =
        byGauge[id]?.any { r -> x >= r.left - slop && x <= r.right + slop && y >= r.top - slop && y <= r.bottom + slop } == true
}


/** 接続時のスイープ (メーターを最小 → 最大 → 最小と振る)。[progress] = 0〜1 (null = スイープしていない) */
object Sweep {
    var progress by androidx.compose.runtime.mutableStateOf<Float?>(null)
        private set
    private var job: kotlinx.coroutines.Job? = null

    fun start(scope: kotlinx.coroutines.CoroutineScope, upMs: Long = 900, holdMs: Long = 150, downMs: Long = 900) {
        job?.cancel()
        job = scope.launch {
            try {
                suspend fun ramp(from: Float, to: Float, ms: Long) {
                    val t0 = com.obdmeter.util.nowMs()
                    while (true) {
                        val f = ((com.obdmeter.util.nowMs() - t0).toFloat() / ms).coerceIn(0f, 1f)
                        // ゆっくり出てゆっくり止まる
                        val e = f * f * (3f - 2f * f)
                        progress = from + (to - from) * e
                        if (f >= 1f) break
                        androidx.compose.runtime.withFrameMillis { }
                    }
                }
                ramp(0f, 1f, upMs)
                kotlinx.coroutines.delay(holdMs)
                ramp(1f, 0f, downMs)
            } finally {
                progress = null
            }
        }
    }
}


/**
 * 画像オブジェクト: 画像を枠に合わせて描く (縦横比を保つ・伸ばす)。大きさ・位置のずらし・回転・反転・明るさ・コントラスト
 */
@Composable
fun PictureObject(look: GaugeLook, image: ImageBitmap?, modifier: Modifier = Modifier, placeholder: Boolean = true) {
    Canvas(modifier) {
        if (image == null) {
            // 画像をまだ選んでいない (編集中・編集画面だけ点線の枠を出す)
            if (placeholder) drawRect(GaugeColors.CardBorder, style = Stroke(1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
            return@Canvas
        }
        val w = size.width
        val h = size.height
        val iw = image.width.toFloat()
        val ih = image.height.toFloat()
        val sc = look.imageScale
        val (dw, dh) = if (look.imageKeepAspect) {
            val k = min(w / iw, h / ih) * sc
            iw * k to ih * k
        } else (w * sc) to (h * sc)
        val c = Offset(w / 2 + w * look.imageOffsetX, h / 2 + h * look.imageOffsetY)
        val dst = IntOffset((c.x - dw / 2).roundToInt(), (c.y - dh / 2).roundToInt())
        val dstSize = IntSize(dw.roundToInt().coerceAtLeast(1), dh.roundToInt().coerceAtLeast(1))
        val src = IntSize(image.width, image.height)
        /** 画像の形を ([dx], [dy]) ずらして描く (回転・反転も同じに)。[img] は描く画像 (影づくりでは小さくしたもの) */
        fun DrawScope.silhouette(dx: Float, dy: Float, alpha: Float, filter: androidx.compose.ui.graphics.ColorFilter?, blend: androidx.compose.ui.graphics.BlendMode, img: ImageBitmap = image) {
            withTransform({
                translate(dx, dy)
                rotate(look.imageRotation, c)
                scale(if (look.imageFlipH) -1f else 1f, if (look.imageFlipV) -1f else 1f, c)
            }) { drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), dst, dstSize, alpha = alpha, colorFilter = filter, blendMode = blend) }
        }

        val drop = look.objectShadow && look.shadowStrength > 0f
        val inset = look.imageInset && look.shadowStrength > 0f
        // 影・埋め込みは、画像の形を少しずつずらして何枚も重ねてぼかす。重ねる回数が多いので、
        // 一度画像に描いておき (はみ出す分の余白付き)、ふだんはそれを貼るだけにする
        val m = min(w, h)
        val dist = m * look.imageShadowDistance
        val blur = m * look.imageShadowBlur
        val pad = kotlin.math.ceil(dist + blur + 2f).toInt()
        val fx: List<ImageBitmap> = if (!drop && !inset) emptyList() else {
            val key = listOf("picture", image, w, h, look.imageScale, look.imageKeepAspect, look.imageOffsetX, look.imageOffsetY,
                look.imageRotation, look.imageFlipH, look.imageFlipV, look.shadowStrength, dist, blur, drop, inset)
            FxBitmapCache.get(key) ?: run {
                // ぼかすので、小さな画像で作って貼るときに広げる (重ねる回数と 1 回の重さを減らす)
                val k = if (blur > 6f) (6f / blur).coerceIn(0.2f, 1f) else 1f
                val bw = kotlin.math.ceil((w + pad * 2) * k).toInt().coerceAtLeast(1)
                val bh = kotlin.math.ceil((h + pad * 2) * k).toInt().coerceAtLeast(1)
                val bsize = androidx.compose.ui.geometry.Size(bw.toFloat(), bh.toFloat())
                // 元の画像も、描く大きさまで先に小さくしておく
                val small = ImageBitmap(kotlin.math.ceil(dstSize.width * k).toInt().coerceAtLeast(1), kotlin.math.ceil(dstSize.height * k).toInt().coerceAtLeast(1))
                androidx.compose.ui.graphics.Canvas(small).let { cv ->
                    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(this, layoutDirection, cv,
                        androidx.compose.ui.geometry.Size(small.width.toFloat(), small.height.toFloat())) {
                        drawImage(image, IntOffset.Zero, src, IntOffset.Zero, IntSize(small.width, small.height))
                    }
                }
                val taps = buildList {
                    add(Offset.Zero)
                    val rings = kotlin.math.ceil(blur * k / 1.5f).toInt().coerceIn(0, 6)
                    for (ring in 1..rings) {
                        val n = 8 + ring * 4
                        val r = blur * ring / rings
                        for (k in 0 until n) {
                            val a = 2 * kotlin.math.PI * k / n + ring * 0.37
                            add(Offset((cos(a) * r).toFloat(), (sin(a) * r).toFloat()))
                        }
                    }
                }
                // 重ねると濃くなるので、1 枚ずつは薄く (全部重なった所が [target] くらいになるように)
                fun each(target: Float) = 1f - (1f - target.coerceIn(0f, 0.999f)).toDouble().pow(1.0 / taps.size).toFloat()
                val black = androidx.compose.ui.graphics.ColorFilter.tint(Color.Black, androidx.compose.ui.graphics.BlendMode.SrcIn)
                fun layer(block: DrawScope.() -> Unit): ImageBitmap {
                    val bmp = ImageBitmap(bw, bh)
                    androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(this, layoutDirection, androidx.compose.ui.graphics.Canvas(bmp), bsize) {
                        withTransform({ scale(k, k, Offset.Zero) }) { block() }
                    }
                    return bmp
                }
                val out = ArrayList<ImageBitmap>()
                if (drop) {
                    // 落ちる影: 画像の形を黒く塗って右下へずらす
                    out += layer {
                        val e = each(0.6f * look.shadowStrength)
                        for (t in taps) silhouette(pad + dist * 0.6f + t.x, pad + dist + t.y, e, black, androidx.compose.ui.graphics.BlendMode.SrcOver, small)
                    }
                }
                if (inset) {
                    // 埋め込み: 画像の内側の縁に、左上から内側へ落ちる影と、右下の縁のうっすらした明かり
                    fun innerEdge(color: Color, target: Float, dx: Float, dy: Float) = layer {
                        // 画像の形を塗り
                        val tint = androidx.compose.ui.graphics.ColorFilter.tint(color, androidx.compose.ui.graphics.BlendMode.SrcIn)
                        silhouette(pad.toFloat(), pad.toFloat(), target.coerceIn(0f, 1f), tint, androidx.compose.ui.graphics.BlendMode.SrcOver, small)
                        // ずらした形の分を抜く (抜いた残りが、反対側の縁に沿った帯になる)
                        val e = each(0.98f)
                        for (t in taps) silhouette(pad + dx + t.x, pad + dy + t.y, e, null, androidx.compose.ui.graphics.BlendMode.DstOut, small)
                    }
                    out += innerEdge(Color.Black, 0.75f * look.shadowStrength, dist * 0.6f, dist)
                    out += innerEdge(Color.White, 0.22f * look.shadowStrength, -dist * 0.4f, -dist * 0.6f)
                }
                FxBitmapCache.put(key, out)
                out
            }
        }
        // 小さく作った影を、元の大きさに広げて貼る
        val at = IntOffset(-pad, -pad)
        val full = IntSize(kotlin.math.ceil(w).toInt() + pad * 2, kotlin.math.ceil(h).toInt() + pad * 2)
        fun put(l: ImageBitmap) = drawImage(l, IntOffset.Zero, IntSize(l.width, l.height), at, full)
        if (drop) put(fx[0])
        // 発光 (回転・反転も画像と同じに)
        look.imageGlowSpec(m)?.let { gl ->
            withTransform({
                rotate(look.imageRotation, c)
                scale(if (look.imageFlipH) -1f else 1f, if (look.imageFlipV) -1f else 1f, c)
            }) { drawImageGlowAt(image, dst, dstSize, gl) }
        }
        silhouette(0f, 0f, 1f, look.imageFilter(), androidx.compose.ui.graphics.BlendMode.SrcOver)
        if (inset) for (l in fx.drop(if (drop) 1 else 0)) put(l)
    }
}
