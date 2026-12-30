package com.obdmeter.ui

import androidx.compose.ui.graphics.Color
import com.obdmeter.core.Condition
import com.obdmeter.core.PidCatalog
import com.obdmeter.core.PidDef
import com.obdmeter.data.GaugeConfig
import com.obdmeter.data.GaugeDesign
import com.obdmeter.data.GaugeStyle
import com.obdmeter.ui.gauges.GaugeColors
import com.obdmeter.ui.gauges.GaugeLook

/**
 * メーターの設定 (表示名・範囲・警告値・桁数) を PID 定義に反映した、描画用の定義を返す。
 * 換算式などは元の定義のまま。
 */
fun GaugeConfig.resolvedDef(catalog: PidCatalog): PidDef? {
    val base = catalog.get(pidKey) ?: return null
    val d = design
    val min = d.min ?: base.min
    val max = (d.max ?: base.max).let { if (it > min) it else base.max.coerceAtLeast(min + 1) }
    return base.copy(
        shortName = d.label?.takeIf { it.isNotBlank() } ?: base.shortName,
        min = min,
        max = max,
        decimals = d.decimals ?: base.decimals,
        warnAbove = if (d.useDefaultWarn) base.warnAbove else d.warnAbove,
        warnBelow = if (d.useDefaultWarn) base.warnBelow else d.warnBelow,
    )
}

private fun Long?.color(default: Color): Color = this?.let { Color(it) } ?: default

/**
 * 保存されたデザイン設定を描画用の [GaugeLook] にする。
 * [def] は [resolvedDef] 済みのもの (範囲・警告値が反映されている)。
 */
fun GaugeDesign.toLook(def: PidDef, style: GaugeStyle): GaugeLook {
    val accent = color.color(GaugeColors.Accent)
    // 角度: 保存は「12 時 = 0°、時計回り」、描画は「3 時 = 0°」
    val s = startAngle.coerceIn(-360f, 360f)
    val e = endAngle.coerceIn(-360f, 360f)
    val cw = (e - s).let { if (it <= 0f) it + 360f else it }.coerceIn(10f, 360f)
    // 反時計回り (アナログのみ): 開始から終了へ角度が減る向きに進む。描画では負の振れ幅として扱う
    val sweep = if (counterClockwise && style == GaugeStyle.ANALOG) {
        -((s - e).let { if (it <= 0f) it + 360f else it }.coerceIn(10f, 360f))
    } else cw

    val zone: ClosedFloatingPointRange<Double>? = when {
        !showRedZone -> null
        redZoneFrom != null || redZoneTo != null -> {
            val from = redZoneFrom ?: def.min
            val to = redZoneTo ?: def.max
            if (to > from) from..to else null
        }
        def.warnAbove != null -> def.warnAbove!!..def.max
        def.warnBelow != null -> def.min..def.warnBelow!!
        else -> null
    }

    // 時計: 12 時から 1 周、目盛りは 12 等分、弧とレッドゾーンは無し
    val clock = clockMode && style == GaugeStyle.ANALOG
    fun hand(h: com.obdmeter.data.ClockHand) = if (!h.show) null else
        com.obdmeter.ui.gauges.HandLook(h.color?.let { Color(it) }, h.length.coerceIn(0.1f, 1.3f), h.width.coerceIn(0.1f, 5f))
    return GaugeLook(
        accent = accent,
        startAngle = if (clock) -90f else s - 90f,
        sweep = if (clock) 360f else sweep,
        majorDivisions = if (clock) 12 else majorDivisions?.takeIf { it in 1..40 },
        clock = if (clock) com.obdmeter.ui.gauges.ClockLook(hand(clockHour), hand(clockMinute), hand(clockSecond), clockSecondSmooth) else null,
        minorDivisions = minorDivisions.coerceIn(0, 9),
        midTick = midTick,
        midTickLength = midTickLength.coerceIn(0.3f, 1f),
        scaleOutline = scaleOutline,
        scaleWarp = if (clock || (style != GaugeStyle.ANALOG && style != GaugeStyle.POLY)) null else com.obdmeter.ui.gauges.ScaleWarp.pairs(def.min, def.max, scaleWarp),
        majorTickLength = majorTickLength.coerceIn(0.2f, 4f),
        minorTickLength = minorTickLength.coerceIn(0.2f, 4f),
        labelGap = labelGap.coerceIn(-0.1f, 0.3f),
        majorTickWidth = majorTickWidth.coerceIn(0.1f, 6f),
        minorTickWidth = minorTickWidth.coerceIn(0.1f, 6f),
        labelEvery = labelEvery.coerceIn(1, 10),
        labelAnchor = labelAnchor,
        labelOffsetX = labelOffsetX.coerceIn(-0.5f, 0.5f),
        labelOffsetY = labelOffsetY.coerceIn(-0.5f, 0.5f),
        unitAtLastLabel = unitAtLastLabel,
        showLabels = showLabels,
        tickRadius = tickRadius.coerceIn(0.3f, 2f),
        tickColor = tickColor.color(GaugeColors.Tick),
        labelColor = labelColor.color(GaugeColors.SubText),
        labelSize = labelSize.coerceIn(0.4f, 2.5f),
        ring = ring,
        ringColor = ringColor.color(if (ring == com.obdmeter.data.RingStyle.BEZEL) GaugeColors.Bezel else GaugeColors.Ring),
        showTrack = showTrack,
        showValueArc = showValueArc && !clock,
        arcWidth = arcWidth.coerceIn(0f, 3f),
        redZone = if (clock) null else zone,
        redZoneColor = redZoneColor.color(GaugeColors.WarnZone),
        showNeedle = showNeedle,
        needleColor = needleColor.color(GaugeColors.Text),
        needleLength = needleLength.coerceIn(0.3f, 1.3f),
        needleWidth = needleWidth.coerceIn(0.2f, 4f),
        needleTail = needleTail.coerceIn(0f, 0.6f),
        needleStart = needleStart.coerceIn(0f, 0.95f),
        needleImage = needleImage,
        needleImageScale = needleImageScale.coerceIn(0.05f, 3f),
        needleImageAngle = needleImageAngle,
        needleImagePivotX = needleImagePivotX.coerceIn(0f, 1f),
        needleImagePivotY = needleImagePivotY.coerceIn(0f, 1f),
        knobColor = knobColor?.let { Color(it) },
        knobSize = knobSize.coerceIn(0f, 4f),
        pivotX = pivotX.coerceIn(-0.5f, 0.5f),
        pivotY = pivotY.coerceIn(-0.5f, 0.5f),
        scaleRoundness = scaleRoundness.coerceIn(0.3f, 1.5f),
        recessDepth = recessDepth.coerceIn(0f, 1f),
        recessCorner = recessCorner.coerceIn(0f, 0.5f),
        glassStrength = glassStrength.coerceIn(0f, 1f),
        glassAngle = glassAngle,
        glassSize = glassSize?.coerceIn(0.3f, 1f),
        ringThickness = ringThickness.coerceIn(0.2f, 4f),
        ringDepth = ringDepth.coerceIn(0f, 1f),
        ringInner = ringInner.coerceIn(0f, 0.8f),
        valueOffsetX = valueOffsetX.coerceIn(-0.95f, 0.95f),
        imageOffsetX = imageOffsetX.coerceIn(-0.6f, 0.6f),
        imageOffsetY = imageOffsetY.coerceIn(-0.6f, 0.6f),
        faceColor = faceColor?.let { Color(it) },
        faceScale = faceScale.coerceIn(0.2f, 1.5f),
        faceHole = faceHole.coerceIn(0f, 0.95f),
        polyPoints = polyPoints?.takeIf { it.size >= 2 } ?: com.obdmeter.ui.gauges.PolyShape.Preset.BMW_LEFT.points,
        polyRound = polyRound.coerceIn(0f, 0.5f),
        polyBand = polyBand.coerceIn(0f, 0.6f),
        polyBandStrength = polyBandStrength.coerceIn(0f, 2f),
        polyLine = polyLine.coerceIn(0f, 5f),
        polyNeedlePerpendicular = polyNeedlePerpendicular,
        panelStyle = panelStyle,
        panelDepth = panelDepth.coerceIn(0f, 1f),
        panelGloss = panelGloss,
        valueBgColor = valueBg.color?.let { Color(it) },
        valueBgW = valueBg.w.coerceIn(0.05f, 1.5f),
        valueBgH = valueBg.h.coerceIn(0.03f, 1.5f),
        valueBgX = valueBg.x.coerceIn(-1f, 1f),
        valueBgY = valueBg.y.coerceIn(-1f, 1f),
        valueBgCorner = valueBg.corner.coerceIn(0f, 0.5f),
        valueBgPanelStyle = valueBg.panelStyle,
        valueBgPanelDepth = valueBg.panelDepth.coerceIn(0f, 1f),
        valueBgGloss = valueBg.gloss,
        valueBgRecess = valueBg.recess.coerceIn(0f, 1f),
        needleShadow = needleShadow,
        objectShadow = objectShadow,
        shadowStrength = shadowStrength.coerceIn(0f, 1.5f),
        barAngle = barAngle.coerceIn(-180f, 180f),
        barSegments = barSegments.coerceIn(0, 60),
        barSegmentGap = barSegmentGap.coerceIn(0.05f, 0.8f),
        barArc = barArc,
        barTaper = barTaper.coerceIn(0f, 1f),
        barOffColor = barOffColor?.let { Color(it) },
        barZoneColors = barZoneColors,
        barMidColor = barMidColor.color(Color(0xFFFFC107)),
        // 中間の色にする値を決めていないときは、編集画面の表示と同じく範囲の 70% から
        barMidFrom = barMidFrom ?: if (barZoneColors && def.max > def.min) def.min + (def.max - def.min) * 0.7 else null,
        barZoneLabels = barZoneLabels,
        glow = glow.coerceIn(0f, 1f),
        scaleGlow = scaleGlow.coerceIn(0f, 1f),
        needleGlow = needleGlow.coerceIn(0f, 1f),
        smoothing = smoothing.coerceIn(0f, 1f),
        showTicks = showTicks,
        arcRoundCap = arcRoundCap,
        trackColor = trackColor?.let { Color(it) },
        arcTipDot = arcTipDot,
        arcTipColor = arcTipColor.color(Color.White),
        ghostDigits = ghostDigits,
        ghostAlpha = ghostAlpha.coerceIn(0.03f, 0.6f),
        nameOffsetX = nameOffsetX.coerceIn(-0.6f, 0.6f),
        nameOffsetY = nameOffsetY.coerceIn(-0.6f, 0.6f),
        nameColor = nameColor.color(labelColor.color(GaugeColors.SubText)),
        unitOffsetX = unitOffsetX.coerceIn(-0.6f, 0.6f),
        unitOffsetY = unitOffsetY.coerceIn(-0.6f, 0.6f),
        unitColor = unitColor.color(labelColor.color(GaugeColors.SubText)),
        lampValueInside = lampValueInside ?: com.obdmeter.core.DeviceItems.isMisfireLog(def.key),
        lampCondition = lampCondition.takeIf { it.isNotBlank() }?.let { runCatching { Condition.compile(it) }.getOrNull() },
        valueTexts = valueTexts.mapNotNull { v ->
            v.condition.takeIf { it.isNotBlank() }?.let { runCatching { Condition.compile(it) }.getOrNull() }?.let { it to v.text }
        },
        lampOnColor = lampOnColor.color(GaugeColors.Warn),
        lampOffColor = lampOffColor.color(Color(0xFF2A2F36)),
        chartSpanMs = chartSpanSec.coerceIn(60, 31 * 86_400) * 1000L,
        // 変化したときだけ記録するグラフは、値が続いていた区間を記録側で覚えているので、間隔は最短として扱う
        chartIntervalMs = if (recordOnChange) 1_000L
            else (recordIntervalSec.coerceIn(1f, 600f) * 1000).toLong(),
        chartSkipGaps = chartSkipGaps,
        chartStep = recordOnChange,
        legendPosition = legendPosition,
        legendAlign = legendAlign,
        legendScale = legendScale.coerceIn(0.4f, 3f),
        monitorWindow = com.obdmeter.data.Monitor.windowIndex(monitorWindowMs),
        monitorSortByTime = monitorSortByTime,
        monitorCapture = monitorCaptureKeys.isNotEmpty(),
        legendBgAlpha = legendBgAlpha.coerceIn(0f, 1f),
        tableMaxRows = tableMaxRows.coerceIn(1, 30),
        tableValueBg = tableValueBg?.let { Color(it) },
        tableValueImage = tableValueImage,
        tableNameRatio = tableNameRatio.coerceIn(0f, 0.7f),
        tableUnitRatio = tableUnitRatio.coerceIn(0f, 0.5f),
        tableUnitInline = tableUnitInline,
        tableNameInline = tableNameInline,
        tableNamePos = tableNamePos,
        tableNameSize = tableNameSize.coerceIn(0.3f, 3f),
        tableUnitSize = tableUnitSize.coerceIn(0.3f, 3f),
        tableMarginBottom = tableMarginBottom.coerceIn(0f, 0.6f),
        tableMarginRight = tableMarginRight.coerceIn(0f, 0.6f),
        tableRowGap = tableRowGap.coerceIn(-60f, 80f),
        tableColGap = tableColGap.coerceIn(-60f, 120f),
        tableGauge = tableGauge,
        tableGaugePos = tableGaugePos,
        tableGaugeWidth = tableGaugeWidth.coerceIn(0.2f, 4f),
        chartColors = chartColors.map { c -> c?.let { Color(it) } },
        showPeak = showPeak,
        arcGlow = arcGlow.coerceIn(0f, 2f),
        peakKeep = peakKeep,
        peakEngineRunningOnly = peakEngineRunningOnly,
        peakMark = peakMarkShow,
        peakNeedle = peakNeedle && style == GaugeStyle.ANALOG,
        peakNeedleColor = peakNeedleColor?.let { Color(it) } ?: peakColor.color(GaugeColors.Peak).copy(alpha = 0.55f),
        peakHoldSec = peakHoldSec.coerceIn(0f, 600f),
        peakNeedleLength = peakNeedleLength.coerceIn(0.1f, 1.5f),
        peakNeedleWidth = peakNeedleWidth.coerceIn(0.1f, 5f),
        peakColor = peakColor.color(GaugeColors.Peak),
        peakMarkWidth = peakMarkWidth.coerceIn(0.2f, 6f),
        peakMarkLength = peakMarkLength.coerceIn(0.2f, 6f),
        showPeakValue = showPeakValue,
        peakTextColor = peakTextColor.color(peakColor.color(GaugeColors.Peak)),
        peakTextSize = peakTextSize.coerceIn(0.3f, 4f),
        peakTextX = peakTextX.coerceIn(-1f, 1f),
        peakTextY = peakTextY.coerceIn(-1f, 1f),
        peakPop = peakPop,
        peakPopSec = peakPopSec.coerceIn(0.5f, 30f),
        peakPopLive = peakPopLive,
        peakPopMin = peakPopMin,
        peakPopColor = peakPopColor.color(peakTextColor.color(peakColor.color(GaugeColors.Peak))),
        peakPopBg = peakPopBgColor.color(Color.Black).copy(alpha = peakPopBgAlpha.coerceIn(0f, 1f)),
        tapPop = tapPop,
        tapPopColor = tapPopColor.color(valueColor.color(if (style == GaugeStyle.DIGITAL && color != null) accent else GaugeColors.Text)),
        tapPopBg = tapPopBgColor.color(Color.Black).copy(alpha = tapPopBgAlpha.coerceIn(0f, 1f)),
        tapPopSec = tapPopSec.coerceIn(0.5f, 60f),
        showValue = showValue,
        // デジタル表示はメーター色を数値の色にする (以前からの動作)
        valueColor = valueColor.color(if (style == GaugeStyle.DIGITAL && color != null) accent else GaugeColors.Text),
        valuePosition = valuePosition.coerceIn(-0.9f, 0.9f),
        valueSize = valueSize.coerceIn(0.3f, if (style == GaugeStyle.DIGITAL) 5f else 3f),
        showName = showName,
        showUnit = showUnit,
        image = backgroundImage,
        imageScale = imageScale.coerceIn(0.1f, 3f),
        imageRotation = imageRotation,
        imageFlipH = imageFlipH,
        imageFlipV = imageFlipV,
        imageKeepAspect = imageKeepAspect,
        imageShadowDistance = imageShadowDistance.coerceIn(0f, 0.3f),
        imageShadowBlur = imageShadowBlur.coerceIn(0f, 0.2f),
        imageInset = imageInset && style == GaugeStyle.IMAGE,
        mapZoom = mapZoom.coerceIn(3f, 21f),
        mapTilt = mapTilt.coerceIn(0f, 67f),
        mapDark = mapDark,
        mapFadeH = mapFadeH,
        mapFadeV = mapFadeV,
        mapFadeWidth = mapFadeWidth.coerceIn(0.02f, 0.5f),
        mapFadeColor = mapFadeColor?.let { Color(it) } ?: Color.Black,
        mapArrowColor = mapArrowColor?.let { Color(it) } ?: Color(0xFF2F9BFF),
        mapArrowSize = mapArrowSize.coerceIn(0.3f, 3f),
        mapAuto = mapAuto,
        mapSlowSpeed = mapSlowSpeed.coerceIn(0f, 300f),
        mapSlowZoom = mapSlowZoom.coerceIn(3f, 21f),
        mapSlowTilt = mapSlowTilt.coerceIn(0f, 67f),
        mapFastSpeed = mapFastSpeed.coerceIn(0f, 300f),
        mapFastZoom = mapFastZoom.coerceIn(3f, 21f),
        mapFastTilt = mapFastTilt.coerceIn(0f, 67f),
        mapOverrideSec = mapOverrideSec.coerceIn(0f, 600f),
        mapControls = mapControls,
        mapTraffic = mapTraffic,
        mapType = mapType,
        mapBuildings = mapBuildings,
        imageBrightness = imageBrightness.coerceIn(-1f, 1f),
        imageContrast = imageContrast.coerceIn(0f, 2f),
        imageTint = imageTint?.let { Color(it) },
        imageTintStrength = imageTintStrength.coerceIn(0f, 1f),
        imageGlow = imageGlow.coerceIn(0f, 1f),
        imageGlowColor = imageGlowColor?.let { Color(it) } ?: imageTint?.let { Color(it) } ?: Color.White,
        imageGlowSize = imageGlowSize.coerceIn(0.005f, 0.4f),
        valueFont = valueFont,
        labelFont = labelFont,
        // 画像オブジェクトはカードを出さない (画像だけ)
        showCard = showCard && style != GaugeStyle.IMAGE,
    )
}

fun GaugeConfig.look(def: PidDef): GaugeLook = design.toLook(def, style)
