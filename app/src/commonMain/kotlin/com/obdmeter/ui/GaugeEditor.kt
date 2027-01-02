package com.obdmeter.ui

import com.obdmeter.util.format

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.requiredSize
import com.obdmeter.data.HistoryStore
import com.obdmeter.data.historyRetentionMs
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import com.obdmeter.ui.gauges.chartColor
import com.obdmeter.core.Condition
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SliderDefaults
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.RadioButton
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obdmeter.data.FontEntry
import com.obdmeter.ui.gauges.LocalFontLibrary
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.obdmeter.core.PidCatalog
import com.obdmeter.data.GaugeConfig
import com.obdmeter.data.GaugeDesign
import com.obdmeter.data.GaugeStyle
import com.obdmeter.data.hasGlowOffDesign
import com.obdmeter.data.withGlowOffFrom
import com.obdmeter.data.Layout
import com.obdmeter.data.RingStyle
import com.obdmeter.ui.gauges.GaugeCard
import com.obdmeter.ui.gauges.GaugeColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * メーター 1 個のデザイン編集 (全画面)。上 (横画面では左) にプレビュー、下に設定。
 * 変更は下書きに入れて少し遅れて保存する (スライダー操作が重くならないように)。
 */
@Composable
fun GaugeSettingsDialog(
    vm: MainViewModel,
    gauge: GaugeConfig,
    catalog: PidCatalog,
    supported: Set<Int>?,
    liveValue: Double?,
    /** プレビューのグラフに出す記録 */
    historySlot: String?,
    onChange: (GaugeConfig) -> Unit,
    onBringToFront: () -> Unit,
    onDelete: () -> Unit,
    onCreateCustomPid: () -> Unit,
    /** 重なりの順番 (+1 = 1 つ手前、-1 = 1 つ奥、MAX = 最前面、MIN = 最背面) */
    onMoveZ: (Int) -> Unit = {},
    /** このメーターが入っているグループのメーターの数 (グループでなければ 1)。削除はグループごと */
    groupSize: Int = 1,
    onDismiss: () -> Unit,
) {
    var draft by remember(gauge.id) { mutableStateOf(gauge) }
    val toast = rememberToast()
    val cellAspect by vm.cellAspect.collectAsState()
    val cellSize by vm.cellSizeDp.collectAsState()
    val latestOnChange by rememberUpdatedState(onChange)
    // 下書きを 250ms 遅れで保存
    LaunchedEffect(draft) {
        if (draft != gauge) {
            delay(250)
            latestOnChange(draft)
        }
    }
    val close = {
        if (draft != gauge) onChange(draft)
        onDismiss()
    }

    var tab by remember { mutableStateOf(EditorTab.ITEM) }
    var showPicker by remember { mutableStateOf(false) }
    var showFallbackPicker by remember { mutableStateOf(false) }
    var showChartPicker by remember { mutableStateOf(false) }
    var showCapturePicker by remember { mutableStateOf(false) }
    /** フォント選択ダイアログの対象 ("value" / "label")。null = 閉じる */
    var fontPickerFor by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    // 発光の ON / OFF で別のデザインを持つとき、いま編集しているのが発光 OFF 用か
    var editOff by remember { mutableStateOf(false) }
    val editingOff = editOff && draft.glowOffDesign != null && draft.style.hasGlowOffDesign
    /** タブ・プレビューに渡すメーター (発光 OFF 用を編集中は、そのデザインに差し替えたもの) */
    val shown = if (editingOff) draft.copy(design = draft.design.withGlowOffFrom(draft.glowOffDesign!!, draft.style)) else draft
    /** 発光 OFF 用を編集中に変えたデザイン [d]: 色は発光 OFF 用に、色以外は共通 (発光 ON のデザイン) に入れる */
    fun splitOff(c: GaugeConfig, d: GaugeDesign): GaugeConfig = c.copy(design = d.withGlowOffFrom(draft.design, c.style), glowOffDesign = d)
    /** タブからメーター全体を変えたとき */
    fun setConfig(c: GaugeConfig) {
        draft = if (editingOff) splitOff(c, c.design) else c
    }
    val def = shown.resolvedDef(catalog)
    var useLive by remember { mutableStateOf(false) }
    var previewFraction by remember { mutableFloatStateOf(0.65f) }
    val previewValue = if (useLive) liveValue else def?.let { it.min + (it.max - it.min) * previewFraction }

    fun update(transform: (GaugeDesign) -> GaugeDesign) {
        val off = draft.glowOffDesign
        draft = if (editingOff && off != null) splitOff(draft, transform(draft.design.withGlowOffFrom(off, draft.style)))
        else draft.copy(design = transform(draft.design))
    }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(GaugeColors.Background).safeDrawingPadding()) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth > maxHeight
                val previewHeight = maxHeight * 0.38f
                val preview: @Composable (Modifier) -> Unit = { m ->
                    Column(m.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            // ダッシュボードで実際に表示する大きさ (dp) で描いてから、枠に収まるように拡大縮小する。
                            // 文字の大きさ (sp)・余白 (dp) と、メーターの大きさとの比率まで実物と同じになる
                            val ratio = (draft.w.coerceAtLeast(1) * cellAspect / draft.h.coerceAtLeast(1)).coerceIn(0.2f, 6f)
                            val real = cellSize?.let { (cw, ch) ->
                                // ダッシュボードのメーターは周りに 3dp ずつ空けて置く
                                (cw * draft.w - 6f).coerceAtLeast(10f) to (ch * draft.h - 6f).coerceAtLeast(10f)
                            }
                            val previewModifier = if (real != null) {
                                val k = minOf(maxWidth.value / real.first, maxHeight.value / real.second)
                                Modifier.requiredSize(real.first.dp, real.second.dp).graphicsLayer { scaleX = k; scaleY = k }
                            } else Modifier.aspectRatio(ratio)
                            if (def != null) {
                                // 目盛りの可変間隔: 目盛りタブを開いているときは、プレビューの主目盛りを指で動かせる
                                val warpDrag = draft.style == GaugeStyle.ANALOG && !shown.design.clockMode && shown.design.scaleWarp != null &&
                                    EditorTabs.keepOrFirst(draft.style, tab) == EditorTab.SCALE
                                GaugeCard(
                                    def = def,
                                    value = previewValue,
                                    style = draft.style,
                                    unsupported = false,
                                    // 発光 OFF 用を編集中は、ダッシュボードと同じく発光を止めて描く
                                    look = shown.look(def).let { if (editingOff) it.copy(glow = 0f, scaleGlow = 0f, needleGlow = 0f, imageGlow = 0f) else it }
                                        .let { if (draft.style == GaugeStyle.POLY && EditorTabs.keepOrFirst(draft.style, tab) == EditorTab.SHAPE) it.copy(polyShowPoints = true) else it },
                                    modifier = if (warpDrag) previewModifier.then(scaleWarpDrag(shown, def, ::update))
                                        // 折れ線メーター: 「形・目盛り」タブでは、プレビューの角を指で動かせる
                                        else if (draft.style == GaugeStyle.POLY && EditorTabs.keepOrFirst(draft.style, tab) == EditorTab.SHAPE)
                                            previewModifier.then(polyPointDrag(shown, ::update))
                                        else previewModifier,
                                    series = if (draft.style == GaugeStyle.CHART || draft.style == GaugeStyle.TABLE || draft.style == GaugeStyle.MONITOR) {
                                        chartSeries(draft, def, mapOf(def.key to (previewValue ?: 0.0)), catalog)
                                    } else emptyList(),
                                    historySlot = historySlot,
                                )
                            } else {
                                Text("項目が見つかりません", color = GaugeColors.SubText)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("プレビュー値", fontSize = 12.sp, color = GaugeColors.SubText)
                            Slider(
                                value = previewFraction,
                                onValueChange = { previewFraction = it; useLive = false },
                                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                            )
                            FilterChip(useLive, { useLive = !useLive }, { Text("実測値") })
                        }
                    }
                }
                // 表示形式ごとのタブ (その形式で使わない設定は出さない)
                val tabs = EditorTabs.forStyle(draft.style)
                val currentTab = EditorTabs.keepOrFirst(draft.style, tab)
                val onPickFont: (String) -> Unit = { target -> fontPickerFor = target }
                val settings: @Composable (Modifier) -> Unit = { m ->
                    Column(m) {
                        if (draft.style.hasGlowOffDesign) {
                            // 発光の ON / OFF ボタンでページの発光を止めたとき用に、別のデザインを持てる (既定は 1 つ)
                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(if (draft.style == GaugeStyle.IMAGE) "発光 ON / OFF で画像を分ける"
                                    else if (draft.style == GaugeStyle.MAP) "発光 ON / OFF (ライト連動) で地図の色味を分ける" else "発光 ON / OFF で色を分ける",
                                    fontSize = 13.sp, modifier = Modifier.weight(1f))
                                Switch(checked = draft.glowOffDesign != null, onCheckedChange = { on ->
                                    draft = draft.copy(glowOffDesign = if (on) draft.design else null)
                                    editOff = on
                                })
                            }
                            if (draft.glowOffDesign != null) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 12.dp).horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    FilterChip(!editingOff, { editOff = false }, { Text("発光 ON のとき") })
                                    FilterChip(editingOff, { editOff = true }, { Text("発光 OFF のとき") })
                                    if (editingOff) TextButton(onClick = { draft = draft.copy(glowOffDesign = draft.design) }) { Text(if (draft.style == GaugeStyle.IMAGE) "ON の画像をコピー" else "ON の色をコピー") }
                                }
                                Text(
                                    if (draft.style == GaugeStyle.IMAGE) "発光 ON / OFF で分かれるのは画像・明るさ・コントラストです。大きさ・位置・角度・反転・影などは、どちらで変えても共通です。"
                                    else if (draft.style == GaugeStyle.TABLE) "発光 ON / OFF で分かれるのは色の設定と、値の部分の背景画像です。行数・幅・文字の大きさなどは、どちらで変えても共通です。"
                                    else if (draft.style == GaugeStyle.MAP) "発光 ON / OFF で分かれるのは、地図の種類・暗い配色・フェードの色・矢印の色です。ライト連動にしていれば、ライト ON (夜) は「発光 ON」、ライト OFF (昼) は「発光 OFF」の地図になります。ズーム・傾き・レイヤなどは共通です。"
                                    else "発光 ON / OFF で分かれるのは色の設定と、画像の明るさ・コントラストです。それ以外 (大きさ・目盛り・針の形・画像など) は、どちらで変えても共通です。",
                                    fontSize = 11.sp, color = GaugeColors.SubText, modifier = Modifier.padding(horizontal = 12.dp),
                                )
                            }
                        }
                        ScrollableTabRow(selectedTabIndex = tabs.indexOf(currentTab), edgePadding = 8.dp) {
                            tabs.forEach { t ->
                                Tab(selected = currentTab == t, onClick = { tab = t }, text = { Text(t.label) })
                            }
                        }
                        val editScroll = rememberScrollState()
                        Column(Modifier.weight(1f).guardTapsWhileScrolling(editScroll).verticalScroll(editScroll).padding(horizontal = 16.dp)) {
                            when (currentTab) {
                                EditorTab.ITEM, EditorTab.ITEM_AXIS -> ItemTab(shown, catalog, ::update, ::setConfig, { showPicker = true },
                                    { showFallbackPicker = true }, { showChartPicker = true }, { showCapturePicker = true })
                                EditorTab.SCALE -> ScaleTab(shown, def, ::update)
                                EditorTab.SHAPE -> PolyTab(shown, def, ::update)
                                EditorTab.MAP -> MapTab(shown, ::update)
                                EditorTab.BAR -> BarTab(shown, def, ::update)
                                EditorTab.LAMP -> LampTab(shown, ::update, onPickFont)
                                EditorTab.BUTTON -> ButtonTab(draft, ::update, { draft = it }, onPickFont)
                                EditorTab.TABLE -> TableTab(shown, ::update, onPickFont)
                                EditorTab.VIEW -> if (draft.style == GaugeStyle.CHART) ChartViewTab(draft, ::update, onPickFont)
                                    else MonitorViewTab(draft, ::update, onPickFont)
                                EditorTab.RECORD -> ChartRecordTab(draft, catalog, ::update)
                                EditorTab.LOOK -> LookTab(shown, ::update, onPickFont)
                                EditorTab.IMAGE -> ImageTab(shown, ::update)
                                EditorTab.PLACE -> PlaceTab(shown, ::setConfig, {
                                    vm.copyGauge(draft)
                                    toast("コピーしました。下の「貼り付け」で、このページや別のページに貼り付けられます")
                                }, onMoveZ) { confirmDelete = true }
                            }
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                }

                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = close) { Icon(Icons.Default.Close, "閉じる") }
                        Text("メーターのデザイン", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        FilledTonalButton(onClick = close, modifier = Modifier.padding(end = 8.dp)) { Text("完了") }
                    }
                    if (wide) {
                        Row(Modifier.fillMaxSize()) {
                            preview(Modifier.weight(1f).fillMaxHeight())
                            settings(Modifier.weight(1.1f).fillMaxHeight())
                        }
                    } else {
                        preview(Modifier.fillMaxWidth().height(previewHeight))
                        settings(Modifier.fillMaxWidth().weight(1f))
                    }
                }
            }
        }

        fontPickerFor?.let { target ->
            FontPickerDialog(
                vm = vm,
                title = if (target == "value") "数値のフォント" else "文字のフォント",
                selected = if (target == "value") draft.design.valueFont else draft.design.labelFont,
                onPick = { id ->
                    update { if (target == "value") it.copy(valueFont = id) else it.copy(labelFont = id) }
                    fontPickerFor = null
                },
                onDismiss = { fontPickerFor = null },
            )
        }
        if (showFallbackPicker) {
            ItemPickerDialog(
                catalog = catalog,
                supported = supported,
                onPick = { picked ->
                    draft = draft.copy(fallbackKey = picked.key.takeIf { it != draft.pidKey })
                    showFallbackPicker = false
                },
                onCreateCustom = { showFallbackPicker = false; close(); onCreateCustomPid() },
                onDismiss = { showFallbackPicker = false },
            )
        }
        if (showChartPicker) {
            ItemPickerDialog(
                catalog = catalog,
                supported = supported,
                onPick = { picked ->
                    if (picked.key !in draft.chartAllKeys) draft = draft.copy(chartKeys = draft.chartKeys + picked.key)
                    showChartPicker = false
                },
                onCreateCustom = { showChartPicker = false; close(); onCreateCustomPid() },
                onDismiss = { showChartPicker = false },
            )
        }
        if (showCapturePicker) {
            ItemPickerDialog(
                catalog = catalog,
                supported = supported,
                onPick = { picked ->
                    val keys = draft.design.monitorCaptureKeys
                    val next = if (picked.key in keys) keys - picked.key
                        else if (keys.size < com.obdmeter.data.MonitorCapture.MAX_KEYS) keys + picked.key else keys
                    draft = draft.copy(design = draft.design.copy(monitorCaptureKeys = next))
                },
                onCreateCustom = { showCapturePicker = false; close(); onCreateCustomPid() },
                onDismiss = { showCapturePicker = false },
                title = "変動時に記録する項目 (${draft.design.monitorCaptureKeys.size}/${com.obdmeter.data.MonitorCapture.MAX_KEYS})",
                selected = draft.design.monitorCaptureKeys.toSet(),
                showReadKind = true,
            )
        }
        if (showPicker) {
            ItemPickerDialog(
                catalog = catalog,
                supported = supported,
                onPick = { picked ->
                    // 項目を変えたら、前の項目用の範囲・表示名・レッドゾーンなどはリセットする
                    draft = draft.copy(
                        pidKey = picked.key,
                        design = draft.design.copy(
                            label = null, min = null, max = null, decimals = null, useDefaultWarn = true,
                            warnAbove = null, warnBelow = null, redZoneFrom = null, redZoneTo = null,
                            majorDivisions = null,
                        ),
                    )
                    showPicker = false
                },
                onCreateCustom = { showPicker = false; close(); onCreateCustomPid() },
                onDismiss = { showPicker = false },
            )
        }
        if (confirmDelete) {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text(if (groupSize > 1) "グループのメーター $groupSize 個を削除しますか？" else "このメーターを削除しますか？") },
                text = if (groupSize > 1) {
                    { Text("このメーターはグループに入っているので、同じグループのメーターもまとめて削除します。「元に戻す」で戻せます。") }
                } else null,
                confirmButton = {
                    TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("削除", color = GaugeColors.Warn) }
                },
                dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("キャンセル") } },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// タブ: 項目 (表示する項目・表示形式・範囲など。値テーブル・グラフ・変動監視は並べる項目も)
// ---------------------------------------------------------------------------

@Composable
private fun ItemTab(
    g: GaugeConfig,
    catalog: PidCatalog,
    update: ((GaugeDesign) -> GaugeDesign) -> Unit,
    replace: (GaugeConfig) -> Unit,
    onChangeItem: () -> Unit,
    onPickFallback: () -> Unit,
    onAddChartItem: () -> Unit,
    onAddCaptureItem: () -> Unit,
) {
    val base = catalog.get(g.pidKey)
    val d = g.design
    Head("表示形式")
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        GaugeStyle.entries.forEach { s ->
            FilterChip(g.style == s, {
                // 折れ線メーターは形が四角くないので、はじめはカードの背景を消して透かす
                replace(if (s == GaugeStyle.POLY && g.style != GaugeStyle.POLY) g.copy(style = s, design = g.design.copy(showCard = false)) else g.copy(style = s))
            }, { Text(s.label) }, Modifier.padding(end = 6.dp))
        }
    }
    Hint("表示形式を変えると、その形式で使う設定のタブに切り替わります (ほかの形式の設定は残っています)。")

    Head("表示する項目")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(base?.name ?: "(見つかりません: ${g.pidKey})", fontWeight = FontWeight.Medium)
            if (base != null) Text("${base.sourceLabel()}  ${base.unit}", color = GaugeColors.SubText, fontSize = 12.sp)
        }
        OutlinedButton(onClick = onChangeItem) { Text("変更") }
    }

    when (g.style) {
        GaugeStyle.TABLE -> {
            Head("表に並べる項目")
            Hint("上から順に並べ、1 段の最大行数を超えたら右に段を増やします。先頭は上の「表示する項目」です。")
            ItemRows(g, catalog, update, replace, onAddChartItem)
        }
        GaugeStyle.MONITOR -> {
            Head("監視する項目")
            Hint(
                "各項目の値が変わった回数と時刻・値を記録し、直近の期間ごとに変動回数の多い順 (同じ回数なら登録順) に並べます。" +
                    "先頭は上の「表示する項目」です。"
            )
            ItemRows(g, catalog, update, replace, onAddChartItem)
            SwitchLine(
                "増えたときだけ記録",
                "生涯失火数など減らないはずの値用。値が減ったときは記録せず (一時的に古い値が読めても数えない)、前回の値を超えたときだけ記録します",
                g.design.monitorIncreaseOnly,
            ) { v -> update { it.copy(monitorIncreaseOnly = v) } }
            CaptureItems(g, catalog, update, onAddCaptureItem)
        }
        GaugeStyle.CHART -> ChartItems(g, catalog, update, replace, onAddChartItem)
        else -> {}
    }

    if (g.style != GaugeStyle.MONITOR) {
        Head("代替項目 (イグニッション OFF 時など)")
        Hint(
            "上の項目が読めないときに、代わりに表示する項目です。BMW ではイグニッション OFF の間、" +
                "標準の項目 (水温・電圧など) はエンジン ECU が応答を拒否します。" +
                "同じ値を読むカスタム PID を指定しておくと、OFF の間はそちらの値を表示します。" +
                "単位と範囲は上の項目に合わせてください。"
        )
        val fb = g.fallbackKey?.let { catalog.get(it) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                when {
                    g.fallbackKey == null -> Text("なし", color = GaugeColors.SubText)
                    fb == null -> Text("(見つかりません: ${g.fallbackKey})", color = GaugeColors.Warn)
                    else -> {
                        Text(fb.name, fontWeight = FontWeight.Medium)
                        Text("${fb.sourceLabel()}  ${fb.unit}", color = GaugeColors.SubText, fontSize = 12.sp)
                    }
                }
            }
            OutlinedButton(onClick = onPickFallback) { Text(if (g.fallbackKey == null) "設定" else "変更") }
            if (g.fallbackKey != null) {
                Spacer(Modifier.width(6.dp))
                OutlinedButton(onClick = { replace(g.copy(fallbackKey = null)) }) { Text("外す") }
            }
        }
    }

    if (EditorTabs.usesLabelField(g.style)) {
        Head("表示名 (空欄で「${base?.shortName ?: ""}」)")
        var labelText by remember(g.id, g.pidKey) { mutableStateOf(d.label.orEmpty()) }
        OutlinedTextField(
            value = labelText,
            onValueChange = { labelText = it; update { x -> x.copy(label = it.ifBlank { null }) } },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        SwitchLine(
            "表示名を表示",
            if (com.obdmeter.core.DeviceItems.isMisfireLog(g.pidKey)) "OFF にするとランプの上の表示名と、タップで出す一覧のタイトルを消します" else null,
            d.showName,
        ) { v -> update { it.copy(showName = v) } }
    }

    if (EditorTabs.usesRange(g.style)) {
        Head(if (g.style == GaugeStyle.CHART) "先頭の項目の範囲 (空欄で既定値)" else "目盛りの範囲 (空欄で既定値)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("最小", d.min, base?.min, g.id to g.pidKey, Modifier.weight(1f)) { v -> update { it.copy(min = v) } }
            NumberField("最大", d.max, base?.max, g.id to g.pidKey, Modifier.weight(1f)) { v -> update { it.copy(max = v) } }
        }
    }

    Head("小数点以下の桁数")
    Row {
        listOf<Int?>(null, 0, 1, 2, 3).forEach { n ->
            FilterChip(d.decimals == n, { update { it.copy(decimals = n) } }, { Text(n?.toString() ?: "既定") },
                Modifier.padding(end = 4.dp))
        }
    }

    if (EditorTabs.usesWarn(g.style)) {
        SwitchLine("既定の警告値を使う",
            listOfNotNull(base?.warnAbove?.let { "上限 ${fmt(it)}" }, base?.warnBelow?.let { "下限 ${fmt(it)}" })
                .joinToString(" / ").ifEmpty { "警告なし" },
            d.useDefaultWarn) { v -> update { it.copy(useDefaultWarn = v) } }
        if (!d.useDefaultWarn) {
            Hint(if (g.style == GaugeStyle.LAMP) "条件が空欄のランプは、値がこの範囲を超えると点灯します (空欄 = 警告なし)"
                else "値がこの範囲を超えると針・数値が赤くなります (空欄 = 警告なし)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField("下限", d.warnBelow, null, g.id to g.pidKey, Modifier.weight(1f)) { v -> update { it.copy(warnBelow = v) } }
                NumberField("上限", d.warnAbove, null, g.id to g.pidKey, Modifier.weight(1f)) { v -> update { it.copy(warnAbove = v) } }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// タブ: 配置 (全形式共通)
// ---------------------------------------------------------------------------

@Composable
private fun PlaceTab(
    g: GaugeConfig,
    replace: (GaugeConfig) -> Unit,
    onCopy: () -> Unit,
    onMoveZ: (Int) -> Unit,
    onDelete: () -> Unit,
) {
    Head("位置と大きさ")
    Text("位置 (${g.x}, ${g.y})  大きさ ${g.w} × ${g.h} (ページ全体 ${Layout.COLS} × ${Layout.ROWS}、1 マス = ${Layout.SCALE})",
        color = GaugeColors.SubText, fontSize = 12.sp)
    Hint("ページの外にはみ出して置けます (はみ出した部分は表示されません)。右や下にはみ出して大きさ変更のつまみが見えないときは、ここで調整してください。")
    fun place(x: Int, y: Int, w: Int, h: Int) {
        val (cx, cy, cw, ch) = Layout.clampPlacement(x, y, w, h)
        replace(g.copy(x = cx, y = cy, w = cw, h = ch))
    }
    fun IntRange.f() = first.toFloat()..last.toFloat()
    SliderLine("横の位置", g.x.toFloat(), Layout.xRange(g.w).f(), "%.0f") { v -> place(v.roundToInt(), g.y, g.w, g.h) }
    SliderLine("縦の位置", g.y.toFloat(), Layout.yRange(g.h).f(), "%.0f") { v -> place(g.x, v.roundToInt(), g.w, g.h) }
    SliderLine("幅", g.w.toFloat(), Layout.widthRange.f(), "%.0f") { v -> place(g.x, g.y, v.roundToInt(), g.h) }
    SliderLine("高さ", g.h.toFloat(), Layout.heightRange.f(), "%.0f") { v -> place(g.x, g.y, g.w, v.roundToInt()) }

    Head("グループ")
    if (g.layoutGroup != null) {
        Hint("このメーターはグループに入っています。ダッシュボードではグループごと移動・大きさ変更・コピーされます (ここでの位置・大きさの変更とコピーは、このメーターだけ)。")
        OutlinedButton(onClick = { replace(g.copy(layoutGroup = null)) }) { Text("グループから外す") }
    } else {
        Hint("グループには入っていません。ダッシュボードの編集中に下の「グループ」から、複数のメーターをまとめられます。")
    }

    Head("フロート表示")
    SwitchLine("フロート表示する", "OFF にすると、このメーターはダッシュボードだけに表示し、フロート表示には出しません",
        g.floatShow) { replace(g.copy(floatShow = it)) }
    if (g.floatShow) {
        Hint(
            "同じページで同じフロート表示のグループにしたメーターは、1 つのウィンドウにまとめて、" +
                "ダッシュボードと同じ並びで表示します。「なし」のメーターは 1 つずつ表示します。"
        )
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            FilterChip(g.floatGroup == null, { replace(g.copy(floatGroup = null)) }, { Text("なし") }, Modifier.padding(end = 6.dp))
            (1..GaugeConfig.FLOAT_GROUPS).forEach { n ->
                FilterChip(g.floatGroup == n, { replace(g.copy(floatGroup = n)) }, { Text(GaugeConfig.groupLabel(n)) },
                    Modifier.padding(end = 6.dp))
            }
        }
    }

    Head("重なりの順番")
    Hint("メーターが重なっているときに、どちらを手前に描くかです。ダッシュボードの編集中は、メーター右上の ▲ (最前面) ▼ (最背面) でも変えられます。")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { onMoveZ(Int.MAX_VALUE) }) { Text("最前面へ") }
        OutlinedButton(onClick = { onMoveZ(1) }) { Text("1 つ手前へ") }
        OutlinedButton(onClick = { onMoveZ(-1) }) { Text("1 つ奥へ") }
        OutlinedButton(onClick = { onMoveZ(Int.MIN_VALUE) }) { Text("最背面へ") }
    }

    Head("操作")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
        OutlinedButton(onClick = onCopy) { Text(if (g.layoutGroup != null) "このメーターだけコピー" else "コピー") }
        OutlinedButton(onClick = onDelete) { Text("削除", color = GaugeColors.Warn) }
    }
}

// ---------------------------------------------------------------------------
// タブ: 目盛り・針 (アナログ)
// ---------------------------------------------------------------------------

/** 目盛りの可変間隔: 主目盛りの区間ごとに幅の比率を決める (プレビューで主目盛りを指で動かしても変えられる) */
@Composable
private fun ScaleWarpSection(d: GaugeDesign, def: com.obdmeter.core.PidDef, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    val w = com.obdmeter.ui.gauges.ScaleWarp
    val bounds = w.bounds(def.min, def.max, d.majorDivisions)
    if (bounds.size < 3) return
    fun preset(pr: com.obdmeter.ui.gauges.ScaleWarp.Preset) = w.fromWeights(def.min, def.max, bounds,
        (0 until bounds.size - 1).map { i -> pr.weight((((bounds[i] + bounds[i + 1]) / 2 - def.min) / (def.max - def.min)).toFloat()) })
    Head("目盛りの間隔")
    SwitchLine("可変間隔にする", "よく使う範囲を広く、あまり使わない範囲を狭くします (針・弧・レッドゾーンも合わせて動きます)", d.scaleWarp != null) { on ->
        update { it.copy(scaleWarp = if (on) preset(com.obdmeter.ui.gauges.ScaleWarp.Preset.MIDDLE) else null) }
    }
    if (d.scaleWarp == null) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (pr in com.obdmeter.ui.gauges.ScaleWarp.Preset.entries) {
            OutlinedButton(onClick = { update { it.copy(scaleWarp = preset(pr)) } }) { Text(pr.label, fontSize = 13.sp) }
        }
    }
    Hint("プレビューのメーターの主目盛りを指でつまんで左右に動かしても変えられます。区間の幅は等間隔のときを 1 とした比率です。")
    val sc = com.obdmeter.ui.gauges.TickScale.of(def.min, def.max, d.majorDivisions)
    val weights = w.weights(def.min, def.max, bounds, d.scaleWarp)
    val n = bounds.size - 1
    // 全部の区間の幅をカンマ区切りで手入力。入力したとおりの文字は、その結果が変わらない間は残す
    var typed by remember { mutableStateOf<Pair<List<com.obdmeter.data.ScalePoint>?, String>?>(null) }
    var text by remember(d.scaleWarp, d.majorDivisions, def.min, def.max) {
        mutableStateOf(typed?.takeIf { it.first == d.scaleWarp }?.second ?: w.formatWeights(weights))
    }
    val parsed = w.parseWeights(text, n)
    fun apply() {
        val p = parsed ?: return
        val pts = w.fromWeights(def.min, def.max, bounds, p) ?: emptyList()
        typed = pts to text
        update { it.copy(scaleWarp = pts) }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("全区間の幅 (カンマ区切りで $n 個)") },
            isError = parsed == null,
            supportingText = {
                Text(
                    if (parsed == null) "数を $n 個 (0 より大きい値) カンマで区切って入れてください" else
                        (0 until n).joinToString("  ") { "${sc.label(bounds[it])}〜${sc.label(bounds[it + 1])}" },
                    fontSize = 11.sp,
                )
            },
            singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { apply() }),
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(onClick = { apply() }, enabled = parsed != null) { Text("反映") }
    }
    Hint("例: 0.6, 0.8, 2, 2, 1.2, 1, 0.6, 0.5 (左から最小値側の区間。合計は自動でメーター全体に割り振ります)")
    for (i in 0 until bounds.size - 1) {
        SliderLine("${sc.label(bounds[i])}〜${sc.label(bounds[i + 1])}${sc.unitSuffix} の幅", weights[i], 0.2f..4f, "%.2f") { v ->
            update {
                val cur = w.weights(def.min, def.max, bounds, it.scaleWarp).toMutableList()
                cur[i] = snap(v * 100f, 5f) / 100f
                it.copy(scaleWarp = w.fromWeights(def.min, def.max, bounds, cur) ?: emptyList())
            }
        }
    }
}

@Composable
private fun ScaleTab(g: GaugeConfig, def: com.obdmeter.core.PidDef?, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    val d = g.design
    if (g.style == GaugeStyle.ANALOG) ClockSection(g, update)
    Head("シンプルな扇形")
    Hint("針・目盛りを消して、端の丸い太い弧と中央の大きな数値だけのシンプルなメーターにします (あとから個別に調整できます)。")
    OutlinedButton(onClick = {
        update {
            it.copy(
                startAngle = -135f, endAngle = 135f, showNeedle = false, showTicks = false, showLabels = false,
                ring = RingStyle.NONE, showTrack = true, showValueArc = true, arcWidth = 2.2f, tickRadius = 1f,
                arcRoundCap = true, arcTipDot = true, trackColor = 0xFF2A2F37L, color = it.color ?: 0xFF2F9BFFL,
                valuePosition = 0.05f, valueOffsetX = 0f, valueSize = 2.2f,
                nameOffsetX = 0f, nameOffsetY = 0.51f, unitOffsetX = 0f, unitOffsetY = 0f,
                showName = true, showUnit = true,
            )
        }
    }) { Text("シンプルな扇形にする") }

    AngleSection(d, update, analog = true)

    Head("目盛り")
    SwitchLine("目盛りの線を表示", null, d.showTicks) { v -> update { it.copy(showTicks = v) } }
    SwitchLine("主目盛りの数を自動で決める", null, d.majorDivisions == null) { auto ->
        update { it.copy(majorDivisions = if (auto) null else 8) }
    }
    d.majorDivisions?.let { n ->
        SliderLine("主目盛りの区間数", n.toFloat(), 1f..20f, "%.0f") { v -> update { it.copy(majorDivisions = v.roundToInt()) } }
    }
    SliderLine("小目盛り (主目盛りの間)", d.minorDivisions.toFloat(), 0f..9f, "%.0f") { v ->
        update { it.copy(minorDivisions = v.roundToInt()) }
    }
    if (g.style == GaugeStyle.ANALOG && !d.clockMode && def != null) ScaleWarpSection(d, def, update)
    SwitchLine(
        "目盛りの外側に線を引く",
        "最小から最大まで、目盛りの外端に沿って線を引きます (色は目盛りと同じ)",
        d.scaleOutline,
    ) { v -> update { it.copy(scaleOutline = v) } }
    SliderLine("主目盛りの長さ", d.majorTickLength * 100, 20f..300f, "%.0f%%") { v ->
        update { it.copy(majorTickLength = snap(v, 5f) / 100f) }
    }
    if (d.minorDivisions > 0) {
        SliderLine("小目盛りの長さ", d.minorTickLength * 100, 20f..300f, "%.0f%%") { v ->
            update { it.copy(minorTickLength = snap(v, 5f) / 100f) }
        }
    }
    if (g.style == GaugeStyle.ANALOG) {
        SliderLine("主目盛りの太さ", d.majorTickWidth * 100, 10f..400f, "%.0f%%") { v -> update { it.copy(majorTickWidth = snap(v, 5f) / 100f) } }
        if (d.minorDivisions > 0) {
            SliderLine("小目盛りの太さ", d.minorTickWidth * 100, 10f..400f, "%.0f%%") { v -> update { it.copy(minorTickWidth = snap(v, 5f) / 100f) } }
        }
    }
    SliderLine("数字と目盛りの距離", d.labelGap * 1000, -50f..150f, "%+.0f") { v ->
        update { it.copy(labelGap = snap(v, 5f) / 1000f) }
    }
    Hint("数字と目盛りの距離は 0 が標準です。+ で数字が中心寄りに離れ、- で目盛りに近づきます。")
    if (g.style == GaugeStyle.ANALOG) {
        Text("数字の置き方", fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            for ((key, label) in listOf("RADIAL" to "目盛りの内側", "RIGHT" to "目盛りの右")) {
                FilterChip(d.labelAnchor == key, { update { it.copy(labelAnchor = key) } }, { Text(label) }, Modifier.padding(end = 6.dp))
            }
        }
        Hint("「目盛りの右」は、主目盛りの内側の端のすぐ右に数字を左寄せで置きます (追加メーターによくある並べ方)。")
        SliderLine("数字を出す間隔 (主目盛り何本おき)", d.labelEvery.toFloat(), 1f..6f, "%.0f 本") { v ->
            update { it.copy(labelEvery = v.roundToInt().coerceIn(1, 6)) }
        }
        SliderLine("数字の横位置 (右が +)", d.labelOffsetX * 100, -30f..30f, "%.0f") { v -> update { it.copy(labelOffsetX = snap(v, 0.5f) / 100f) } }
        SliderLine("数字の縦位置 (下が +)", d.labelOffsetY * 100, -30f..30f, "%.0f") { v -> update { it.copy(labelOffsetY = snap(v, 0.5f) / 100f) } }
        SwitchLine("単位を最大値の数字の右に出す", "数値の下ではなく、目盛りの最大値の数字のすぐ右に小さく出します (例: 「150°C」)。単位の表示がオンのときに使います", d.unitAtLastLabel) { v ->
            update { it.copy(unitAtLastLabel = v) }
        }
    }
    if (d.minorDivisions > 0) {
        SwitchLine(
            "中間の目盛りを長くする",
            "主目盛りと主目盛りの真ん中 (例: 1000 と 2000 の間の 1500) の小目盛りを長めの線で描きます。小目盛りの数が奇数 (1・3・5・7・9) のときに使えます",
            d.midTick,
        ) { v -> update { it.copy(midTick = v, minorDivisions = if (v && it.minorDivisions % 2 == 0) it.minorDivisions + 1 else it.minorDivisions) } }
        if (d.midTick) {
            if (d.minorDivisions % 2 == 0) Hint("小目盛りの数が偶数なので、真ん中の目盛りがありません。奇数にしてください。")
            SliderLine("中間の目盛りの長さ (主目盛り = 100%)", d.midTickLength * 100, 30f..100f, "%.0f%%") { v ->
                update { it.copy(midTickLength = snap(v, 5f) / 100f) }
            }
        }
    }
    SliderLine("目盛りの位置 (外周 = 100%)", d.tickRadius * 100, 40f..200f, "%.0f%%") { v ->
        update { it.copy(tickRadius = snap(v, 1f) / 100f) }
    }
    SliderLine("目盛りの縦横比 (真円 = 100%)", d.scaleRoundness * 100, 30f..150f, "%.0f%%") { v ->
        update { it.copy(scaleRoundness = snap(v, 1f) / 100f) }
    }
    Hint("100% より小さくすると横長、大きくすると縦長の楕円に目盛りを並べます。針の中心をずらしたときに、目盛りを文字盤に収めるのに使います。")
    val fitToast = rememberToast()
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = {
            val r = com.obdmeter.data.ScaleFit.fit(d)
            if (r == null) fitToast("針の中心が文字盤の端に寄りすぎていて、収められません")
            else update { it.copy(tickRadius = (r.first * 100).roundToInt() / 100f, scaleRoundness = (r.second * 100).roundToInt() / 100f) }
        }) { Text("見切れないように合わせる") }
        if (d.scaleRoundness != 1f) {
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { update { it.copy(scaleRoundness = 1f) } }) { Text("真円に戻す") }
        }
    }
    Hint("今の針の中心・開始〜終了角度で、目盛りが外周リングの内側に収まり、なるべく大きくなる「目盛りの位置」と「縦横比」を自動で設定します (数字は目盛りの内側に出ます)。")
    SwitchLine("目盛りの数字を表示", null, d.showLabels) { v -> update { it.copy(showLabels = v) } }
    SliderLine("目盛り・文字の発光 (0 = なし)", d.scaleGlow * 100, 0f..100f, "%.0f%%") { v -> update { it.copy(scaleGlow = snap(v, 5f) / 100f) } }
    Hint("目盛り・目盛りの数字・名前・単位を、それぞれの色で光らせます (数値の発光は「数値・名前・単位」の発光で設定します)。")
    if (d.showLabels) {
        SliderLine("数字の大きさ", d.labelSize * 100, 40f..250f, "%.0f%%") { v -> update { it.copy(labelSize = snap(v, 5f) / 100f) } }
    }
    ColorLine("目盛りの色", d.tickColor, GaugeColors.Tick) { c -> update { it.copy(tickColor = c) } }

    Head("弧")
    SwitchLine("下地の弧", null, d.showTrack) { v -> update { it.copy(showTrack = v) } }
    if (d.showTrack) ColorLine("下地の弧の色 (既定 = 灰色)", d.trackColor, GaugeColors.Track) { c -> update { it.copy(trackColor = c) } }
    SwitchLine("現在値の弧", null, d.showValueArc) { v -> update { it.copy(showValueArc = v) } }
    SliderLine("弧の太さ (0 = なし)", d.arcWidth * 100, 0f..300f, "%.0f%%") { v -> update { it.copy(arcWidth = snap(v, 5f) / 100f) } }
    SwitchLine("弧の端を丸くする", null, d.arcRoundCap) { v -> update { it.copy(arcRoundCap = v) } }
    SwitchLine("弧の先に丸い点を付ける", "ピーク値を表示しているときは、点がピーク値の印になります (三角の印の代わり)", d.arcTipDot) { v ->
        update { it.copy(arcTipDot = v) }
    }
    if (d.arcTipDot) {
        if (d.showPeak) Hint("ピーク値を表示しているので、点の色は「ピーク値の印の色」になります (「色・数値」タブ)")
        else ColorLine("点の色", d.arcTipColor, Color.White) { c -> update { it.copy(arcTipColor = c) } }
    }
    // デジパネ風 (バー表示と同じ設定)
    Row {
        FilterChip(d.barSegments == 0, { update { it.copy(barSegments = 0) } }, { Text("実線") }, Modifier.padding(end = 6.dp))
        FilterChip(d.barSegments > 0, { update { it.copy(barSegments = if (it.barSegments > 0) it.barSegments else 30) } }, { Text("破線 (デジパネ風)") })
    }
    if (d.barSegments > 0) {
        SliderLine("マスの数", d.barSegments.toFloat(), 3f..80f, "%.0f") { v -> update { it.copy(barSegments = v.roundToInt()) } }
        SliderLine("マスの間のすき間", d.barSegmentGap * 100, 5f..80f, "%.0f%%") { v -> update { it.copy(barSegmentGap = snap(v, 1f) / 100f) } }
    }
    SwitchLine("範囲で色分けする", "通常の色 → 中間の色 → レッドゾーンの色 の順に、弧を位置ごとに塗り分けます", d.barZoneColors) { v ->
        update { it.copy(barZoneColors = v) }
    }
    if (d.barZoneColors) {
        ColorLine("中間の色", d.barMidColor, Color(0xFFFFC107)) { c -> update { it.copy(barMidColor = c) } }
        if (def != null && def.max > def.min) {
            val from = (d.barMidFrom ?: (def.min + (def.max - def.min) * 0.7)).toFloat()
            SliderLine("中間の色にする値", from, def.min.toFloat()..def.max.toFloat(), "%.0f") { v ->
                update { it.copy(barMidFrom = v.toDouble()) }
            }
        }
        Hint("レッドゾーンの範囲と色は下の「レッドゾーン」の設定を使います。")
    }
    SliderLine("現在値の弧の発光 (0 = なし)", d.arcGlow * 100, 0f..200f, "%.0f%%") { v -> update { it.copy(arcGlow = snap(v, 5f) / 100f) } }
    if (d.barSegments > 0 && d.trackColor == null) Hint("下地の弧の色が既定のときは、色分けか発光を使うと各マスの色をうっすら、それ以外は灰色で描きます。")

    RedZoneSection(g, update)

    Head("針 (ポインター)")
    SwitchLine("針を表示", null, d.showNeedle) { v -> update { it.copy(showNeedle = v) } }
    if (d.showNeedle) {
        SwitchLine(
            "針をメーターと同じ重なり順に描く",
            "OFF (既定) は、針をほかのメーター (中に重ねて置いたものも) より手前に描きます。ON にすると、メーター本体と同じ重なり順になります",
            d.needleSameZ,
        ) { v -> update { it.copy(needleSameZ = v) } }
        if (!d.clockMode) NeedleImageSection(d, update)
        ColorLine("針の色", d.needleColor, GaugeColors.Text) { c -> update { it.copy(needleColor = c) } }
        SliderLine("針の長さ", d.needleLength * 100, 30f..130f, "%.0f%%") { v -> update { it.copy(needleLength = snap(v, 5f) / 100f) } }
        SliderLine("針の太さ", d.needleWidth * 100, 20f..400f, "%.0f%%") { v -> update { it.copy(needleWidth = snap(v, 5f) / 100f) } }
        SliderLine("針の根元の位置 (中心から。0 = 中心)", d.needleStart * 100, 0f..90f, "%.0f%%") { v -> update { it.copy(needleStart = snap(v, 1f) / 100f) } }
        if (d.needleStart > 0f) Hint("中心を空けて、目盛りまでの ${(d.needleStart * 100).toInt()}% の位置から外側だけに針を描きます (反対側の尾は描きません)。ノブを消すときは「ノブの大きさ」を 0 にします。")
        else SliderLine("反対側の尾の長さ", d.needleTail * 100, 0f..60f, "%.0f%%") { v -> update { it.copy(needleTail = snap(v, 1f) / 100f) } }
        SliderLine("針の発光 (0 = なし)", d.needleGlow * 100, 0f..100f, "%.0f%%") { v -> update { it.copy(needleGlow = snap(v, 5f) / 100f) } }

        Head("針の中心の位置")
        Hint(
            "針の回転の中心を、メーターの中心からずらします (目盛り・弧も一緒に動きます)。" +
                "端に寄せて開始・終了角度を 90° くらいにし、目盛りの位置を大きくすると、旧車の追加メーターのような扇形の目盛りになります。"
        )
        SliderLine("横 (右が +)", d.pivotX * 100, -50f..50f, "%.0f%%") { v -> update { it.copy(pivotX = snap(v, 1f) / 100f) } }
        SliderLine("縦 (下が +)", d.pivotY * 100, -50f..50f, "%.0f%%") { v -> update { it.copy(pivotY = snap(v, 1f) / 100f) } }
        if (d.pivotX != 0f || d.pivotY != 0f) {
            TextButton(onClick = { update { it.copy(pivotX = 0f, pivotY = 0f) } }) { Text("中心に戻す") }
        }

        Head("中心のノブ")
        ColorLine("ノブの色 (既定 = 針と同じ)", d.knobColor, d.needleColor?.let { Color(it) } ?: GaugeColors.Text) { c ->
            update { it.copy(knobColor = c) }
        }
        SliderLine("ノブの大きさ (0 = なし)", d.knobSize * 100, 0f..400f, "%.0f%%") { v -> update { it.copy(knobSize = snap(v, 5f) / 100f) } }
    }
}

/** 開始・終了角度 (アナログ・弧のバー)。[analog] なら回る向き (反時計回り) と下側の扇形のプリセットも出す */
@Composable
private fun AngleSection(d: GaugeDesign, update: ((GaugeDesign) -> GaugeDesign) -> Unit, analog: Boolean = false) {
    Head("開始・終了角度 (12 時 = 0°、時計回り)")
    data class P(val name: String, val start: Float, val end: Float, val ccw: Boolean = false)
    val presets = listOf(
        P("標準 240°", -120f, 120f),
        P("270°", -135f, 135f),
        P("300°", -150f, 150f),
        P("半円 180°", -90f, 90f),
        P("右上 90°", 0f, 90f),
        P("全周 360°", -180f, 180f),
    ) + if (analog) listOf(
        // 下側の扇形を左から右へ (反時計回りに進む)
        P("下 半円 180° 左→右", -90f, 90f, true),
        P("下 240° 左→右", -60f, 60f, true),
        P("下 90° 左→右", -135f, 135f, true),
    ) else emptyList()
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        presets.forEach { p ->
            val ccw = analog && d.counterClockwise
            FilterChip(d.startAngle == p.start && d.endAngle == p.end && ccw == p.ccw,
                { update { it.copy(startAngle = p.start, endAngle = p.end, counterClockwise = p.ccw) } }, { Text(p.name) },
                Modifier.padding(end = 6.dp))
        }
    }
    SliderLine("開始角度", d.startAngle, -180f..180f, "%.0f°") { v -> update { it.copy(startAngle = snap(v, 5f)) } }
    SliderLine("終了角度", d.endAngle, -180f..180f, "%.0f°") { v -> update { it.copy(endAngle = snap(v, 5f)) } }
    if (analog) {
        SwitchLine("反時計回りに進む",
            "ON にすると、開始角度から終了角度へ反時計回りに目盛りを振ります (下側の扇形で、左から右へ針が動くようにするときなど)",
            d.counterClockwise) { v -> update { it.copy(counterClockwise = v) } }
    }
}

/** レッドゾーン (アナログ・バー) */
@Composable
private fun RedZoneSection(g: GaugeConfig, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    val d = g.design
    Head("レッドゾーン")
    SwitchLine("レッドゾーンを表示", null, d.showRedZone) { v -> update { it.copy(showRedZone = v) } }
    if (d.showRedZone) {
        Hint("空欄なら警告値 (上限〜最大、または最小〜下限) を使います")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("開始", d.redZoneFrom, null, g.id to g.pidKey, Modifier.weight(1f)) { v -> update { it.copy(redZoneFrom = v) } }
            NumberField("終了", d.redZoneTo, null, g.id to g.pidKey, Modifier.weight(1f)) { v -> update { it.copy(redZoneTo = v) } }
        }
        ColorLine("レッドゾーンの色", d.redZoneColor, GaugeColors.WarnZone, extra = listOf("濃い赤" to 0xFFD32F2F)) { c ->
            update { it.copy(redZoneColor = c) }
        }
    }
}

// ---------------------------------------------------------------------------
// タブ: バーの形 (バー)
// ---------------------------------------------------------------------------

@Composable
private fun BarTab(g: GaugeConfig, def: com.obdmeter.core.PidDef?, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    val d = g.design
    Head("デジパネ風")
    Hint("昔のソアラや 86 のデジタルメーターのような、弧を描いて伸びる蛍光管風のバーにします (あとから個別に調整できます)。")
    OutlinedButton(onClick = {
        update {
            it.copy(
                barArc = true, startAngle = -100f, endAngle = 70f, barSegments = 32, barSegmentGap = 0.35f,
                barTaper = 0.65f, arcWidth = 1.2f, showTrack = true, showValueArc = true,
                barZoneColors = true, color = 0xFF39FF7AL, barMidColor = 0xFFFFC21AL,
                barMidFrom = def?.let { d0 -> d0.min + (d0.max - d0.min) * 0.7 },
                redZoneColor = 0xFFFF3B30L, barOffColor = null,
                glow = 0.6f, ghostDigits = true, ghostAlpha = 0.12f,
                valueColor = 0xFF5CFFB0L, faceColor = it.faceColor ?: 0xFF050805L,
            )
        }
    }) { Text("デジパネ風にする") }

    Head("バーの形")
    Row {
        FilterChip(!d.barArc, { update { it.copy(barArc = false) } }, { Text("直線") }, Modifier.padding(end = 6.dp))
        FilterChip(d.barArc, { update { it.copy(barArc = true) } }, { Text("弧") })
    }
    if (d.barArc) {
        Hint("枠いっぱいに収まる大きさで描きます。")
        AngleSection(d, update)
    } else {
        Head("バーの角度 (時計回り)")
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            listOf(
                "横 (左→右)" to 0f, "縦 (下→上)" to -90f, "縦 (上→下)" to 90f,
                "斜め ↗" to -45f, "斜め ↘" to 45f, "横 (右→左)" to 180f,
            ).forEach { (name, a) ->
                FilterChip(d.barAngle == a, { update { it.copy(barAngle = a) } }, { Text(name) }, Modifier.padding(end = 6.dp))
            }
        }
        SliderLine("角度", d.barAngle, -180f..180f, "%.0f°") { v -> update { it.copy(barAngle = snap(v, 5f)) } }
        Hint("0° 以外はメーターの中央を軸に回し、枠に収まる長さで描きます。")
    }

    Head("バーの線")
    Row {
        FilterChip(d.barSegments == 0, { update { it.copy(barSegments = 0) } }, { Text("実線") }, Modifier.padding(end = 6.dp))
        FilterChip(d.barSegments > 0, { update { it.copy(barSegments = if (it.barSegments > 0) it.barSegments else 20) } },
            { Text("破線") })
    }
    if (d.barSegments > 0) {
        SliderLine("マスの数", d.barSegments.toFloat(), 3f..60f, "%.0f") { v -> update { it.copy(barSegments = v.roundToInt()) } }
        SliderLine("マスの間のすき間", d.barSegmentGap * 100, 5f..80f, "%.0f%%") { v -> update { it.copy(barSegmentGap = snap(v, 1f) / 100f) } }
    }
    SliderLine("バーの太さ", d.arcWidth * 100, 0f..300f, "%.0f%%") { v -> update { it.copy(arcWidth = snap(v, 5f) / 100f) } }
    SliderLine("先細り", d.barTaper * 100, 0f..100f, "%.0f%%") { v -> update { it.copy(barTaper = snap(v, 5f) / 100f) } }
    Hint("始まりを細く、終わりに向かって太くします (デジパネのタコメーター風)。")
    SwitchLine("下地 (値の無い部分) を表示", null, d.showTrack) { v -> update { it.copy(showTrack = v) } }
    SwitchLine("現在値のバーを表示", null, d.showValueArc) { v -> update { it.copy(showValueArc = v) } }

    Head("マスの色")
    ColorLine("通常の色 (= メーターの色)", d.color, GaugeColors.Accent) { c -> update { it.copy(color = c) } }
    SwitchLine("範囲で色分けする", "通常の色 → 中間の色 → レッドゾーンの色 の順に、位置ごとに塗り分けます", d.barZoneColors) { v ->
        update { it.copy(barZoneColors = v) }
    }
    if (d.barZoneColors) {
        ColorLine("中間の色", d.barMidColor, Color(0xFFFFC107)) { c -> update { it.copy(barMidColor = c) } }
        if (def != null && def.max > def.min) {
            val from = (d.barMidFrom ?: (def.min + (def.max - def.min) * 0.7)).toFloat()
            SliderLine("中間の色にする値", from, def.min.toFloat()..def.max.toFloat(), "%.0f") { v ->
                update { it.copy(barMidFrom = v.toDouble()) }
            }
        }
        SwitchLine("変わり目の数値を表示", "中間の色・レッドゾーンが始まる値を、バーの上 (弧なら外側) に表示します", d.barZoneLabels) { v ->
            update { it.copy(barZoneLabels = v) }
        }
        Hint("レッドゾーンの範囲と色は下の「レッドゾーン」の設定を使います。")
    }
    ColorLine("消えているマス・背景の色 (既定 = 自動)", d.barOffColor, GaugeColors.Track) { c -> update { it.copy(barOffColor = c) } }
    Hint("自動のときは、色分けか発光を使うと各マスの色をうっすら、それ以外は灰色で描きます。")
    ColorLine("目盛りの色", d.tickColor, GaugeColors.Tick) { c -> update { it.copy(tickColor = c) } }

    RedZoneSection(g, update)
}

// ---------------------------------------------------------------------------
// タブ: 色・数値 (アナログ・バー・デジタル)
// ---------------------------------------------------------------------------

@Composable
private fun LookTab(g: GaugeConfig, update: ((GaugeDesign) -> GaugeDesign) -> Unit, onPickFont: (String) -> Unit) {
    val d = g.design
    FontSection(d, onPickFont)
    if (g.style == GaugeStyle.ANALOG) {
        ColorLine("メーターの色 (現在値の弧)", d.color, GaugeColors.Accent) { c -> update { it.copy(color = c) } }
    }
    GlowSection(g, update)
    FaceSection(d, update, analog = g.style == GaugeStyle.ANALOG)
    if (g.style == GaugeStyle.ANALOG) ValueBgSection(d, update)
    if (EditorTabs.usesRing(g.style)) RingSection(d, update)
    if (g.style == GaugeStyle.ANALOG) RecessGlassSection(d, update)
    if (g.style == GaugeStyle.ANALOG) TapPopSection(d, update)
    if (g.style == GaugeStyle.BAR || g.style == GaugeStyle.DIGITAL) RecessRectSection(d, update)

    Head("値の動き")
    SliderLine("なめらかさ", d.smoothing * 100, 0f..100f, "%.0f%%") { v -> update { it.copy(smoothing = snap(v, 5f) / 100f) } }
    Hint("小さくするほど値の変化にすぐ追従し (反応が速い)、大きくするほど針や数値がなめらかに動きます (少し遅れます)。50% が従来の動きです。")

    PeakSection(g, update)
    ValueNameUnitSection(g, update)
    ValueTextSection(g, update)
    CardSwitch(d, update, g.style)
}

@Composable
private fun FontSection(d: GaugeDesign, onPickFont: (String) -> Unit) {
    val lib = LocalFontLibrary.current
    Head("フォント")
    Hint("取り込んだフォントは、ほかのメーターでもそのまま選べます")
    FontLine("数値", d.valueFont?.let { lib[it]?.name ?: "(削除されたフォント)" } ?: "既定 (等幅)") { onPickFont("value") }
    FontLine("文字 (名前・単位・目盛りの数字)", d.labelFont?.let { lib[it]?.name ?: "(削除されたフォント)" } ?: "既定") { onPickFont("label") }
}

/** 蛍光管風 (発光・消えている 7 セグ) */
@Composable
private fun GlowSection(g: GaugeConfig, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    val d = g.design
    Head("蛍光管風")
    SliderLine("発光 (にじみ)", d.glow * 100, 0f..100f, "%.0f%%") { v -> update { it.copy(glow = snap(v, 5f) / 100f) } }
    if (EditorTabs.usesGhost(g.style)) {
        SwitchLine("消えている 7 セグを薄く表示", "数値の後ろに「888」をうっすら出します (7 セグ風のフォントと合わせて使います)", d.ghostDigits) { v ->
            update { it.copy(ghostDigits = v) }
        }
        if (d.ghostDigits) {
            SliderLine("薄さ", d.ghostAlpha * 100, 3f..60f, "%.0f%%") { v -> update { it.copy(ghostAlpha = snap(v, 1f) / 100f) } }
        }
    }
}

/** メーターの背景色 */
@Composable
private fun FaceSection(d: GaugeDesign, update: ((GaugeDesign) -> GaugeDesign) -> Unit, analog: Boolean = false) {
    ColorLine("メーターの背景色 (既定 = なし)", d.faceColor, Color.Transparent) { c -> update { it.copy(faceColor = c) } }
    if (d.faceColor != null) {
        SliderLine("背景色の大きさ", d.faceScale * 100, 20f..150f, "%.0f%%") { v -> update { it.copy(faceScale = snap(v, 1f) / 100f) } }
        if (analog) SliderLine("センター穴の大きさ (0 = なし)", d.faceHole * 100, 0f..95f, "%.0f%%") { v -> update { it.copy(faceHole = snap(v, 1f) / 100f) } }
        if (d.backgroundImage != null) {
            Hint("背景色は背景画像の下に塗ります。画像の透過した部分から見えるので、大きさを画像の内側に合わせてください。")
        }
        PanelSection(d, update)
    }
}

/** アナログ: 数値の後ろの背景 (デジタルメーターのような表示窓) */
@Composable
private fun ValueBgSection(d: GaugeDesign, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    Head("数値の背景")
    ColorLine("数値の背景色 (既定 = なし)", d.valueBg.color, Color.Transparent) { c -> update { it.copy(valueBg = it.valueBg.copy(color = c)) } }
    if (d.valueBg.color == null) {
        Hint("色を選ぶと、数値の後ろにデジタルメーターのような表示窓を描きます。")
        return
    }
    SliderLine("背景の幅 (メーターの直径に対して)", d.valueBg.w * 100, 5f..150f, "%.0f%%") { v -> update { it.copy(valueBg = it.valueBg.copy(w = snap(v, 1f) / 100f)) } }
    SliderLine("背景の高さ", d.valueBg.h * 100, 3f..150f, "%.0f%%") { v -> update { it.copy(valueBg = it.valueBg.copy(h = snap(v, 1f) / 100f)) } }
    SliderLine("横の位置 (0 = 数値の真ん中)", d.valueBg.x * 100, -50f..50f, "%.0f%%") { v -> update { it.copy(valueBg = it.valueBg.copy(x = snap(v, 1f) / 100f)) } }
    SliderLine("縦の位置 (0 = 数値の真ん中)", d.valueBg.y * 100, -50f..50f, "%.0f%%") { v -> update { it.copy(valueBg = it.valueBg.copy(y = snap(v, 1f) / 100f)) } }
    SliderLine("角の丸み (短い辺に対して)", d.valueBg.corner * 100, 0f..50f, "%.0f%%") { v -> update { it.copy(valueBg = it.valueBg.copy(corner = snap(v, 1f) / 100f)) } }
    Text("背景の立体感", fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        com.obdmeter.data.PanelStyle.entries.forEach { p ->
            FilterChip(d.valueBg.panelStyle == p, { update { it.copy(valueBg = it.valueBg.copy(panelStyle = p)) } }, { Text(p.label) }, Modifier.padding(end = 6.dp))
        }
    }
    if (d.valueBg.panelStyle != com.obdmeter.data.PanelStyle.FLAT) {
        SliderLine("立体感の強さ", d.valueBg.panelDepth * 100, 0f..100f, "%.0f%%") { v -> update { it.copy(valueBg = it.valueBg.copy(panelDepth = snap(v, 5f) / 100f)) } }
    }
    SwitchLine("ガラスの映り込み", "上半分をうっすら明るくして、表示部にガラスがはまっているように見せます", d.valueBg.gloss) { v ->
        update { it.copy(valueBg = it.valueBg.copy(gloss = v)) }
    }
    SliderLine("背景からのくぼみ (0 = なし)", d.valueBg.recess * 100, 0f..100f, "%.0f%%") { v ->
        update { it.copy(valueBg = it.valueBg.copy(recess = snap(v, 5f) / 100f)) }
    }
    Hint("立体感・ガラス・くぼみは、デジタルメーターの背景色と同じ描き方です。発光の ON / OFF で色を分けているときは、背景色も分けて設定できます。")
}

/** 背景色の立体感 (埋め込み・浮き出し・ガラスの映り込み) */
@Composable
private fun PanelSection(d: GaugeDesign, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    Text("背景の立体感", fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        com.obdmeter.data.PanelStyle.entries.forEach { p ->
            FilterChip(d.panelStyle == p, { update { it.copy(panelStyle = p) } }, { Text(p.label) }, Modifier.padding(end = 6.dp))
        }
    }
    if (d.panelStyle != com.obdmeter.data.PanelStyle.FLAT) {
        SliderLine("立体感の強さ", d.panelDepth * 100, 0f..100f, "%.0f%%") { v -> update { it.copy(panelDepth = snap(v, 5f) / 100f) } }
    }
    SwitchLine("ガラスの映り込み", "上半分をうっすら明るくして、表示部にガラスがはまっているように見せます", d.panelGloss) { v ->
        update { it.copy(panelGloss = v) }
    }
    Hint("「埋め込み」は計器の液晶窓のように、上の縁から内側へ短い影を落とし、ふちを細く暗くして、表示部が文字盤の奥に沈んでいるように見せます。")
}

/** アナログ: タップで今の値と最大値を大きく出す */
@Composable
private fun TapPopSection(d: GaugeDesign, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    Head("タップで大きく出す")
    SwitchLine("タップしたら今の値と最大値を大きく出す", "最大値を更新したときと同じく、メーターいっぱいに出します。最大値は「ピーク値」の最大値の印がオンのときに出ます。最大値の更新で大きく出すときは、そちらを優先します", d.tapPop) { v ->
        update { it.copy(tapPop = v) }
    }
    if (d.tapPop) {
        ColorLine("文字の色 (既定 = 数値の色)", d.tapPopColor, d.valueColor?.let { Color(it) } ?: GaugeColors.Text) { c -> update { it.copy(tapPopColor = c) } }
        ColorLine("背景の色 (既定 = 黒)", d.tapPopBgColor, Color.Black) { c -> update { it.copy(tapPopBgColor = c) } }
        SliderLine("背景の濃さ (0 = 透明)", d.tapPopBgAlpha * 100, 0f..100f, "%.0f%%") { v -> update { it.copy(tapPopBgAlpha = snap(v, 5f) / 100f) } }
        SliderLine("出す時間", d.tapPopSec, 1f..15f, "%.1f 秒") { v -> update { it.copy(tapPopSec = snap(v, 0.5f)) } }
        SwitchLine("ページを表示したときにも出す", "タップしたときに加えて、ページを切り替えてこのページを表示したとき・アプリを開いて最初に表示したときにも出します", d.tapPopOnShow) { v ->
            update { it.copy(tapPopOnShow = v) }
        }
    }
}

/** バー・デジタル・地図: 背景からのくぼみ (角の丸い四角の穴) */
@Composable
private fun RecessRectSection(d: GaugeDesign, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    Head("くぼみ")
    SliderLine("背景からのくぼみ (0 = なし)", d.recessDepth * 100, 0f..100f, "%.0f%%") { v ->
        update { it.copy(recessDepth = snap(v, 5f) / 100f) }
    }
    if (d.recessDepth > 0f) {
        SliderLine("くぼみの角の丸み (短い辺に対して)", d.recessCorner * 100, 0f..50f, "%.0f%%") { v ->
            update { it.copy(recessCorner = snap(v, 1f) / 100f) }
        }
    }
    Hint("枠の縁に黒い斜面と影を付け、左下の縁を細く明るくして、背景の四角い穴に沈んでいるように見せます (アナログのくぼみと同じ光の向き)。")
}

/** アナログ: 背景からのくぼみとガラスの反射 */
@Composable
private fun RecessGlassSection(d: GaugeDesign, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    Head("くぼみ・ガラス")
    SliderLine("背景からのくぼみ (0 = なし)", d.recessDepth * 100, 0f..100f, "%.0f%%") { v ->
        update { it.copy(recessDepth = snap(v, 5f) / 100f) }
    }
    Hint("メーターの縁から内側へ影を落とし、下の縁を細く明るくして、メーターが背景の穴に沈んでいるように見せます。")
    SliderLine("ガラスの反射 (0 = なし)", d.glassStrength * 100, 0f..100f, "%.0f%%") { v ->
        update { it.copy(glassStrength = snap(v, 5f) / 100f) }
    }
    if (d.glassStrength > 0f) {
        SliderLine("光の来る向き (12 時 = 0°)", d.glassAngle, -180f..180f, "%.0f°") { v ->
            update { it.copy(glassAngle = snap(v, 5f)) }
        }
        val ringFrac = 1f - com.obdmeter.data.ScaleFit.ringWidth(d) * 2f
        SliderLine("ガラスの大きさ (外周 = 100%)", (d.glassSize ?: ringFrac) * 100, 30f..100f, "%.0f%%") { v ->
            update { it.copy(glassSize = snap(v, 1f) / 100f) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { update { it.copy(glassSize = 1f) } }) { Text("リングの上まで覆う") }
            if (d.glassSize != null) TextButton(onClick = { update { it.copy(glassSize = null) } }) { Text("リングの内側に戻す") }
        }
        Hint("光の来る側の縁に沿った映り込みと、斜めに横切るうっすらした帯を、針より手前に描きます。100% にすると外周リングの上までガラスで覆います。")
    }
}

@Composable
private fun RingSection(d: GaugeDesign, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    Head("外周リング")
    Row {
        RingStyle.entries.forEach { r ->
            FilterChip(d.ring == r, { update { it.copy(ring = r) } }, { Text(r.label) }, Modifier.padding(end = 6.dp))
        }
    }
    if (d.ring != RingStyle.NONE) {
        ColorLine("リングの色", d.ringColor, if (d.ring == RingStyle.BEZEL) GaugeColors.Bezel else GaugeColors.Ring) { c -> update { it.copy(ringColor = c) } }
        SliderLine("リングの太さ", d.ringThickness * 100, 30f..300f, "%.0f%%") { v ->
            update { it.copy(ringThickness = snap(v, 5f) / 100f) }
        }
        if (d.ring == RingStyle.METAL || d.ring == RingStyle.BOLD || d.ring == RingStyle.BEZEL) {
            SliderLine("立体感 (陰影の強さ)", d.ringDepth * 100, 0f..100f, "%.0f%%") { v ->
                update { it.copy(ringDepth = snap(v, 5f) / 100f) }
            }
        }
        if (d.ring == RingStyle.METAL) {
            SliderLine("内側の段の幅 (凹んだ部分)", d.ringInner * 100, 0f..80f, "%.0f%%") { v ->
                update { it.copy(ringInner = snap(v, 5f) / 100f) }
            }
        }
    }
}

/** 大きく出す最大値の最低値 (空欄 = 指定なし) */
@Composable
private fun PeakPopMinField(value: Double?, onChange: (Double?) -> Unit) {
    fun fmt(v: Double?) = v?.let { if (it == kotlin.math.floor(it)) it.toLong().toString() else it.toString() } ?: ""
    var text by remember { mutableStateOf(fmt(value)) }
    // ほかから変わったとき (発光 ON / OFF の切り替えなど) だけ入れ直す (入力中の "3." などは崩さない)
    if (text.trim().toDoubleOrNull() != value && !(text.isBlank() && value == null)) {
        val t = text.trim()
        if (!(t.isNotEmpty() && t.toDoubleOrNull() == null)) text = fmt(value)
    }
    val parsed = text.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull()
    val bad = text.isNotBlank() && parsed == null
    OutlinedTextField(
        value = text,
        onValueChange = { t ->
            text = t
            val v = t.trim()
            if (v.isEmpty()) onChange(null) else v.toDoubleOrNull()?.let(onChange)
        },
        label = { Text("大きく出す最低値 (空欄 = 指定なし)") },
        isError = bad,
        supportingText = { Text(if (bad) "数を入れてください" else "最大値がこの値以上のときだけ大きく出します (項目の値・単位で)", fontSize = 11.sp) },
        singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}

@Composable
private fun PeakSection(g: GaugeConfig, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    val d = g.design
    Head("ピーク値 (最大値)")
    SwitchLine(if (g.style == GaugeStyle.DIGITAL) "最大値を表示する" else "最大値の位置に印を付ける",
        "ダッシュボードでメーターを長押しするとリセットします", d.showPeak) { v ->
        update { it.copy(showPeak = v) }
    }
    if (d.showPeak) {
        SwitchLine(
            "エンジン停止中は最大値を記録しない",
            "回転数が 400 rpm 未満の間 (イグニッション ON だけのときなど) は最大値を更新しません。そのために回転数も読みます",
            d.peakEngineRunningOnly,
        ) { v -> update { it.copy(peakEngineRunningOnly = v) } }
        SwitchLine(
            "ページを切り替えても最大値を維持",
            "OFF: ページを切り替えると最大値はリセットされます。ON: 別のページに行って戻っても最大値を覚えています。" +
                "同じ項目でこの設定を ON にしたメーターどうしは、ページが違っても同じ最大値を使います (どれかを長押しすると全部リセット。アプリを終了すると消えます)",
            d.peakKeep,
        ) { v -> update { it.copy(peakKeep = v) } }
        if (g.style != GaugeStyle.DIGITAL) {
            SwitchLine("最大値の位置に印を描く", null, d.peakMarkShow) { v -> update { it.copy(peakMarkShow = v) } }
            if (g.style == GaugeStyle.ANALOG || g.style == GaugeStyle.POLY) {
                SwitchLine("最大値の位置に針を残す (最大値針)", "針と同じ形で、本当の針のすぐ奥に描きます", d.peakNeedle) { v -> update { it.copy(peakNeedle = v) } }
                if (d.peakNeedle) {
                    val dflt = (d.peakColor?.let { Color(it) } ?: GaugeColors.Peak).copy(alpha = 0.55f)
                    ColorLine("最大値針の色 (既定 = 印の色を半透明に)", d.peakNeedleColor, dflt) { c -> update { it.copy(peakNeedleColor = c) } }
                    SliderLine("最大値針の長さ (針に対して)", d.peakNeedleLength * 100, 10f..150f, "%.0f%%") { v -> update { it.copy(peakNeedleLength = snap(v, 5f) / 100f) } }
                    SliderLine("最大値針の太さ (針に対して)", d.peakNeedleWidth * 100, 10f..500f, "%.0f%%") { v -> update { it.copy(peakNeedleWidth = snap(v, 5f) / 100f) } }
                }
            }
            if (d.peakMarkShow || d.peakNeedle) {
                SliderLine("印・針を描く時間 (0 = ずっと)", d.peakHoldSec, 0f..60f, "%.0f 秒") { v -> update { it.copy(peakHoldSec = snap(v, 1f)) } }
                Hint("時間を決めると、最大値を更新してからその時間が過ぎたら、印・針をゆっくり今の針の位置へ戻して最大値をリセットします。その間に最大値を超えたら、そこから数え直します")
            }
            SwitchLine("最大値を数字でも表示", null, d.showPeakValue) { v -> update { it.copy(showPeakValue = v) } }
            ColorLine("印の色", d.peakColor, GaugeColors.Peak) { c -> update { it.copy(peakColor = c) } }
            if (g.style == GaugeStyle.BAR) {
                SliderLine("印の太さ", d.peakMarkWidth * 100, 20f..600f, "%.0f%%") { v -> update { it.copy(peakMarkWidth = snap(v, 5f) / 100f) } }
                SliderLine("印の長さ", d.peakMarkLength * 100, 20f..600f, "%.0f%%") { v -> update { it.copy(peakMarkLength = snap(v, 5f) / 100f) } }
            }
        }
        if (d.showPeakValue || g.style == GaugeStyle.DIGITAL) {
            val default = d.peakColor?.let { Color(it) } ?: GaugeColors.Peak
            ColorLine(if (g.style == GaugeStyle.DIGITAL) "最大値の文字の色" else "最大値の文字の色 (既定 = 印の色)", d.peakTextColor, default) { c ->
                update { it.copy(peakTextColor = c) }
            }
            SliderLine("最大値の文字の大きさ", d.peakTextSize * 100, 30f..400f, "%.0f%%") { v -> update { it.copy(peakTextSize = snap(v, 5f) / 100f) } }
            SliderLine("最大値の文字の横位置 (右が +)", d.peakTextX * 100, -100f..100f, "%.0f") { v -> update { it.copy(peakTextX = snap(v, 1f) / 100f) } }
            SliderLine("最大値の文字の縦位置 (下が +)", d.peakTextY * 100, -100f..100f, "%.0f") { v -> update { it.copy(peakTextY = snap(v, 1f) / 100f) } }
        }
        if (d.showPeak) {
            Text("最大値を更新したら大きく出す", fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                for ((key, label) in listOf("OFF" to "出さない", "CARD" to "メーターいっぱい", "SCREEN" to "画面いっぱい")) {
                    FilterChip(d.peakPop == key, { update { it.copy(peakPop = key) } }, { Text(label) }, Modifier.padding(end = 6.dp))
                }
            }
            if (d.peakPop != "OFF") {
                SwitchLine("上がっている間も出す", "最大値を更新している間も出し続け (数字も今の最大値に変わります)、更新が止まってから下の時間で消します", d.peakPopLive) { v ->
                    update { it.copy(peakPopLive = v) }
                }
                PeakPopMinField(d.peakPopMin) { v -> update { it.copy(peakPopMin = v) } }
                val popDefault = d.peakTextColor?.let { Color(it) } ?: d.peakColor?.let { Color(it) } ?: GaugeColors.Peak
                ColorLine("大きく出す文字の色 (既定 = 最大値の文字の色)", d.peakPopColor, popDefault) { c -> update { it.copy(peakPopColor = c) } }
                ColorLine("大きく出すときの背景の色 (既定 = 黒)", d.peakPopBgColor, Color.Black) { c -> update { it.copy(peakPopBgColor = c) } }
                SliderLine("背景の濃さ (0 = 透明)", d.peakPopBgAlpha * 100, 0f..100f, "%.0f%%") { v -> update { it.copy(peakPopBgAlpha = snap(v, 5f) / 100f) } }
                SliderLine(if (d.peakPopLive) "更新が止まってから消すまで" else "大きく出す時間", d.peakPopSec, 1f..15f, "%.1f 秒") { v -> update { it.copy(peakPopSec = snap(v, 0.5f)) } }
                Hint(if (d.peakPopLive) "最大値を超えたらすぐ出します"
                    else "最大値を更新し、更新が止まってから (1 秒後) 出します。上がっている間は出しません。目盛りの幅の 3% 未満の更新では出しません")
            }
        }
    }
}

/** 数値・名前・単位 (アナログ・バー・デジタル・ランプ) */
@Composable
private fun ValueNameUnitSection(g: GaugeConfig, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    val d = g.design
    val positions = g.style != GaugeStyle.LAMP
    Head("数値")
    SwitchLine("数値を表示", null, d.showValue) { v -> update { it.copy(showValue = v) } }
    if (g.style == GaugeStyle.LAMP) {
        val inside = d.lampValueInside ?: com.obdmeter.core.DeviceItems.isMisfireLog(g.pidKey)
        SwitchLine("数値をランプの中に表示", "玉の中に数値だけを出します (単位は出しません)", inside) { v -> update { it.copy(lampValueInside = v) } }
        if (inside && d.showValue) {
            SwitchLine("消えている 7 セグを薄く表示", "数値の後ろに「88」をうっすら出します (デジタルと同じ。7 セグ風のフォントと合わせて使います)", d.ghostDigits) { v ->
                update { it.copy(ghostDigits = v) }
            }
            if (d.ghostDigits) {
                SliderLine("薄さ", d.ghostAlpha * 100, 3f..60f, "%.0f%%") { v -> update { it.copy(ghostAlpha = snap(v, 1f) / 100f) } }
            }
        }
    }
    if (d.showValue) {
        ColorLine("数値の色", d.valueColor, GaugeColors.Text) { c -> update { it.copy(valueColor = c) } }
        // デジタルは数字だけの表示に使うので、大きくできるように
        SliderLine("数値の大きさ", d.valueSize * 100, 30f..(if (g.style == GaugeStyle.DIGITAL) 500f else 300f), "%.0f%%") { v -> update { it.copy(valueSize = snap(v, 5f) / 100f) } }
        if (positions) {
            SliderLine("数値の縦位置 (中心 = 0、下が +)", d.valuePosition * 100, -90f..90f, "%.0f") { v ->
                update { it.copy(valuePosition = snap(v, 1f) / 100f) }
            }
            SliderLine("数値の横位置 (中心 = 0、右が +)", d.valueOffsetX * 100, -90f..90f, "%.0f") { v ->
                update { it.copy(valueOffsetX = snap(v, 1f) / 100f) }
            }
        }
    }
    Head("名前・単位")
    ColorLine("文字の色 (名前・単位・目盛りの数字の既定)", d.labelColor, GaugeColors.SubText) { c -> update { it.copy(labelColor = c) } }
    val labelDefault = d.labelColor?.let { Color(it) } ?: GaugeColors.SubText
    SwitchLine("名前を表示", null, d.showName) { v -> update { it.copy(showName = v) } }
    if (d.showName) {
        ColorLine("名前の色 (既定 = 文字の色)", d.nameColor, labelDefault) { c -> update { it.copy(nameColor = c) } }
        SliderLine("名前の大きさ", d.tableNameSize * 100, 30f..300f, "%.0f%%") { v -> update { it.copy(tableNameSize = snap(v, 5f) / 100f) } }
        SliderLine("名前の横位置 (右が +)", d.nameOffsetX * 100, -60f..60f, "%.0f") { v ->
            update { it.copy(nameOffsetX = snap(v, 1f) / 100f) }
        }
        SliderLine("名前の縦位置 (下が +)", d.nameOffsetY * 100, -60f..60f, "%.0f") { v ->
            update { it.copy(nameOffsetY = snap(v, 1f) / 100f) }
        }
    }
    SwitchLine("単位を表示", null, d.showUnit) { v -> update { it.copy(showUnit = v) } }
    if (d.showUnit && positions) {
        ColorLine("単位の色 (既定 = 文字の色)", d.unitColor, labelDefault) { c -> update { it.copy(unitColor = c) } }
        SliderLine("単位の大きさ", d.tableUnitSize * 100, 30f..300f, "%.0f%%") { v -> update { it.copy(tableUnitSize = snap(v, 5f) / 100f) } }
        SliderLine("単位の横位置 (右が +)", d.unitOffsetX * 100, -60f..60f, "%.0f") { v ->
            update { it.copy(unitOffsetX = snap(v, 1f) / 100f) }
        }
        SliderLine("単位の縦位置 (下が +)", d.unitOffsetY * 100, -60f..60f, "%.0f") { v ->
            update { it.copy(unitOffsetY = snap(v, 1f) / 100f) }
        }
        Hint("単位の位置は数値の位置からのずれです (数値を動かすと一緒に動きます)")
    }
}

@Composable
private fun CardSwitch(d: GaugeDesign, update: ((GaugeDesign) -> GaugeDesign) -> Unit, style: GaugeStyle? = null) {
    Head("カード")
    SwitchLine("四角いカードの背景を表示", "丸い背景画像を使うときや、背景を透かしたいときは OFF にします", d.showCard) { v ->
        update { it.copy(showCard = v) }
    }
    Head("影")
    if (style == GaugeStyle.ANALOG) {
        SwitchLine("針に影を付ける", "針とノブが文字盤から少し浮いているように、右下に影を落とします", d.needleShadow) { v ->
            update { it.copy(needleShadow = v) }
        }
    }
    val shapeNote = when {
        style == GaugeStyle.ANALOG -> "カードを出していなければ、丸い文字盤 (背景色・リング・画像があるとき) の形に付けます"
        style == GaugeStyle.BAR || style == GaugeStyle.DIGITAL || style == GaugeStyle.LAMP -> "カードを出していなければ、背景色の形に付けます"
        else -> "カードを出しているときに、カードの形に付けます"
    }
    SwitchLine("メーター自体に影を付ける", shapeNote, d.objectShadow) { v -> update { it.copy(objectShadow = v) } }
    if (d.needleShadow || d.objectShadow) {
        SliderLine("影の濃さ", d.shadowStrength * 100, 0f..150f, "%.0f%%") { v -> update { it.copy(shadowStrength = snap(v, 5f) / 100f) } }
    }
}

// ---------------------------------------------------------------------------
// タブ: 点灯条件・色 (ランプ)
// ---------------------------------------------------------------------------

@Composable
private fun LampTab(g: GaugeConfig, update: ((GaugeDesign) -> GaugeDesign) -> Unit, onPickFont: (String) -> Unit) {
    val d = g.design
    LampSettings(g, update)
    FontSection(d, onPickFont)
    FaceSection(d, update)
    RingSection(d, update)
    ValueNameUnitSection(g, update)
    ValueTextSection(g, update)
    CardSwitch(d, update, g.style)
    Head("背景画像")
    ImageTab(g, update)
}

// ---------------------------------------------------------------------------
// タブ: ボタン
// ---------------------------------------------------------------------------

@Composable
private fun ButtonTab(
    g: GaugeConfig,
    update: ((GaugeDesign) -> GaugeDesign) -> Unit,
    replace: (GaugeConfig) -> Unit,
    onPickFont: (String) -> Unit,
) {
    val d = g.design
    Head("表示形式")
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        GaugeStyle.entries.forEach { s ->
            FilterChip(g.style == s, {
                // 折れ線メーターは形が四角くないので、はじめはカードの背景を消して透かす
                replace(if (s == GaugeStyle.POLY && g.style != GaugeStyle.POLY) g.copy(style = s, design = g.design.copy(showCard = false)) else g.copy(style = s))
            }, { Text(s.label) }, Modifier.padding(end = 6.dp))
        }
    }
    Head("押したときの動作")
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        com.obdmeter.data.ButtonAction.entries.forEach { a ->
            FilterChip(d.buttonAction == a, { update { it.copy(buttonAction = a) } }, { Text(a.label) }, Modifier.padding(end = 6.dp))
        }
    }
    Hint(
        when (d.buttonAction) {
            com.obdmeter.data.ButtonAction.RESET_PEAKS ->
                "ダッシュボードでタップすると、全ページのメーターの最大値 (ページ切り替えで維持しているものも) をリセットします (押した直後に少し点灯します)。"
            com.obdmeter.data.ButtonAction.TOGGLE_GLOW ->
                "ダッシュボードでタップするたびに、このページのメーターの発光 (数値・目盛り・文字・針) を OFF / ON します。" +
                    "各メーターの発光の設定値はそのまま残り、ON に戻すと元の光り方に戻ります。発光している間はボタンが点灯します。"
        }
    )
    if (d.buttonAction == com.obdmeter.data.ButtonAction.TOGGLE_GLOW) {
        Head("前景色 (このページのメーター全部)")
        Hint("発光 ON / OFF のそれぞれで、下で選んだ部分の色をまとめて変えます。「既定」は各メーターの色のままです (各メーターの色の設定は残ります)。")
        ColorLine("発光 ON のときの前景色", d.glowOnColor, GaugeColors.Text) { c -> update { it.copy(glowOnColor = c) } }
        ColorLine("発光 OFF のときの前景色", d.glowOffColor, GaugeColors.Text) { c -> update { it.copy(glowOffColor = c) } }
        Text("前景色を変える部分", fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
        val parts = com.obdmeter.data.ColorPart.normalize(d.colorParts)
        fun toggle(p: com.obdmeter.data.ColorPart) = update {
            val cur = com.obdmeter.data.ColorPart.normalize(it.colorParts)
            val next = if (p in cur) cur - p else cur + p
            it.copy(colorParts = com.obdmeter.data.ColorPart.SELECTABLE.filter { e -> e in next })
        }
        val (values, others) = com.obdmeter.data.ColorPart.SELECTABLE.partition { it in com.obdmeter.data.ColorPart.VALUES }
        listOf(others, values).forEach { group ->
            group.chunked(4).forEach { row ->
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    row.forEach { p ->
                        val on = p in parts
                        FilterChip(on, { toggle(p) }, { Text((if (on) "✓ " else "") + p.label) }, Modifier.padding(end = 6.dp))
                    }
                }
            }
        }
    }
    Head("ボタンの文字")
    SwitchLine("文字を表示", null, d.showName) { v -> update { it.copy(showName = v) } }
    if (d.showName) {
        OutlinedTextField(
            value = d.label.orEmpty(),
            onValueChange = { t -> update { it.copy(label = t) } },
            placeholder = { Text("リセット") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
    Head("色")
    ColorLine("押したとき (点灯) の色", d.lampOnColor, GaugeColors.Warn) { c -> update { it.copy(lampOnColor = c) } }
    ColorLine("ふだん (消灯) の色", d.lampOffColor, Color(0xFF2A2F36)) { c -> update { it.copy(lampOffColor = c) } }
    FontSection(d, onPickFont)
    FaceSection(d, update)
    RingSection(d, update)
    CardSwitch(d, update, g.style)
    Head("背景画像")
    ImageTab(g, update)
}

// ---------------------------------------------------------------------------
// タブ: 並べ方・文字 (値テーブル)
// ---------------------------------------------------------------------------

@Composable
private fun TableTab(g: GaugeConfig, update: ((GaugeDesign) -> GaugeDesign) -> Unit, onPickFont: (String) -> Unit) {
    val d = g.design
    TableLayoutSettings(g, update)
    TableGaugeSection(d, update)
    FontSection(d, onPickFont)
    Head("文字の色")
    ColorLine("値の色", d.valueColor, GaugeColors.Text) { c -> update { it.copy(valueColor = c) } }
    ColorLine("文字の色 (項目名・単位の既定)", d.labelColor, GaugeColors.SubText) { c -> update { it.copy(labelColor = c) } }
    val labelDefault = d.labelColor?.let { Color(it) } ?: GaugeColors.SubText
    if (d.showName) ColorLine("項目名の色 (既定 = 文字の色)", d.nameColor, labelDefault) { c -> update { it.copy(nameColor = c) } }
    if (d.showUnit) ColorLine("単位の色 (既定 = 文字の色)", d.unitColor, labelDefault) { c -> update { it.copy(unitColor = c) } }
    GlowSection(g, update)
    CardSwitch(d, update)
}

/** 値テーブル: 各行の小さなゲージ (バー・半円)。色・マス・色分け・発光はバーメーターと同じ設定 */
@Composable
private fun TableGaugeSection(d: GaugeDesign, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    Head("各行のゲージ")
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        for ((key, label) in listOf("NONE" to "なし", "BAR" to "バー", "ARC" to "弧 (値を囲む)")) {
            FilterChip(d.tableGauge == key, { update { it.copy(tableGauge = key) } }, { Text(label) }, Modifier.padding(end = 6.dp))
        }
    }
    if (d.tableGauge == "NONE") return
    if (d.tableGauge == "BAR") Row(Modifier.horizontalScroll(rememberScrollState())) {
        for ((key, label) in listOf("BELOW" to "値の下", "ABOVE" to "値の上")) {
            FilterChip(d.tableGaugePos == key, { update { it.copy(tableGaugePos = key) } }, { Text(label) }, Modifier.padding(end = 6.dp))
        }
    } else {
        SliderLine("開始角度 (0 = 真上、時計回り)", d.startAngle, -180f..180f, "%.0f°") { v -> update { it.copy(startAngle = snap(v, 5f)) } }
        SliderLine("終了角度", d.endAngle, -180f..180f, "%.0f°") { v -> update { it.copy(endAngle = snap(v, 5f)) } }
        Hint("値を真ん中に、アナログメーターと同じ角度の弧で囲みます。値の枠が横長のときは、高さに合わせた円になります (行の高さ・値の幅で調整してください)。")
    }
    SliderLine("ゲージの太さ", d.tableGaugeWidth * 100, 20f..400f, "%.0f%%") { v -> update { it.copy(tableGaugeWidth = snap(v, 5f) / 100f) } }
    ColorLine("ゲージの色", d.color, GaugeColors.Accent) { c -> update { it.copy(color = c) } }
    ColorLine("下地の色 (既定 = 灰色)", d.trackColor, GaugeColors.Track) { c -> update { it.copy(trackColor = c) } }
    Row {
        FilterChip(d.barSegments == 0, { update { it.copy(barSegments = 0) } }, { Text("実線") }, Modifier.padding(end = 6.dp))
        FilterChip(d.barSegments > 0, { update { it.copy(barSegments = if (it.barSegments > 0) it.barSegments else 20) } }, { Text("破線 (デジパネ風)") })
    }
    if (d.barSegments > 0) {
        SliderLine("マスの数", d.barSegments.toFloat(), 3f..80f, "%.0f") { v -> update { it.copy(barSegments = v.roundToInt()) } }
        SliderLine("マスの間のすき間", d.barSegmentGap * 100, 5f..80f, "%.0f%%") { v -> update { it.copy(barSegmentGap = snap(v, 1f) / 100f) } }
    }
    SwitchLine("範囲で色分けする", "通常の色 → 中間の色 → 警告の色 の順に、位置ごとに塗り分けます (警告の範囲は項目ごとの警告の値)", d.barZoneColors) { v ->
        update { it.copy(barZoneColors = v) }
    }
    if (d.barZoneColors) ColorLine("中間の色", d.barMidColor, Color(0xFFFFC107)) { c -> update { it.copy(barMidColor = c) } }
    SliderLine("ゲージの発光 (0 = なし)", d.arcGlow * 100, 0f..200f, "%.0f%%") { v -> update { it.copy(arcGlow = snap(v, 5f) / 100f) } }
    Hint("各項目の値の範囲 (最小〜最大) でゲージを描きます。警告の値を超えると警告の色になります。色・マス・色分け・発光はバーメーターと同じ描き方です。")
}

// ---------------------------------------------------------------------------
// タブ: 表示 (折れ線グラフ・変動監視)
// ---------------------------------------------------------------------------

@Composable
private fun ChartViewTab(g: GaugeConfig, update: ((GaugeDesign) -> GaugeDesign) -> Unit, onPickFont: (String) -> Unit) {
    val d = g.design
    Head("1 画面に表示する期間")
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        listOf(
            60 to "1分", 180 to "3分", 300 to "5分", 600 to "10分", 1800 to "30分", 3600 to "1時間", 10800 to "3時間", 21600 to "6時間", 43200 to "12時間",
            86400 to "1日", 259200 to "3日", 604800 to "1週間", 2592000 to "1か月",
        ).forEach { (sec, label) ->
            FilterChip(d.chartSpanSec == sec, { update { it.copy(chartSpanSec = sec) } }, { Text(label) },
                Modifier.padding(end = 6.dp))
        }
    }
    Hint("記録の全期間を表示できます。左右にドラッグでスクロール、2 本指で期間を拡大縮小、ダブルタップで現在の表示に戻ります。")
    SwitchLine("記録の無い時間を詰めて表示", "どの項目にも記録が無い時間 (エンジン停止中など) を飛ばして、切れ目に点線を出します",
        d.chartSkipGaps) { v -> update { it.copy(chartSkipGaps = v) } }

    Head("凡例 (項目名と現在値)")
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        com.obdmeter.data.LegendPosition.entries.forEach { p ->
            FilterChip(d.legendPosition == p, { update { it.copy(legendPosition = p) } }, { Text(p.label) },
                Modifier.padding(end = 6.dp))
        }
    }
    if (d.legendPosition != com.obdmeter.data.LegendPosition.HIDDEN) {
        if (!d.legendPosition.inside) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                com.obdmeter.data.LegendAlign.entries.forEach { a ->
                    FilterChip(d.legendAlign == a, { update { it.copy(legendAlign = a) } }, { Text(a.label) },
                        Modifier.padding(end = 6.dp))
                }
            }
        }
        SliderLine("大きさ", d.legendScale, 0.4f..3f, "×%.2f") { v -> update { it.copy(legendScale = snap(v, 0.05f)) } }
        if (d.legendPosition.inside) {
            SliderLine("背景の濃さ", d.legendBgAlpha, 0f..1f, "%.2f") { v -> update { it.copy(legendBgAlpha = snap(v, 0.05f)) } }
        }
        SwitchLine("単位を表示", null, d.showUnit) { v -> update { it.copy(showUnit = v) } }
        ColorLine("項目名の色", d.labelColor, GaugeColors.SubText) { c -> update { it.copy(labelColor = c) } }
        Hint("タップした時刻の日時と値もここに出ます。値は線の色で表示します。")
    }
    FontSection(d, onPickFont)
    GlowSection(g, update)
    CardSwitch(d, update)
}

@Composable
private fun MonitorViewTab(g: GaugeConfig, update: ((GaugeDesign) -> GaugeDesign) -> Unit, onPickFont: (String) -> Unit) {
    val d = g.design
    Head("最初に表示する期間")
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        com.obdmeter.data.Monitor.WINDOWS.forEach { (ms, label) ->
            FilterChip(com.obdmeter.data.Monitor.windowIndex(d.monitorWindowMs) == com.obdmeter.data.Monitor.windowIndex(ms),
                { update { it.copy(monitorWindowMs = ms) } }, { Text("直近$label") },
                Modifier.padding(end = 6.dp))
        }
    }
    Head("並べ順")
    Row {
        FilterChip(!d.monitorSortByTime, { update { it.copy(monitorSortByTime = false) } }, { Text("変動回数の多い順") }, Modifier.padding(end = 6.dp))
        FilterChip(d.monitorSortByTime, { update { it.copy(monitorSortByTime = true) } }, { Text("最後の変化が新しい順") })
    }
    Hint(
        "ダッシュボードでは、上の期間の欄をタップして期間を、その右の「回数順 / 新しい順」をタップして並べ順を切り替えられます (並べ順は覚えておき、次もその順で出します)。" +
            "現在の値は「最新の計測値 − 初回の計測値」です。" +
            "値は項目の取得周期 (設定画面) ごとに見て、このページを表示していないときも記録します。" +
            "記録はこのメーターを削除するまで残ります (表示形式を変えた場合も消えます)。" +
            "メーター右上の「書出」「読込」で記録を CSV で書き出し・読み込み、「リセット」で記録を消せます。"
    )

    Head("文字")
    ColorLine("回数・選んだ期間の色 (= メーターの色)", d.color, GaugeColors.Accent) { c -> update { it.copy(color = c) } }
    ColorLine("現在の値の色", d.valueColor, GaugeColors.Text) { c -> update { it.copy(valueColor = c) } }
    ColorLine("項目名の色", d.labelColor, GaugeColors.SubText) { c -> update { it.copy(labelColor = c) } }
    SliderLine("回数・値の大きさ", d.valueSize * 100, 30f..300f, "%.0f%%") { v -> update { it.copy(valueSize = snap(v, 5f) / 100f) } }
    SliderLine("項目名の大きさ", d.labelSize * 100, 40f..250f, "%.0f%%") { v -> update { it.copy(labelSize = snap(v, 5f) / 100f) } }
    SwitchLine("単位を表示", null, d.showUnit) { v -> update { it.copy(showUnit = v) } }
    FontSection(d, onPickFont)
    GlowSection(g, update)
    CardSwitch(d, update)
}

// ---------------------------------------------------------------------------
// タブ: 画像 (アナログ・バー・デジタル。ランプは「点灯条件・色」タブの中)
// ---------------------------------------------------------------------------

@Composable
private fun ImageTab(g: GaugeConfig, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    val d = g.design
    val toast = rememberToast()
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val latestUpdate by rememberUpdatedState(update)
    val analog = g.style == GaugeStyle.ANALOG
    val picture = g.style == GaugeStyle.IMAGE

    val picker = rememberImageImporter(onStart = { loading = true }) { r ->
            r
                .onSuccess { name ->
                    error = null
                    latestUpdate {
                        if (it.backgroundImage == null && analog) {
                            // 初めて画像を付けたときは、画像が映えるように枠や下地の弧を消し、目盛りを少し内側へ
                            it.copy(backgroundImage = name, showCard = false, ring = RingStyle.NONE,
                                showTrack = false, tickRadius = minOf(it.tickRadius, 0.85f))
                        } else {
                            it.copy(backgroundImage = name)
                        }
                    }
                }
                .onFailure { error = it.message ?: "画像を読み込めませんでした" }
            loading = false
    }

    Hint(
        if (picture) "画像を置くだけのオブジェクトです。大きさ・位置は「配置」タブやレイアウト編集で、下の設定で回転・反転・明るさなどを変えられます。透過 PNG も使えます。"
        else if (analog) "メーターの文字盤 (目盛りや数字のない画像) を背景に使えます。目盛り・数字・針は画像の上に描かれます。\n" +
            "透過 PNG も使えます。正方形に近い画像がおすすめです。"
        else "メーターの背景に画像を使えます。数値などは画像の上に描かれます。透過 PNG も使えます。"
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
        FilledTonalButton(
            enabled = !loading,
            onClick = {
                val ok = picker()
                if (!ok) toast("この端末では画像を選ぶ画面を開けません")
            },
        ) { Text(if (loading) "読み込み中…" else if (d.backgroundImage == null) "画像を選ぶ" else "画像を変更") }
        if (d.backgroundImage != null) {
            OutlinedButton(onClick = { update { it.copy(backgroundImage = null) } }) { Text("画像を外す") }
        }
    }
    error?.let { Text("⚠ $it", color = GaugeColors.Warn, fontSize = 13.sp) }

    if (d.backgroundImage != null) {
        if (picture) {
            Head("形")
            SwitchLine("縦横比を保つ", "OFF にすると、オブジェクトの枠いっぱいに伸ばします", d.imageKeepAspect) { v -> update { it.copy(imageKeepAspect = v) } }
            SliderLine("角度 (時計回り)", d.imageRotation, -180f..180f, "%.0f°") { v -> update { it.copy(imageRotation = snap(v, 1f)) } }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                fun turn(by: Float) = update { it.copy(imageRotation = ((it.imageRotation + by + 540f) % 360f) - 180f) }
                OutlinedButton(onClick = { turn(-90f) }) { Text("左に 90°") }
                OutlinedButton(onClick = { turn(90f) }) { Text("右に 90°") }
                if (d.imageRotation != 0f) TextButton(onClick = { update { it.copy(imageRotation = 0f) } }) { Text("0° に戻す") }
            }
            SwitchLine("左右反転", null, d.imageFlipH) { v -> update { it.copy(imageFlipH = v) } }
            SwitchLine("上下反転", null, d.imageFlipV) { v -> update { it.copy(imageFlipV = v) } }
            Head("影・埋め込み")
            SwitchLine("影を落とす", "画像の形 (透明な部分は除く) に合わせて、右下に影を落とします (浮いて見えます)", d.objectShadow) { v -> update { it.copy(objectShadow = v) } }
            SwitchLine("埋め込む", "画像の内側の縁に、左上から影を落とし、右下の縁をうっすら明るくします (パネルに埋め込んだように見えます)", d.imageInset) { v -> update { it.copy(imageInset = v) } }
            if (d.objectShadow || d.imageInset) {
                SliderLine("影の濃さ", d.shadowStrength * 100, 0f..150f, "%.0f%%") { v -> update { it.copy(shadowStrength = snap(v, 5f) / 100f) } }
                SliderLine("影の距離 (埋め込みの深さ)", d.imageShadowDistance * 100, 0f..30f, "%.0f") { v -> update { it.copy(imageShadowDistance = snap(v, 0.5f) / 100f) } }
                SliderLine("影のぼかし", d.imageShadowBlur * 100, 0f..20f, "%.0f") { v -> update { it.copy(imageShadowBlur = snap(v, 0.5f) / 100f) } }
            }
            Head("明るさ・大きさ")
        }
        SliderLine("画像の大きさ", d.imageScale * 100, if (picture) 10f..300f else 30f..200f, "%.0f%%") { v -> update { it.copy(imageScale = snap(v, 1f) / 100f) } }
        SliderLine("画像の明るさ (0 = そのまま)", d.imageBrightness * 100, -100f..100f, "%.0f%%") { v ->
            update { it.copy(imageBrightness = snap(v, 1f) / 100f) }
        }
        SliderLine("画像のコントラスト (100% = そのまま)", d.imageContrast * 100, 0f..200f, "%.0f%%") { v ->
            update { it.copy(imageContrast = snap(v, 1f) / 100f) }
        }
        if (d.imageBrightness != 0f || d.imageContrast != 1f) {
            TextButton(onClick = { update { it.copy(imageBrightness = 0f, imageContrast = 1f) } }) { Text("明るさ・コントラストを元に戻す") }
        }
        ColorLine("画像の着色 (既定 = 着色しない)", d.imageTint, Color.White) { c -> update { it.copy(imageTint = c) } }
        if (d.imageTint != null) {
            SliderLine("着色の強さ", d.imageTintStrength * 100, 0f..100f, "%.0f%%") { v -> update { it.copy(imageTintStrength = snap(v, 5f) / 100f) } }
            Hint("画像の明るさだけを残して、選んだ色に染めます (白い部分がその色、黒い部分は黒のまま)。強さを下げると元の色と混ざります。")
        }
        SliderLine("画像の発光 (0 = なし)", d.imageGlow * 100, 0f..100f, "%.0f%%") { v -> update { it.copy(imageGlow = snap(v, 5f) / 100f) } }
        if (d.imageGlow > 0f) {
            ColorLine("発光の色 (既定 = 着色の色、着色しなければ白)", d.imageGlowColor, d.imageTint?.let { Color(it) } ?: Color.White) { c -> update { it.copy(imageGlowColor = c) } }
            SliderLine("発光の広がり", d.imageGlowSize * 100, 0.5f..20f, "%.1f%%") { v -> update { it.copy(imageGlowSize = snap(v, 0.5f) / 100f) } }
            Hint("画像の形に沿って周りをぼんやり光らせます (透明な部分のある画像向け)。発光 ON / OFF で別々に決められます。")
        }
        SliderLine("画像の横位置 (右が +)", d.imageOffsetX * 100, -50f..50f, "%.0f%%") { v ->
            update { it.copy(imageOffsetX = snap(v, 1f) / 100f) }
        }
        SliderLine("画像の縦位置 (下が +)", d.imageOffsetY * 100, -50f..50f, "%.0f%%") { v ->
            update { it.copy(imageOffsetY = snap(v, 1f) / 100f) }
        }
        if (g.style != GaugeStyle.LAMP && !picture) {
            Head("画像に合わせる")
            if (analog) {
                Hint("目盛りが画像の枠と重なる場合は「目盛りの位置」を、数値を画像の表示窓に入れたい場合は「数値の縦位置・横位置」を調整してください。")
                SliderLine("目盛りの位置 (外周 = 100%)", d.tickRadius * 100, 40f..200f, "%.0f%%") { v ->
                    update { it.copy(tickRadius = snap(v, 1f) / 100f) }
                }
            }
            SliderLine("数値の縦位置 (中心 = 0、下が +)", d.valuePosition * 100, -90f..90f, "%.0f") { v ->
                update { it.copy(valuePosition = snap(v, 1f) / 100f) }
            }
            SliderLine("数値の横位置 (中心 = 0、右が +)", d.valueOffsetX * 100, -90f..90f, "%.0f") { v ->
                update { it.copy(valueOffsetX = snap(v, 1f) / 100f) }
            }
            SwitchLine("四角いカードの背景を表示", null, d.showCard) { v -> update { it.copy(showCard = v) } }
            if (g.style != GaugeStyle.DIGITAL) SwitchLine("下地の弧・バー", null, d.showTrack) { v -> update { it.copy(showTrack = v) } }
        }
    }
}

// ---------------------------------------------------------------------------
// 部品
// ---------------------------------------------------------------------------

private fun snap(v: Float, step: Float): Float = (v / step).roundToInt() * step

@Composable
private fun Head(text: String) {
    Text(text, color = GaugeColors.Accent, fontWeight = FontWeight.Bold, fontSize = 14.sp,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}

@Composable
private fun Hint(text: String) {
    Text(text, color = GaugeColors.SubText, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun SwitchLine(label: String, detail: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label)
            if (detail != null) Text(detail, color = GaugeColors.SubText, fontSize = 12.sp)
        }
        Switch(checked, onChange)
    }
}

@Composable
private fun SliderLine(label: String, value: Float, range: ClosedFloatingPointRange<Float>, format: String, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row {
            Text(label, modifier = Modifier.weight(1f), fontSize = 14.sp)
            Text(format.format(value), color = GaugeColors.SubText, fontSize = 13.sp)
        }
        Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range)
    }
}

/** 2 値ランプの設定 (点灯条件と色) */
/** 数値の代わりに出す文字 (例: ギアが 0 のとき N) */
@Composable
private fun ValueTextSection(g: GaugeConfig, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    val d = g.design
    if (g.style !in setOf(GaugeStyle.ANALOG, GaugeStyle.BAR, GaugeStyle.DIGITAL, GaugeStyle.LAMP)) return
    Head("数値の代わりに出す文字")
    Hint(
        "計測値を x として条件を書き、合ったときは数値の代わりに右の文字を出します (上から順に見て、最初に合ったもの)。" +
            "例: x == 0 → N (ギアのニュートラル) / x < 0 → R / x > 7 → -"
    )
    fun set(list: List<com.obdmeter.data.ValueText>) = update { it.copy(valueTexts = list) }
    d.valueTexts.forEachIndexed { i, v ->
        var cond by remember(g.id, i, v.condition) { mutableStateOf(v.condition) }
        val error = cond.takeIf { it.isNotBlank() }?.let { Condition.check(it) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            OutlinedTextField(
                value = cond,
                onValueChange = { t ->
                    cond = t
                    // 書き方が正しいときだけ反映する
                    if (t.isBlank() || Condition.check(t) == null) {
                        set(d.valueTexts.toMutableList().also { it[i] = it[i].copy(condition = t.trim()) })
                    }
                },
                label = { Text("条件") },
                placeholder = { Text("例: x == 0") },
                isError = error != null,
                supportingText = { if (error != null) Text(error) },
                singleLine = true,
                modifier = Modifier.weight(1.4f),
            )
            Text("→", Modifier.padding(horizontal = 6.dp, vertical = 18.dp))
            OutlinedTextField(
                value = v.text,
                onValueChange = { t -> set(d.valueTexts.toMutableList().also { it[i] = it[i].copy(text = t) }) },
                label = { Text("出す文字") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { set(d.valueTexts.toMutableList().also { it.removeAt(i) }) },
                modifier = Modifier.padding(top = 8.dp)) { Text("外す") }
        }
    }
    if (d.valueTexts.size < 10) {
        OutlinedButton(onClick = { set(d.valueTexts + com.obdmeter.data.ValueText("x == 0", "N")) }) { Text("追加") }
    }
}

@Composable
private fun LampSettings(g: GaugeConfig, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    val d = g.design
    if (com.obdmeter.core.DeviceItems.isMisfireLog(g.pidKey)) {
        Head("失火履歴")
        Hint(
            "失火カウンタ #1〜#6 を見て、増えた気筒と時刻 (日本時間) を残します。変化は接続ごとで、接続した後の最初の値を基準にし、" +
                "切断して再接続すると消えます。値はこの接続で増えた件数で、0 件は「--」。空欄の点灯条件では 1 件以上で点灯します。" +
                "ダッシュボードでランプをタップすると、気筒と時刻を新しい順に下の件数だけ出します。このページを表示していないときも見ています。"
        )
        SliderLine("タップで出す件数", d.misfireLogCount.toFloat(), 1f..com.obdmeter.data.MisfireLog.MAX_SHOWN.toFloat(), "%.0f 件") { v ->
            update { it.copy(misfireLogCount = kotlin.math.round(v).toInt().coerceIn(1, com.obdmeter.data.MisfireLog.MAX_SHOWN)) }
        }
        SwitchLine("検知したら画面の下にトーストで出す", "その時に検知した気筒・時刻だけを出します。このページを表示していないときも出します", d.misfireToast) { v ->
            update { it.copy(misfireToast = v) }
        }
        if (d.misfireToast) {
            SliderLine("トーストを出す時間", d.misfireToastSec, 1f..30f, "%.0f 秒") { v -> update { it.copy(misfireToastSec = snap(v, 1f)) } }
        }
    }
    Head("点灯条件")
    Hint(
        "計測値を x として条件を書きます。例: x >= 100 / x > 90 && x < 110 / x < 11.5 || x > 14.8 / abs(x) > 5。" +
            "空欄のときは警告値 (「項目」タブ) を超えたら点灯します。"
    )
    var text by remember(g.id) { mutableStateOf(d.lampCondition) }
    val error = text.takeIf { it.isNotBlank() }?.let { Condition.check(it) }
    OutlinedTextField(
        value = text,
        onValueChange = { t ->
            text = t
            // 書き方が正しいときだけ反映する (途中の入力でランプが消えないように)
            if (t.isBlank() || Condition.check(t) == null) update { it.copy(lampCondition = t.trim()) }
        },
        placeholder = { Text("例: x >= 100") },
        isError = error != null,
        supportingText = { if (error != null) Text(error) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    ColorLine("点灯時の色", d.lampOnColor, GaugeColors.Warn) { c -> update { it.copy(lampOnColor = c) } }
    ColorLine("消灯時の色", d.lampOffColor, Color(0xFF2A2F36)) { c -> update { it.copy(lampOffColor = c) } }
}

/** 値テーブルの並べ方・幅・値の背景 */
@Composable
private fun TableLayoutSettings(
    g: GaugeConfig,
    update: ((GaugeDesign) -> GaugeDesign) -> Unit,
) {
    val d = g.design
    val toast = rememberToast()
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    val latestUpdate by rememberUpdatedState(update)

    Head("並べ方")
    SliderLine("1 段の最大行数", d.tableMaxRows.toFloat(), 1f..15f, "%.0f 行") { v ->
        update { it.copy(tableMaxRows = v.roundToInt().coerceIn(1, 15)) }
    }
    SwitchLine("項目名を表示", "OFF にすると値と単位だけを並べます", d.showName) { v -> update { it.copy(showName = v) } }
    if (d.showName) {
        SwitchLine("項目名を値の枠の中に表示", "ON にすると項目名の欄をなくして、値の枠の中 (下で選んだ位置) に小さく表示します", d.tableNameInline) { v ->
            update { it.copy(tableNameInline = v) }
        }
        if (d.tableNameInline) {
            val opts = buildList {
                if (d.tableGauge == "ARC") { add("GAUGE_BELOW" to "ゲージの中 (値の下)"); add("GAUGE_ABOVE" to "ゲージの中 (値の上)") }
                addAll(listOf(
                    "TOP_START" to "左上", "TOP" to "上", "TOP_END" to "右上",
                    "START" to "左", "END" to "右",
                    "BOTTOM_START" to "左下", "BOTTOM" to "下", "BOTTOM_END" to "右下",
                ))
            }
            // 弧でなくなったときにゲージの中を選んでいたら左上として扱う (表示側と同じ)
            val cur = d.tableNamePos.takeIf { p -> opts.any { it.first == p } } ?: "TOP_START"
            Text("項目名の位置", Modifier.padding(top = 4.dp))
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                for ((key, label) in opts) FilterChip(cur == key, { update { it.copy(tableNamePos = key) } }, { Text(label) }, Modifier.padding(end = 6.dp))
            }
        }
        if (!d.tableNameInline) {
            SliderLine("項目名の幅", d.tableNameRatio * 100, 0f..70f, "%.0f%%") { v -> update { it.copy(tableNameRatio = snap(v, 1f) / 100f) } }
        }
        SliderLine("項目名の文字の大きさ", d.tableNameSize * 100, 30f..300f, "%.0f%%") { v -> update { it.copy(tableNameSize = snap(v, 5f) / 100f) } }
    }
    SwitchLine("単位を表示", "OFF にすると単位の欄をなくして、値の部分を広げます", d.showUnit) { v -> update { it.copy(showUnit = v) } }
    if (d.showUnit) {
        SwitchLine("単位を値に付ける", "ON にすると単位の欄をなくして、値のすぐ後ろに単位を表示します", d.tableUnitInline) { v ->
            update { it.copy(tableUnitInline = v) }
        }
        if (!d.tableUnitInline) {
            SliderLine("単位の幅", d.tableUnitRatio * 100, 0f..50f, "%.0f%%") { v -> update { it.copy(tableUnitRatio = snap(v, 1f) / 100f) } }
        }
        SliderLine("単位の文字の大きさ", d.tableUnitSize * 100, 30f..300f, "%.0f%%") { v -> update { it.copy(tableUnitSize = snap(v, 5f) / 100f) } }
    }
    SliderLine("値の文字の大きさ", d.valueSize * 100, 30f..300f, "%.0f%%") { v -> update { it.copy(valueSize = snap(v, 5f) / 100f) } }
    SliderLine("各行の下の余白", d.tableMarginBottom * 100, 0f..60f, "%.0f%%") { v -> update { it.copy(tableMarginBottom = snap(v, 1f) / 100f) } }
    SliderLine("各段の右の余白", d.tableMarginRight * 100, 0f..60f, "%.0f%%") { v -> update { it.copy(tableMarginRight = snap(v, 1f) / 100f) } }
    SliderLine("値と値の間 (上下)", d.tableRowGap, -60f..80f, "%.0f dp") { v -> update { it.copy(tableRowGap = snap(v, 1f)) } }
    if (d.tableMaxRows < g.chartAllKeys.size) {
        SliderLine("段と段の間 (左右)", d.tableColGap, -60f..120f, "%.0f dp") { v -> update { it.copy(tableColGap = snap(v, 1f)) } }
    }
    Hint(
        "「値と値の間」は行と行・段と段の間だけに空け、外側には空けません。0 で枠どうしがすき間なく並びます。" +
            "マイナスにすると、文字の上下の空きを重ねてさらに詰め、そのぶん文字が大きくなります。" +
            "「余白」は各行・各段の内側に空けます (文字も小さくなります)。"
    )
    Hint("項目名は右寄せ、単位は左寄せで表示します。残りの幅が値の部分です。")

    Head("値の部分の背景")
    ColorLine("背景色 (既定 = なし)", d.tableValueBg, Color.Transparent) { c -> update { it.copy(tableValueBg = c) } }
    if (d.tableValueBg != null || d.tableValueImage != null) PanelSection(d, update)
    val picker = rememberImageImporter(onStart = { loading = true }) { r ->
        r.onSuccess { name -> latestUpdate { it.copy(tableValueImage = name) } }
            .onFailure { toast(it.message ?: "画像を読み込めませんでした") }
        loading = false
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
        FilledTonalButton(enabled = !loading, onClick = {
            val ok = picker()
            if (!ok) toast("この端末では画像を選ぶ画面を開けません")
        }) { Text(if (loading) "読み込み中…" else if (d.tableValueImage == null) "背景画像を選ぶ" else "背景画像を変更") }
        if (d.tableValueImage != null) {
            OutlinedButton(onClick = { update { it.copy(tableValueImage = null) } }) { Text("画像を外す") }
        }
    }
    Hint("背景画像は値の部分いっぱいに伸ばして表示します (背景色の上に重ねます)。")
}

/** 針の画像: 画像の中心を軸に回す。大きさは縦横比のまま、中心を軸に変える */
@Composable
private fun NeedleImageSection(d: GaugeDesign, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    val toast = rememberToast()
    var loading by remember { mutableStateOf(false) }
    val latestUpdate by rememberUpdatedState(update)
    val picker = rememberImageImporter(onStart = { loading = true }) { r ->
        r.onSuccess { name -> latestUpdate { it.copy(needleImage = name) } }
            .onFailure { toast(it.message ?: "画像を読み込めませんでした") }
        loading = false
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
        FilledTonalButton(enabled = !loading, onClick = {
            if (!picker()) toast("この端末では画像を選ぶ画面を開けません")
        }) { Text(if (loading) "読み込み中…" else if (d.needleImage == null) "針の画像を選ぶ" else "針の画像を変更") }
        if (d.needleImage != null) {
            OutlinedButton(onClick = { update { it.copy(needleImage = null) } }) { Text("画像を外す") }
        }
    }
    if (d.needleImage != null) {
        Hint("「回転軸の位置」で、画像の中のどこを針の軸 (回転の中心) にするかを決めます (既定は画像の中心 50% / 50%)。")
        SliderLine("回転軸の位置 横 (左端 0% 〜 右端 100%)", d.needleImagePivotX * 100, 0f..100f, "%.1f%%") { v ->
            update { it.copy(needleImagePivotX = snap(v, 0.5f) / 100f) }
        }
        SliderLine("回転軸の位置 縦 (上端 0% 〜 下端 100%)", d.needleImagePivotY * 100, 0f..100f, "%.1f%%") { v ->
            update { it.copy(needleImagePivotY = snap(v, 0.5f) / 100f) }
        }
        SliderLine("針の画像の大きさ (メーターの直径に対して)", d.needleImageScale * 100, 5f..300f, "%.0f%%") { v ->
            update { it.copy(needleImageScale = snap(v, 1f) / 100f) }
        }
        SliderLine("画像の針の向き (真上 = 0°、時計回り)", d.needleImageAngle, -180f..180f, "%.0f°") { v ->
            update { it.copy(needleImageAngle = snap(v, 1f)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((label, a) in listOf("上向き" to 0f, "右向き" to 90f, "下向き" to 180f, "左向き" to -90f)) {
                OutlinedButton(onClick = { update { it.copy(needleImageAngle = a) } }) { Text(label, fontSize = 12.sp) }
            }
        }
        Hint("画像を使う間は、針の色・長さ・太さ・尾・根元の位置・発光・影は使いません (最大値の針は線のままです)。")
    }
}

/** 変動監視: 変動したときに前後の値を残す項目 */
@Composable
private fun CaptureItems(
    g: GaugeConfig,
    catalog: PidCatalog,
    update: ((GaugeDesign) -> GaugeDesign) -> Unit,
    onAdd: () -> Unit,
) {
    val keys = g.design.monitorCaptureKeys
    val n = com.obdmeter.data.MonitorCapture.COUNT
    Head("変動時に記録する項目")
    Hint(
        "選ぶと、監視の読み出しのたびにこれらの項目も読み、変動を検知したときの前 $n 回・後 $n 回の値を CSV に残します" +
            " (ファイル名: 項目-検知した日時-そのときの値.csv)。上の「ZIP」でまとめて保存、「リセット」で消えます。" +
            "選ばなければ今までどおりです。\n" +
            "[まとめ読み] は何項目でも 1 回で読めるので、ほかのメーターへの影響はほとんどありません。" +
            "[個別読み] は 1 項目ずつ読むため、多いとほかのメーターの更新が少し遅くなります。"
    )
    val kinds = keys.mapNotNull { catalog.get(it) }.groupingBy { com.obdmeter.core.Pids.readKind(it, catalog::get) }.eachCount()
    if (keys.isNotEmpty()) {
        Text(
            "${keys.size} 項目 (まとめ読み ${kinds[com.obdmeter.core.Pids.ReadKind.BLOCK] ?: 0}・個別読み ${kinds[com.obdmeter.core.Pids.ReadKind.SINGLE] ?: 0})",
            fontSize = 13.sp, color = GaugeColors.SubText, modifier = Modifier.padding(top = 4.dp),
        )
    }
    keys.forEach { key ->
        val def = catalog.get(key)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                Text(def?.name ?: "(見つかりません: $key)", fontSize = 14.sp)
                if (def != null) Text(
                    "[${com.obdmeter.core.Pids.readKind(def, catalog::get).label}]  ${def.sourceLabel()}",
                    fontSize = 12.sp, color = GaugeColors.SubText,
                )
            }
            TextButton(onClick = { update { it.copy(monitorCaptureKeys = it.monitorCaptureKeys - key) } }) { Text("外す") }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = onAdd) { Text(if (keys.isEmpty()) "項目を選ぶ" else "項目を追加・外す") }
        if (keys.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { update { it.copy(monitorCaptureKeys = emptyList()) } }) { Text("すべて外す") }
        }
    }
}

/** 並べる項目の一覧 (名前の書き換え・並べ替え・外す・追加)。値テーブルと変動監視で使う */
/**
 * 値テーブル・折れ線グラフの項目の並びを変える ([from] 番目を [to] 番目へ。0 = 先頭の「表示する項目」)。
 * 先頭が変わるときは、先頭用に design に持っている表示名・範囲・警告値・桁数を項目について移す。
 * 線の色 (番号順) と縦軸 (既定は番号で決まる) も項目について移す
 */
private fun GaugeConfig.withItemMoved(from: Int, to: Int): GaugeConfig {
    val g = this
    val d = g.design
    val keys = g.chartAllKeys
    if (from !in keys.indices || to !in keys.indices || from == to) return g
    val list = keys.toMutableList()
    val k = list.removeAt(from); list.add(to, k)
    val newMain = list[0]
    // 先頭 (表示する項目) が変わったら、その項目用の範囲の上書きは外す。表示名は項目について移す
    // 縦軸は今の左右を項目ごとに決めておき、線の色は番号について並べ替える
    val axisNos = g.chartAxisNo + keys.withIndex().associate { (idx, key) -> key to g.axisNo(idx, key) }
    val colors = keys.indices.map { d.chartColors.getOrNull(it) }.toMutableList().also { val c = it.removeAt(from); it.add(to, c) }
        .let { l -> l.dropLastWhile { it == null } }
    if (newMain == g.pidKey) return g.copy(chartKeys = list.drop(1), chartAxisNo = axisNos, design = d.copy(chartColors = colors))
    var labels = g.itemLabels - newMain
    d.label?.takeIf { it.isNotBlank() }?.let { labels = labels + (g.pidKey to it) }
    // 範囲・警告値・桁数は、先頭は design、2 番目以降は項目ごとの設定に持つので入れ替える
    val oldMainOv = (g.itemOverrides[g.pidKey] ?: com.obdmeter.data.ItemOverride()).copy(
        min = d.min, max = d.max, decimals = d.decimals,
        useDefaultWarn = d.useDefaultWarn, warnAbove = d.warnAbove, warnBelow = d.warnBelow,
    )
    val newMainOv = g.itemOverrides[newMain] ?: com.obdmeter.data.ItemOverride()
    val design = d.copy(
        chartColors = colors,
        label = g.itemLabels[newMain], min = newMainOv.min, max = newMainOv.max, decimals = newMainOv.decimals,
        useDefaultWarn = newMainOv.useDefaultWarn, warnAbove = newMainOv.warnAbove, warnBelow = newMainOv.warnBelow,
    )
    val ovs = g.itemOverrides + (g.pidKey to oldMainOv) + (newMain to newMainOv.copy(min = null, max = null, decimals = null))
    return g.copy(pidKey = newMain, chartKeys = list.drop(1), design = design, itemLabels = labels, itemOverrides = ovs, chartAxisNo = axisNos)
}

@Composable
private fun ItemRows(
    g: GaugeConfig,
    catalog: PidCatalog,
    update: ((GaugeDesign) -> GaugeDesign) -> Unit,
    replace: (GaugeConfig) -> Unit,
    onAddItem: () -> Unit,
) {
    val d = g.design
    val keys = g.chartAllKeys
    fun reorder(from: Int, to: Int) = replace(g.withItemMoved(from, to))
    Hint("名前の欄に入力すると、表に出す項目名を変えられます (空欄で標準の名前)。")
    keys.forEachIndexed { i, key ->
        val def = catalog.get(key)
        Text("${i + 1}. " + (def?.name ?: "(見つかりません: $key)"), fontSize = 13.sp, color = GaugeColors.SubText,
            modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // 表示名 (先頭は design.label、2 番目以降は itemLabels)
            val current = if (i == 0) d.label.orEmpty() else g.itemLabels[key].orEmpty()
            var text by remember(g.id, key, i) { mutableStateOf(current) }
            OutlinedTextField(
                value = text,
                onValueChange = { v ->
                    text = v
                    val t = v.takeIf { it.isNotBlank() }
                    if (i == 0) update { it.copy(label = t) }
                    else replace(g.copy(itemLabels = if (t == null) g.itemLabels - key else g.itemLabels + (key to t)))
                },
                placeholder = { Text(def?.shortName ?: "") },
                label = { Text("名前") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { reorder(i, i - 1) }, enabled = i > 0) { Text("▲") }
            TextButton(onClick = { reorder(i, i + 1) }, enabled = i < keys.lastIndex) { Text("▼") }
            if (i > 0) TextButton(onClick = {
                replace(g.copy(chartKeys = g.chartKeys.toMutableList().also { it.removeAt(i - 1) }))
            }) { Text("外す") }
        }
        if (g.style == GaugeStyle.TABLE && def != null) ItemOverrideRows(g, key, i, def, replace)
    }
    if (g.chartKeys.size < GaugeConfig.MAX_TABLE_EXTRA) {
        OutlinedButton(onClick = onAddItem) { Text("項目を追加") }
    }
}

/**
 * 値テーブルの項目ごとの設定 (ゲージの色・範囲・警告値・桁数)。
 * 先頭の項目の範囲・警告値・桁数は、この下の「目盛りの範囲」「警告値」「小数点以下の桁数」で設定する
 */
@Composable
private fun ItemOverrideRows(g: GaugeConfig, key: String, index: Int, def: com.obdmeter.core.PidDef, replace: (GaugeConfig) -> Unit) {
    val ov = g.itemOverrides[key] ?: com.obdmeter.data.ItemOverride()
    fun set(f: (com.obdmeter.data.ItemOverride) -> com.obdmeter.data.ItemOverride) =
        replace(g.copy(itemOverrides = g.itemOverrides + (key to f(ov))))
    var open by remember(g.id, key) { mutableStateOf(false) }
    val summary = buildList {
        if (ov.color != null) add("色")
        if (index > 0 && (ov.min != null || ov.max != null)) add("範囲")
        if (index > 0 && !ov.useDefaultWarn) add("警告値")
        if (index > 0 && ov.decimals != null) add("桁数")
    }
    TextButton(onClick = { open = !open }) {
        Text((if (open) "▼ " else "▶ ") + "この項目のゲージの色・範囲・警告値" + if (summary.isEmpty()) "" else " (${summary.joinToString("・")}を変更)")
    }
    if (!open) return
    Column(Modifier.padding(start = 12.dp)) {
        ColorLine("ゲージの色 (未設定 = 全体の「ゲージの色」)", ov.color, GaugeColors.Accent) { c -> set { it.copy(color = c) } }
        if (index == 0) {
            Hint("先頭の項目の範囲・警告値・桁数は、この下の「目盛りの範囲」「警告値」「小数点以下の桁数」で設定します。")
            return@Column
        }
        Text("範囲 (空欄で既定値)", fontSize = 13.sp, color = GaugeColors.SubText)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("最小", ov.min, def.min, Triple(g.id, key, "min"), Modifier.weight(1f)) { v -> set { it.copy(min = v) } }
            NumberField("最大", ov.max, def.max, Triple(g.id, key, "max"), Modifier.weight(1f)) { v -> set { it.copy(max = v) } }
        }
        SwitchLine("既定の警告値を使う",
            listOfNotNull(def.warnAbove?.let { "上限 ${fmt(it)}" }, def.warnBelow?.let { "下限 ${fmt(it)}" })
                .joinToString(" / ").ifEmpty { "警告なし" },
            ov.useDefaultWarn) { v -> set { it.copy(useDefaultWarn = v) } }
        if (!ov.useDefaultWarn) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("下限", ov.warnBelow, null, Triple(g.id, key, "wb"), Modifier.weight(1f)) { v -> set { it.copy(warnBelow = v) } }
            NumberField("上限", ov.warnAbove, null, Triple(g.id, key, "wa"), Modifier.weight(1f)) { v -> set { it.copy(warnAbove = v) } }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("小数点以下の桁数", fontSize = 13.sp, modifier = Modifier.padding(end = 6.dp))
            listOf<Int?>(null, 0, 1, 2, 3).forEach { n ->
                FilterChip(ov.decimals == n, { set { it.copy(decimals = n) } }, { Text(n?.toString() ?: "既定") }, Modifier.padding(end = 4.dp))
            }
        }
    }
}

/**
 * 折れ線グラフの項目ごとの範囲 (最小・最大)。縦軸の範囲は、その軸の項目の範囲をまとめたもの。
 * 先頭の項目は design の「目盛りの範囲」、2 番目以降は項目ごとの設定に持つ
 */
@Composable
private fun ChartRangeRow(
    g: GaugeConfig, key: String, index: Int, def: com.obdmeter.core.PidDef,
    update: ((GaugeDesign) -> GaugeDesign) -> Unit, replace: (GaugeConfig) -> Unit,
) {
    val ov = g.itemOverrides[key] ?: com.obdmeter.data.ItemOverride()
    val mn = if (index == 0) g.design.min else ov.min
    val mx = if (index == 0) g.design.max else ov.max
    var open by remember(g.id, key) { mutableStateOf(false) }
    TextButton(onClick = { open = !open }, contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 8.dp)) {
        Text((if (open) "▼ " else "▶ ") + "範囲 (最小・最大)" + if (mn != null || mx != null) " (変更あり)" else "", fontSize = 13.sp)
    }
    if (!open) return
    Row(Modifier.padding(start = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField("最小", mn, def.min, Triple(g.id, key, "cmin"), Modifier.weight(1f)) { v ->
            if (index == 0) update { it.copy(min = v) }
            else replace(g.copy(itemOverrides = g.itemOverrides + (key to ov.copy(min = v))))
        }
        NumberField("最大", mx, def.max, Triple(g.id, key, "cmax"), Modifier.weight(1f)) { v ->
            if (index == 0) update { it.copy(max = v) }
            else replace(g.copy(itemOverrides = g.itemOverrides + (key to ov.copy(max = v))))
        }
    }
    Text("空欄で項目の既定値 (${fmt(def.min)}〜${fmt(def.max)})。同じ縦軸の項目は、範囲をまとめた 1 本の目盛りになります。",
        fontSize = 12.sp, color = GaugeColors.SubText, modifier = Modifier.padding(start = 20.dp, bottom = 4.dp))
}

/** 縦軸の番号の表示 (1 = 右1、2 = 左1、3 = 右2 …) */
private fun axisLabel(no: Int): String = (if (no % 2 == 1) "右" else "左") + ((no + 1) / 2)

/** 折れ線グラフの項目・縦軸・線の色 */
@Composable
private fun ChartItems(
    g: GaugeConfig,
    catalog: PidCatalog,
    update: ((GaugeDesign) -> GaugeDesign) -> Unit,
    replace: (GaugeConfig) -> Unit,
    onAddItem: () -> Unit,
) {
    val d = g.design
    val look = g.look(catalog.get(g.pidKey) ?: return)
    Head("グラフに表示する項目と縦軸")
    Hint("先頭は「表示する項目」です。▲▼ で並びを変えられます (線の色・縦軸は項目について移ります)。縦軸は ◀▶ で 右1 → 左1 → 右2 → 左2 … と選べます (左右に交互に増え、番号が大きいほど外側。既定は奇数番目が右1、偶数番目が左1)。同じ軸の項目は、目盛りの範囲 (最小〜最大) をまとめた 1 本の軸を共有します。")
    g.chartAllKeys.forEachIndexed { i, key ->
        val def = catalog.get(key)
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(CircleShape).background(chartColor(look, i)))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(def?.name ?: "(見つかりません: $key)", fontSize = 14.sp)
                // 範囲は項目ごとに変えたもの (先頭は「目盛りの範囲」) を出す
                val eff = def?.let { if (i == 0) it.copy(min = d.min ?: it.min, max = d.max ?: it.max) else g.itemOverrides[key]?.applyTo(it) ?: it }
                if (eff != null) Text("${eff.unit}  範囲 ${fmt(eff.min)}〜${fmt(eff.max)}", color = GaugeColors.SubText, fontSize = 12.sp)
            }
            // 左右どちらの縦軸か
            // 縦軸: 右1 → 左1 → 右2 → 左2 … (番号が大きいほど外側)
            val no = g.axisNo(i, key)
            fun setNo(n: Int) = replace(g.copy(chartAxisNo = g.chartAxisNo + (key to n.coerceIn(1, 12))))
            TextButton(onClick = { setNo(no - 1) }, enabled = no > 1,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp)) { Text("◀") }
            Text(axisLabel(no), fontSize = 14.sp, modifier = Modifier.widthIn(min = 30.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TextButton(onClick = { setNo(no + 1) }, enabled = no < 12,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp)) { Text("▶") }
            // 並び替え (先頭 = 表示する項目も入れ替えられる)
            TextButton(onClick = { replace(g.withItemMoved(i, i - 1)) }, enabled = i > 0,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)) { Text("▲") }
            TextButton(onClick = { replace(g.withItemMoved(i, i + 1)) }, enabled = i < g.chartAllKeys.lastIndex,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp)) { Text("▼") }
            if (i > 0) {
                TextButton(onClick = {
                    val keys = g.chartKeys.toMutableList().also { it.removeAt(i - 1) }
                    val colors = d.chartColors.toMutableList().also { if (i < it.size) it.removeAt(i) }
                    replace(g.copy(chartKeys = keys, design = d.copy(chartColors = colors)))
                }) { Text("外す") }
            }
        }
        if (def != null) ChartRangeRow(g, key, i, def, update, replace)
    }
    if (g.chartKeys.size < GaugeConfig.MAX_CHART_EXTRA) {
        OutlinedButton(onClick = onAddItem) { Text("項目を追加") }
    }

    Head("線の色")
    g.chartAllKeys.forEachIndexed { i, key ->
        val name = catalog.get(key)?.shortName ?: key
        ColorLine(name, d.chartColors.getOrNull(i), chartColor(look.copy(chartColors = emptyList()), i)) { c ->
            update {
                val list = it.chartColors.toMutableList()
                while (list.size <= i) list += null
                list[i] = c
                it.copy(chartColors = list)
            }
        }
    }
}

/** 折れ線グラフの記録の設定 */
@Composable
private fun ChartRecordTab(
    g: GaugeConfig,
    catalog: PidCatalog,
    update: ((GaugeDesign) -> GaugeDesign) -> Unit,
) {
    val d = g.design
    Head("記録するタイミング")
    SwitchLine("このページを表示している間だけ記録する",
        "ON にすると、ほかのページを表示している間はこのグラフの項目を記録しません (車との通信が減り、ほかのメーターの反応が良くなります)",
        d.recordOnlyWhenShown) { v -> update { it.copy(recordOnlyWhenShown = v) } }

    Head("記録する間隔")
    Hint("記録はグラフごとに別々です。同じ項目をほかのグラフでも使っていても、このグラフの設定で記録します (新しく置いたグラフは空から始まります)。")
    val interval = d.recordIntervalSec.toInt().coerceIn(HistoryStore.MIN_INTERVAL_SEC, HistoryStore.MAX_INTERVAL_SEC)
    SwitchLine("変化したときだけ記録する",
        "記録する間隔を使わず、項目の取得周期 (設定画面) ごとに値を見て、前回記録した値から変わったときだけ記録します。" +
            "記録は値が変わった時刻だけになり、グラフは次に変わるまで前の値が続く階段状の線で描きます",
        d.recordOnChange) { v -> update { it.copy(recordOnChange = v) } }
    if (d.recordOnChange) {
        Hint(
            "取得周期を設定していない項目は 0.2 秒ごとに値を見ます。このページを表示していない間に記録のために読む項目は、" +
                "1 秒に 1 回までにします。"
        )
    } else {
        SliderLine("間隔 (秒)", interval.toFloat(), HistoryStore.MIN_INTERVAL_SEC.toFloat()..HistoryStore.MAX_INTERVAL_SEC.toFloat(),
            "%.0f 秒") { v -> update { it.copy(recordIntervalSec = (if (v < 60f) snap(v, 1f) else snap(v, 10f)).coerceAtLeast(1f)) } }
        Hint(
            "接続した直後にすべての項目を 1 回記録し、その後はこの間隔で記録します " +
                "(グラフのページを表示していなくても記録します)。"
        )
    }

    Head("記録を残す期間")
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        listOf(1 to "1時間", 24 to "1日", 168 to "1週間").forEach { (h, label) ->
            FilterChip(d.historyHours == h, { update { it.copy(historyHours = h) } }, { Text(label) },
                Modifier.padding(end = 6.dp))
        }
        listOf(1, 2, 3, 6, 12, 24).forEach { n ->
            FilterChip(d.historyHours <= 0 && d.historyMonths == n, { update { it.copy(historyHours = 0, historyMonths = n) } },
                { Text("${n}か月") }, Modifier.padding(end = 6.dp))
        }
    }
    val days = d.historyRetentionMs / 86_400_000f
    val mb = days * 86_400f / interval * g.chartAllKeys.size * 40 / 1_000_000f
    Hint(
        "期間を過ぎた記録は自動で消えます (複数のグラフがあるときは一番長い期間)。" +
            if (d.recordOnChange) "変化したときだけ記録するので、使う容量は値の変わり方しだいです。"
            else "この設定で最大約 ${"%.1f".format(mb)} MB を使います。"
    )

    Head("記録の CSV")
    Hint(
        "ダッシュボードのグラフ内の「書出」「読込」ボタンで、このグラフの項目の記録を CSV で書き出し・読み込みできます。" +
            "形式は縦が時刻、横が項目です。1 行目は「datetime, 項目キー, 項目キー, …」、2 行目からは 1 秒ごとに" +
            "「年月日時分秒, 値, 値, …」(例: 2026-10-18 00:46:00,88,3000)。その秒に記録の無い項目は空欄です。" +
            "読み込みでは、前の形 (1 行に「項目キー, 年月日時分秒, 値」) も読めます。同じ項目・同じ時刻の記録は上書きされます。"
    )
    Text(
        g.chartAllKeys.joinToString("  ") { k -> "${catalog.get(k)?.shortName ?: k} = $k" },
        color = GaugeColors.SubText, fontSize = 12.sp,
    )
}

/** 色の選択。null = 既定色 */
@Composable
private fun ColorLine(
    label: String,
    value: Long?,
    default: Color,
    extra: List<Pair<String, Long>> = emptyList(),
    onChange: (Long?) -> Unit,
) {
    val presets = Layout.COLORS + EXTRA_COLORS + extra
    var editing by remember { mutableStateOf(false) }
    Text(label, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
        ColorDot(default, value == null, "既定") { onChange(null) }
        Spacer(Modifier.width(4.dp))
        // RGB で指定した色 (候補に無い色) は先頭に出す。タップで RGB の画面を開く
        if (value != null && presets.none { it.second == value }) {
            ColorDot(Color(value), true, "指定した色") { editing = true }
        }
        Box(
            Modifier
                .padding(end = 8.dp)
                .height(28.dp)
                .clip(RoundedCornerShape(14.dp))
                .border(1.dp, GaugeColors.CardBorder, RoundedCornerShape(14.dp))
                .clickable { editing = true }
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) { Text("RGB", fontSize = 12.sp) }
        presets.forEach { (name, argb) ->
            ColorDot(Color(argb), value == argb, name) { onChange(argb) }
        }
    }
    if (editing) {
        RgbColorDialog(
            title = label,
            initial = value ?: (default.toArgb().toLong() and 0xFFFFFFFFL),
            onDismiss = { editing = false },
            onPick = { onChange(it); editing = false },
        )
    }
}

/** 色を R・G・B (0〜255) と不透明度、またはカラーコード (#RRGGBB / #AARRGGBB) で指定する */
@Composable
private fun RgbColorDialog(title: String, initial: Long, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    var a by remember { mutableStateOf(((initial shr 24) and 0xFF).toInt()) }
    var r by remember { mutableStateOf(((initial shr 16) and 0xFF).toInt()) }
    var g by remember { mutableStateOf(((initial shr 8) and 0xFF).toInt()) }
    var b by remember { mutableStateOf((initial and 0xFF).toInt()) }
    fun argb(): Long = (a.toLong() shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    fun hexOf(): String = if (a == 255) "%02X%02X%02X".format(r, g, b) else "%02X%02X%02X%02X".format(a, r, g, b)
    var hex by remember { mutableStateOf(hexOf()) }
    var hexError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                // 見本 (暗い背景と明るい背景の両方に置いて見え方を確かめる)
                Row(Modifier.fillMaxWidth().height(44.dp)) {
                    Box(Modifier.weight(1f).fillMaxSize().background(GaugeColors.Background).padding(6.dp)) {
                        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(Color(argb())))
                    }
                    Box(Modifier.weight(1f).fillMaxSize().background(Color(0xFFE8EAED)).padding(6.dp)) {
                        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(Color(argb())))
                    }
                }
                Spacer(Modifier.height(8.dp))
                RgbSlider("R", r, Color(0xFFFF4040)) { r = it; hex = hexOf(); hexError = false }
                RgbSlider("G", g, Color(0xFF40C040)) { g = it; hex = hexOf(); hexError = false }
                RgbSlider("B", b, Color(0xFF4080FF)) { b = it; hex = hexOf(); hexError = false }
                RgbSlider("不透明", a, GaugeColors.SubText) { a = it; hex = hexOf(); hexError = false }
                OutlinedTextField(
                    value = hex,
                    onValueChange = { t ->
                        hex = t.uppercase().filter { it in "0123456789ABCDEF#" }.take(9)
                        val h = hex.removePrefix("#")
                        val v = h.toLongOrNull(16)
                        hexError = v == null || (h.length != 6 && h.length != 8)
                        if (!hexError && v != null) {
                            a = if (h.length == 8) ((v shr 24) and 0xFF).toInt() else 255
                            r = ((v shr 16) and 0xFF).toInt()
                            g = ((v shr 8) and 0xFF).toInt()
                            b = (v and 0xFF).toInt()
                        }
                    },
                    label = { Text("カラーコード (RRGGBB / AARRGGBB)") },
                    prefix = { Text("#") },
                    isError = hexError,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onPick(argb()) }) { Text("決定") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("キャンセル") } },
    )
}

@Composable
private fun RgbSlider(label: String, value: Int, color: Color, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(44.dp), fontSize = 13.sp)
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt().coerceIn(0, 255)) },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color),
            modifier = Modifier.weight(1f),
        )
        Text(value.toString(), Modifier.width(36.dp), fontSize = 13.sp, color = GaugeColors.SubText)
    }
}

private val EXTRA_COLORS: List<Pair<String, Long>> = listOf(
    "黒" to 0xFF000000,
    "濃いグレー" to 0xFF3A3F47,
    "グレー" to 0xFF8A93A0,
    "シルバー" to 0xFFC8CDD3,
    "赤みのオレンジ" to 0xFFFF5A36,
    "半透明の赤" to 0x66FF5A36L,
)


@Composable
private fun FontLine(label: String, current: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label)
            Text(current, color = GaugeColors.SubText, fontSize = 12.sp)
        }
        OutlinedButton(onClick = onClick) { Text("変更") }
    }
}

/**
 * フォントの選択。ライブラリのフォントを、そのフォントで描いた見本付きで一覧する。
 * 「フォントを追加」で .ttf / .otf を取り込むと、ライブラリに入り、以後どのメーターでも選べる。
 */
@Composable
private fun FontPickerDialog(
    vm: MainViewModel,
    title: String,
    selected: String?,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val fonts by vm.fonts.collectAsStateWithLifecycle()
    val toast = rememberToast()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<FontEntry?>(null) }
    var deleting by remember { mutableStateOf<FontEntry?>(null) }

    val picker = rememberFileOpener(listOf("font/ttf", "font/otf", "font/sfnt", "application/x-font-ttf",
        "application/x-font-otf", "application/font-sfnt", "application/vnd.ms-opentype",
        "application/octet-stream", "*/*")) { f ->
        busy = true
        vm.importFont({ f.read() to f.name }) { r ->
            busy = false
            r.onSuccess { entry -> error = null; onPick(entry.id) }
                .onFailure { error = it.message ?: "読み込めませんでした" }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            val dlgScroll = rememberScrollState()
            Column(Modifier.guardTapsWhileScrolling(dlgScroll).verticalScroll(dlgScroll)) {
                FontRow("既定", null, selected == null, sample = "0123 回転数") { onPick(null) }
                fonts.forEach { f ->
                    val family = rememberFontFamily(f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            FontRow(f.name, family, selected == f.id, sample = "0123 回転数") { onPick(f.id) }
                        }
                        IconButton(onClick = { renaming = f }) { Icon(Icons.Default.Edit, "名前変更") }
                        IconButton(onClick = { deleting = f }) { Icon(Icons.Default.Delete, "削除") }
                    }
                }
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(
                    enabled = !busy,
                    onClick = {
                        val ok = picker()
                        if (!ok) toast("この端末ではファイルを選ぶ画面を開けません")
                    },
                ) { Text(if (busy) "読み込み中…" else "フォントを追加 (.ttf / .otf)") }
                error?.let { Text("⚠ $it", color = GaugeColors.Warn, fontSize = 13.sp) }
                Hint("日本語を表示する場合は、日本語を含むフォントを選んでください。含まれない文字は既定のフォントで表示されます。")
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("閉じる") } },
    )

    renaming?.let { f ->
        var name by remember(f.id) { mutableStateOf(f.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("フォント名を変更") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = { vm.renameFont(f.id, name.trim().ifEmpty { f.name }); renaming = null }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("キャンセル") } },
        )
    }
    deleting?.let { f ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("「${f.name}」を削除しますか？") },
            text = { Text("このフォントを使っているメーターは既定のフォントに戻ります。") },
            confirmButton = {
                TextButton(onClick = {
                    if (selected == f.id) onPick(null)
                    vm.deleteFont(f.id)
                    deleting = null
                }) { Text("削除", color = GaugeColors.Warn) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("キャンセル") } },
        )
    }
}

@Composable
private fun FontRow(name: String, family: FontFamily?, selected: Boolean, sample: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column {
            Text(name, fontSize = 13.sp, color = GaugeColors.SubText)
            Text(sample, fontSize = 22.sp, fontFamily = family)
        }
    }
}

// ---------------------------------------------------------------------------
// ページの背景 (色・柄・画像)
// ---------------------------------------------------------------------------

/**
 * ページの背景の編集 (全画面)。上 (横画面では左) にプレビュー、下に設定。変更は少し遅れて保存する
 */
@Composable
internal fun PageBackgroundDialog(
    vm: MainViewModel,
    dashboard: com.obdmeter.data.Dashboard,
    onDismiss: () -> Unit,
) {
    var bg by remember(dashboard.id) { mutableStateOf(dashboard.background) }
    val latest by rememberUpdatedState(bg)
    LaunchedEffect(bg) {
        if (bg != dashboard.background) {
            delay(250)
            vm.setPageBackground(dashboard.id, bg)
        }
    }
    val close = {
        if (latest != dashboard.background) vm.setPageBackground(dashboard.id, latest)
        onDismiss()
    }
    val cellAspect by vm.cellAspect.collectAsState()
    val toast = rememberToast()
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var confirmAll by remember { mutableStateOf(false) }
    // ページ全体に使うので、メーターの画像より大きめ (長辺 2048) で取り込む
    val picker = rememberImageImporter(maxSize = 2048, onStart = { loading = true }) { r ->
        r.onSuccess { name -> bg = bg.copy(image = name) }
            .onFailure { toast(it.message ?: "画像を読み込めませんでした") }
        loading = false
    }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(GaugeColors.Background).safeDrawingPadding()) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val wide = maxWidth > maxHeight
                val previewH = maxHeight * 0.32f
                // ページの縦横比 (マスの縦横比 × 24 / 12) でプレビューする
                val pageRatio = (cellAspect * Layout.COLS / Layout.ROWS).coerceIn(0.3f, 4f)
                val preview: @Composable (Modifier) -> Unit = { m ->
                    Box(m.padding(12.dp), contentAlignment = Alignment.Center) {
                        com.obdmeter.ui.gauges.PageBackgroundView(
                            bg,
                            Modifier.aspectRatio(pageRatio).border(1.dp, GaugeColors.CardBorder),
                        )
                    }
                }
                val settings: @Composable (Modifier) -> Unit = { m ->
                    val sideScroll = rememberScrollState()
                    Column(m.guardTapsWhileScrolling(sideScroll).verticalScroll(sideScroll).padding(horizontal = 16.dp)) {
                        Hint("ページのいちばん後ろに、下から 色 → 柄 → 画像 の順に重ねます。メーターは必ずこの上に表示されます。")

                        Head("色")
                        ColorLine("背景色 (RGB でも指定できます)", bg.color, GaugeColors.Background) { c -> bg = bg.copy(color = c) }

                        Head("柄")
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            com.obdmeter.data.BgPattern.entries.forEach { p ->
                                FilterChip(bg.pattern == p, { bg = bg.copy(pattern = p) }, { Text(p.label) }, Modifier.padding(end = 6.dp))
                            }
                        }
                        if (bg.pattern != com.obdmeter.data.BgPattern.NONE) {
                            val base = bg.color?.let { Color(it) } ?: GaugeColors.Background
                            ColorLine("柄の色 (既定 = 背景色に合わせて白か黒)", bg.patternColor,
                                com.obdmeter.ui.gauges.autoPatternColor(base)) { c -> bg = bg.copy(patternColor = c) }
                            SliderLine("柄の大きさ", bg.patternScale * 100, 20f..600f, "%.0f%%") { v -> bg = bg.copy(patternScale = snap(v, 5f) / 100f) }
                            SliderLine("柄の濃さ", bg.patternAlpha * 100, 0f..100f, "%.0f%%") { v -> bg = bg.copy(patternAlpha = snap(v, 1f) / 100f) }
                            if (bg.pattern == com.obdmeter.data.BgPattern.WOOD) Hint("木目は、背景色を茶色系にして柄の色を暗い茶色にすると木らしくなります。")
                            if (bg.pattern == com.obdmeter.data.BgPattern.CARBON) Hint("カーボンは、黒に近い背景色に灰色の柄を 30〜60% くらいで重ねるとそれらしくなります。")
                        }

                        Head("画像")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                            FilledTonalButton(enabled = !loading, onClick = {
                                val ok = picker()
                                if (!ok) toast("この端末では画像を選ぶ画面を開けません")
                            }) { Text(if (loading) "読み込み中…" else if (bg.image == null) "画像を選ぶ" else "画像を変更") }
                            if (bg.image != null) OutlinedButton(onClick = { bg = bg.copy(image = null) }) { Text("画像を外す") }
                        }
                        if (bg.image != null) {
                            SwitchLine("繰り返して敷き詰める", "画像を並べてページ全体を埋めます (タイル・柄の画像向け)", bg.imageTile) { v -> bg = bg.copy(imageTile = v) }
                            if (bg.imageTile) {
                                SliderLine("倍率 (画像の元の大きさ = 100%)", bg.tileScale * 100, 5f..400f, "%.0f%%") { v -> bg = bg.copy(tileScale = snap(v, 1f) / 100f) }
                                SliderLine("横のずらし", (bg.imageX - 0.5f) * 100, -50f..50f, "%+.0f%%") { v -> bg = bg.copy(imageX = 0.5f + snap(v, 1f) / 100f) }
                                SliderLine("縦のずらし", (bg.imageY - 0.5f) * 100, -50f..50f, "%+.0f%%") { v -> bg = bg.copy(imageY = 0.5f + snap(v, 1f) / 100f) }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = {
                                        bg = bg.copy(imageX = 0.5f, imageY = 0.5f, imageWidth = 1f, imageHeight = 1f, keepAspect = false)
                                    }) { Text("ページいっぱいに伸ばす") }
                                    OutlinedButton(onClick = { bg = bg.copy(imageX = 0.5f, imageY = 0.5f) }) { Text("中央に置く") }
                                }
                                SliderLine("幅 (ページの幅 = 100%)", bg.imageWidth * 100, 5f..300f, "%.0f%%") { v -> bg = bg.copy(imageWidth = snap(v, 1f) / 100f) }
                                SwitchLine("縦横比を保つ", "OFF にすると高さを別に決められます (画像が伸び縮みします)", bg.keepAspect) { v -> bg = bg.copy(keepAspect = v) }
                                if (!bg.keepAspect) {
                                    SliderLine("高さ (ページの高さ = 100%)", bg.imageHeight * 100, 5f..300f, "%.0f%%") { v -> bg = bg.copy(imageHeight = snap(v, 1f) / 100f) }
                                }
                                SliderLine("横の位置 (中心。左端 = 0%、右端 = 100%)", bg.imageX * 100, -50f..150f, "%.0f%%") { v -> bg = bg.copy(imageX = snap(v, 1f) / 100f) }
                                SliderLine("縦の位置 (中心。上端 = 0%、下端 = 100%)", bg.imageY * 100, -50f..150f, "%.0f%%") { v -> bg = bg.copy(imageY = snap(v, 1f) / 100f) }
                            }
                            SliderLine("明るさ", bg.imageBrightness * 100, -100f..100f, "%+.0f") { v -> bg = bg.copy(imageBrightness = snap(v, 1f) / 100f) }
                            SliderLine("コントラスト", bg.imageContrast * 100, 0f..300f, "%.0f%%") { v -> bg = bg.copy(imageContrast = snap(v, 1f) / 100f) }
                            ColorLine("着色 (既定 = 着色しない)", bg.imageTint, Color.White) { c -> bg = bg.copy(imageTint = c) }
                            if (bg.imageTint != null) {
                                SliderLine("着色の強さ", bg.imageTintStrength * 100, 0f..100f, "%.0f%%") { v -> bg = bg.copy(imageTintStrength = snap(v, 5f) / 100f) }
                            }
                            SliderLine("不透明度", bg.imageAlpha * 100, 0f..100f, "%.0f%%") { v -> bg = bg.copy(imageAlpha = snap(v, 1f) / 100f) }
                        }

                        Head("ほかのページ")
                        OutlinedButton(onClick = { confirmAll = true }) { Text("すべてのページにこの背景を使う") }
                        Spacer(Modifier.height(24.dp))
                    }
                }
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = close) { Icon(Icons.Default.Close, "閉じる") }
                        Text("「${dashboard.name}」の背景", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        FilledTonalButton(onClick = close, modifier = Modifier.padding(end = 8.dp)) { Text("完了") }
                    }
                    if (wide) {
                        Row(Modifier.fillMaxSize()) {
                            preview(Modifier.weight(1f).fillMaxHeight())
                            settings(Modifier.weight(1f).fillMaxHeight())
                        }
                    } else {
                        preview(Modifier.fillMaxWidth().height(previewH))
                        settings(Modifier.fillMaxWidth().weight(1f))
                    }
                }
            }
        }
        if (confirmAll) {
            AlertDialog(
                onDismissRequest = { confirmAll = false },
                title = { Text("すべてのページにこの背景を使いますか？") },
                text = { Text("ほかのページの背景は、この背景に置き換わります。") },
                confirmButton = {
                    TextButton(onClick = { vm.applyBackgroundToAll(bg); confirmAll = false }) { Text("使う") }
                },
                dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("キャンセル") } },
            )
        }
    }
}


/** アナログ時計 (時・分・秒の針) */
@Composable
private fun ClockSection(g: GaugeConfig, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    val d = g.design
    Head("時計")
    SwitchLine(
        "アナログ時計にする",
        "目盛りを 1〜12 にして、時・分・秒の針で時刻を表します。項目は「現在時刻 (日本時間)」を選んでください",
        d.clockMode,
    ) { v ->
        update {
            if (v) it.copy(clockMode = true, minorDivisions = 4, midTick = false, showName = false, showUnit = false, showValue = false)
            else it.copy(clockMode = false)
        }
    }
    if (!d.clockMode) return
    if (g.pidKey != com.obdmeter.core.DeviceItems.TIME) {
        Hint("※ いまの項目は「現在時刻」ではないので、針が時刻になりません。「項目」タブで「現在時刻 (日本時間)」を選んでください")
    }
    Hint("針全体の長さ・太さ・色・発光は下の「針 (ポインター)」の設定も掛け合わされます。")
    @Composable
    fun HandEditor(title: String, h: com.obdmeter.data.ClockHand, set: (GaugeDesign, com.obdmeter.data.ClockHand) -> GaugeDesign) {
        SwitchLine(title, null, h.show) { v -> update { set(it, h.copy(show = v)) } }
        if (!h.show) return
        ColorLine("$title の色 (既定 = 針の色)", h.color, d.needleColor?.let { Color(it) } ?: GaugeColors.Text) { c -> update { set(it, h.copy(color = c)) } }
        SliderLine("$title の長さ", h.length * 100, 10f..130f, "%.0f%%") { v -> update { set(it, h.copy(length = snap(v, 5f) / 100f)) } }
        SliderLine("$title の太さ", h.width * 100, 10f..500f, "%.0f%%") { v -> update { set(it, h.copy(width = snap(v, 5f) / 100f)) } }
    }
    HandEditor("時針", d.clockHour) { x, h -> x.copy(clockHour = h) }
    HandEditor("分針", d.clockMinute) { x, h -> x.copy(clockMinute = h) }
    HandEditor("秒針", d.clockSecond) { x, h -> x.copy(clockSecond = h) }
    if (d.clockSecond.show) {
        SwitchLine("秒針をなめらかに動かす", "OFF なら 1 秒ごとに進みます", d.clockSecondSmooth) { v -> update { it.copy(clockSecondSmooth = v) } }
    }
}


/** プレビューのアナログメーターで、主目盛りを指でつまんで動かす (目盛りの可変間隔) */
@Composable
private fun scaleWarpDrag(draft: GaugeConfig, def: com.obdmeter.core.PidDef, update: ((GaugeDesign) -> GaugeDesign) -> Unit): Modifier {
    val cur by rememberUpdatedState(draft)
    val w = com.obdmeter.ui.gauges.ScaleWarp
    return Modifier.pointerInput(def.min, def.max) {
        var idx = -1
        // 触った点 → 目盛り上の位置 (0〜1)。目盛りの外の隙間は近い方の端
        fun posAt(o: Offset): Float {
            val look = cur.look(def)
            val pad = (if (look.showCard) 8.dp else 2.dp).toPx()
            val dd = kotlin.math.min(size.width - pad * 2, size.height - pad * 2)
            val pcx = size.width / 2f + dd * look.pivotX
            val pcy = size.height / 2f + dd * look.pivotY
            val q = look.scaleRoundness.takeIf { it > 0.01f } ?: 1f
            val ang = com.obdmeter.util.toDegrees(kotlin.math.atan2(((o.y - pcy) / q).toDouble(), (o.x - pcx).toDouble())).toFloat()
            val asw = kotlin.math.abs(look.sweep)
            val raw = if (look.sweep >= 0f) ang - look.startAngle else look.startAngle - ang
            val rel = ((raw % 360f) + 360f) % 360f
            return if (rel <= asw) rel / asw else if (rel - asw < 360f - rel) 1f else 0f
        }
        fun positions(d: GaugeDesign, bounds: List<Double>): MutableList<Float> {
            val pr = w.pairs(def.min, def.max, d.scaleWarp)
            return bounds.map { w.warp(pr, ((it - def.min) / (def.max - def.min)).toFloat()) }.toMutableList()
        }
        detectDragGestures(
            onDragStart = { o ->
                val bounds = w.bounds(def.min, def.max, cur.design.majorDivisions)
                val pos = positions(cur.design, bounds)
                val p = posAt(o)
                idx = (1 until bounds.size - 1).minByOrNull { kotlin.math.abs(pos[it] - p) }?.takeIf { kotlin.math.abs(pos[it] - p) < 0.12f } ?: -1
            },
            onDragEnd = { idx = -1 },
            onDragCancel = { idx = -1 },
        ) { change, _ ->
            if (idx < 0) return@detectDragGestures
            change.consume()
            val k = idx
            update { d ->
                val bounds = w.bounds(def.min, def.max, d.majorDivisions)
                if (k >= bounds.size - 1) return@update d
                val pos = positions(d, bounds)
                pos[k] = posAt(change.position).coerceIn(pos[k - 1] + 0.01f, pos[k + 1] - 0.01f)
                d.copy(scaleWarp = w.fromPositions(bounds, pos))
            }
        }
    }
}


// ---------------------------------------------------------------------------
// タブ: 形・目盛り (折れ線メーター)
// ---------------------------------------------------------------------------

@Composable
private fun PolyTab(g: GaugeConfig, def: com.obdmeter.core.PidDef?, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    val d = g.design
    val shape = com.obdmeter.ui.gauges.PolyShape
    val points = d.polyPoints?.takeIf { it.size >= 2 } ?: com.obdmeter.ui.gauges.PolyShape.Preset.BMW_LEFT.points
    Head("形 (折れ線)")
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (pr in com.obdmeter.ui.gauges.PolyShape.Preset.entries) {
            OutlinedButton(onClick = { update { it.copy(polyPoints = pr.points) } }) { Text(pr.label, fontSize = 13.sp) }
        }
    }
    // 反転: 形 (角) と、針・目盛りの向きの中心をまとめて反転する (数字の向きはそのまま)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
        FilledTonalButton(onClick = {
            update { it.copy(polyPoints = shape.flipH(it.polyPoints?.takeIf { p -> p.size >= 2 } ?: com.obdmeter.ui.gauges.PolyShape.Preset.BMW_LEFT.points), pivotX = -it.pivotX) }
        }) { Text("左右反転", fontSize = 13.sp) }
        FilledTonalButton(onClick = {
            update { it.copy(polyPoints = shape.flipV(it.polyPoints?.takeIf { p -> p.size >= 2 } ?: com.obdmeter.ui.gauges.PolyShape.Preset.BMW_LEFT.points), pivotY = -it.pivotY) }
        }) { Text("上下反転", fontSize = 13.sp) }
    }
    Hint("角は「角度:距離」を始点から順に並べます。角度は中心から見た方向 (12 時 = 0°、時計回り)、距離は枠の端 = 100% (横は幅、縦は高さの半分が 100%)。プレビューの角 (○) を指で動かしても変えられます。")
    var typed by remember { mutableStateOf<Pair<List<com.obdmeter.data.PolyPoint>, String>?>(null) }
    var text by remember(points) { mutableStateOf(typed?.takeIf { it.first == points }?.second ?: shape.format(points)) }
    val parsed = shape.parse(text)
    fun apply() { val p = parsed ?: return; typed = p to text; update { it.copy(polyPoints = p) } }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text, onValueChange = { text = it },
            label = { Text("角 (角度:距離%、カンマ区切り)") },
            isError = parsed == null,
            supportingText = { if (parsed == null) Text("「角度:距離」を 2 つ以上、カンマで区切って入れてください (例: -160:95, -100:80)", fontSize = 11.sp) },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { apply() }),
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(onClick = { apply() }, enabled = parsed != null) { Text("反映") }
    }
    SliderLine("角の丸め", d.polyRound * 100, 0f..50f, "%.0f%%") { v -> update { it.copy(polyRound = snap(v, 1f) / 100f) } }
    SliderLine("外枠の線の太さ (0 = なし)", d.polyLine * 100, 0f..500f, "%.0f%%") { v -> update { it.copy(polyLine = snap(v, 10f) / 100f) } }
    ColorLine("外枠の線・目盛りの色", d.tickColor, GaugeColors.Tick) { c -> update { it.copy(tickColor = c) } }

    Head("光る帯")
    SwitchLine("現在値までの帯を表示", null, d.showValueArc) { v -> update { it.copy(showValueArc = v) } }
    SwitchLine("帯の全体を薄く表示", null, d.showTrack) { v -> update { it.copy(showTrack = v) } }
    SliderLine("帯の幅 (0 = なし)", d.polyBand * 100, 0f..60f, "%.0f%%") { v -> update { it.copy(polyBand = snap(v, 1f) / 100f) } }
    SliderLine("帯の明るさ", d.polyBandStrength * 100, 0f..200f, "%.0f%%") { v -> update { it.copy(polyBandStrength = snap(v, 5f) / 100f) } }
    ColorLine("帯の色", d.color, GaugeColors.Accent, extra = listOf("オレンジ" to 0xFFFF6A1FL)) { c -> update { it.copy(color = c) } }
    ColorLine("帯の全体の色 (既定 = 帯の色を薄く)", d.trackColor, Color.Transparent) { c -> update { it.copy(trackColor = c) } }

    Head("目盛り")
    SwitchLine("目盛りの線を表示", null, d.showTicks) { v -> update { it.copy(showTicks = v) } }
    SwitchLine("目盛りの数字を表示", null, d.showLabels) { v -> update { it.copy(showLabels = v) } }
    SwitchLine("主目盛りの数を自動で決める", null, d.majorDivisions == null) { auto ->
        update { it.copy(majorDivisions = if (auto) null else 8) }
    }
    d.majorDivisions?.let { n ->
        SliderLine("主目盛りの区間数", n.toFloat(), 1f..20f, "%.0f") { v -> update { it.copy(majorDivisions = v.roundToInt()) } }
    }
    SliderLine("小目盛り (主目盛りの間)", d.minorDivisions.toFloat(), 0f..9f, "%.0f") { v -> update { it.copy(minorDivisions = v.roundToInt()) } }
    SliderLine("主目盛りの長さ", d.majorTickLength * 100, 20f..300f, "%.0f%%") { v -> update { it.copy(majorTickLength = snap(v, 5f) / 100f) } }
    if (d.minorDivisions > 0) {
        SliderLine("小目盛りの長さ", d.minorTickLength * 100, 20f..300f, "%.0f%%") { v -> update { it.copy(minorTickLength = snap(v, 5f) / 100f) } }
    }
    ColorLine("数字の色", d.labelColor, GaugeColors.SubText) { c -> update { it.copy(labelColor = c) } }
    SliderLine("数字の大きさ", d.labelSize * 100, 40f..250f, "%.0f%%") { v -> update { it.copy(labelSize = snap(v, 5f) / 100f) } }
    SliderLine("数字と目盛りの距離", d.labelGap * 1000, -50f..150f, "%+.0f") { v -> update { it.copy(labelGap = snap(v, 5f) / 1000f) } }
    SliderLine("目盛り・文字の発光 (0 = なし)", d.scaleGlow * 100, 0f..100f, "%.0f%%") { v -> update { it.copy(scaleGlow = snap(v, 5f) / 100f) } }
    if (def != null) ScaleWarpSection(d, def, update)

    Head("針")
    SwitchLine("針を表示", null, d.showNeedle) { v -> update { it.copy(showNeedle = v) } }
    if (d.showNeedle) {
        SwitchLine(
            "針を目盛りに直角に向ける",
            "ON: 針はいつも折れ線 (目盛り) に直角に、内側へ伸びます。OFF: 下の「針・目盛りの向きの中心」へ向かって伸びます",
            d.polyNeedlePerpendicular,
        ) { v -> update { it.copy(polyNeedlePerpendicular = v) } }
        ColorLine("針の色", d.needleColor, GaugeColors.Text, extra = listOf("オレンジ" to 0xFFFF8A3DL)) { c -> update { it.copy(needleColor = c) } }
        SliderLine("針の長さ", d.needleLength * 100, 10f..300f, "%.0f%%") { v -> update { it.copy(needleLength = snap(v, 5f) / 100f) } }
        SliderLine("針の太さ", d.needleWidth * 100, 20f..400f, "%.0f%%") { v -> update { it.copy(needleWidth = snap(v, 5f) / 100f) } }
        SliderLine("針の発光 (0 = なし)", d.needleGlow * 100, 0f..100f, "%.0f%%") { v -> update { it.copy(needleGlow = snap(v, 5f) / 100f) } }
    }
    Head("針・目盛りの向きの中心")
    Hint(if (d.polyNeedlePerpendicular) "目盛りと帯・針は、折れ線のこの点の側 (内側) に描きます。" else "針はこの点の方を向きます。目盛りと帯は、折れ線のこの点の側 (内側) に描きます。")
    SliderLine("横 (メーターの幅に対して)", d.pivotX * 100, -50f..50f, "%+.0f%%") { v -> update { it.copy(pivotX = snap(v, 1f) / 100f) } }
    SliderLine("縦 (メーターの高さに対して)", d.pivotY * 100, -50f..50f, "%+.0f%%") { v -> update { it.copy(pivotY = snap(v, 1f) / 100f) } }

    Head("レッドゾーン")
    SwitchLine("レッドゾーンを表示", "外枠の線の上に太く描きます", d.showRedZone) { v -> update { it.copy(showRedZone = v) } }
    if (d.showRedZone) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField("開始", d.redZoneFrom, null, g.id to g.pidKey, Modifier.weight(1f)) { v -> update { it.copy(redZoneFrom = v) } }
            NumberField("終了", d.redZoneTo, null, g.id to g.pidKey, Modifier.weight(1f)) { v -> update { it.copy(redZoneTo = v) } }
        }
        ColorLine("レッドゾーンの色", d.redZoneColor, GaugeColors.WarnZone) { c -> update { it.copy(redZoneColor = c) } }
    }
    Head("針の動き")
    SliderLine("なめらかさ", d.smoothing * 100, 0f..100f, "%.0f%%") { v -> update { it.copy(smoothing = snap(v, 5f) / 100f) } }
    PeakSection(g, update)
    Head("背景")
    ColorLine("メーターの背景色 (既定 = なし)", d.faceColor, Color.Transparent) { c -> update { it.copy(faceColor = c) } }
    CardSwitch(d, update, g.style)
}

/** プレビューの折れ線メーターで、角を指でつまんで動かす */
@Composable
private fun polyPointDrag(draft: GaugeConfig, update: ((GaugeDesign) -> GaugeDesign) -> Unit): Modifier {
    val cur by rememberUpdatedState(draft)
    val shape = com.obdmeter.ui.gauges.PolyShape
    return Modifier.pointerInput(Unit) {
        var idx = -1
        fun pts() = cur.design.polyPoints?.takeIf { it.size >= 2 } ?: com.obdmeter.ui.gauges.PolyShape.Preset.BMW_LEFT.points
        // GaugeCard の余白 (カードあり 8dp・なし 2dp) を除いた枠
        fun frame(): Triple<Offset, Float, Float> {
            val pad = (if (cur.design.showCard) 8.dp else 2.dp).toPx()
            return Triple(Offset(size.width / 2f, size.height / 2f), size.width - pad * 2, size.height - pad * 2)
        }
        detectDragGestures(
            onDragStart = { o ->
                val (c, w, h) = frame()
                val list = pts()
                val (hx, hy) = shape.half(list, w, h, kotlin.math.min(w, h))
                fun at(i: Int) = shape.toXY(list[i]).let { (x, y) -> Offset(c.x + x * hx, c.y + y * hy) }
                idx = list.indices.minByOrNull { i -> (at(i) - o).getDistance() }
                    ?.takeIf { i -> (at(i) - o).getDistance() < kotlin.math.min(w, h) * 0.15f }
                    ?: -1
            },
            onDragEnd = { idx = -1 },
            onDragCancel = { idx = -1 },
        ) { change, _ ->
            if (idx < 0) return@detectDragGestures
            change.consume()
            val (c, w, h) = frame()
            val p = change.position
            val k = idx
            update { d ->
                val list = (d.polyPoints?.takeIf { it.size >= 2 } ?: com.obdmeter.ui.gauges.PolyShape.Preset.BMW_LEFT.points).toMutableList()
                if (k >= list.size) return@update d
                // 今の縮め具合のまま位置を戻す (枠の外へは出さない)
                val (hx, hy) = shape.half(list, w, h, kotlin.math.min(w, h))
                list[k] = shape.fromXY(((p.x - c.x) / hx).coerceIn(-1f, 1f), ((p.y - c.y) / hy).coerceIn(-1f, 1f))
                d.copy(polyPoints = list)
            }
        }
    }
}


// ---------------------------------------------------------------------------
// タブ: 地図
// ---------------------------------------------------------------------------

@Composable
private fun MapTab(g: GaugeConfig, update: ((GaugeDesign) -> GaugeDesign) -> Unit) {
    val d = g.design
    Head("地図")
    Hint("現在地を中心に、進行方向が上になるように地図が回ります (カーナビと同じ)。地図は Android 版だけで表示します。" +
        "はじめて表示するときに位置情報の許可を求めます。")
    Head("ズーム・傾き")
    SwitchLine("速度に合わせて自動で変える", "遅いときは拡大して真上から、速いときは広い範囲を斜めから見せます (カーナビと同じ)", d.mapAuto) { v -> update { it.copy(mapAuto = v) } }
    if (d.mapAuto) {
        SliderLine("遅いとき (この速度以下)", d.mapSlowSpeed, 0f..100f, "%.0f km/h") { v -> update { it.copy(mapSlowSpeed = snap(v, 5f)) } }
        SliderLine("　ズーム", d.mapSlowZoom, 10f..20f, "%.1f") { v -> update { it.copy(mapSlowZoom = snap(v * 10f, 5f) / 10f) } }
        SliderLine("　傾き", d.mapSlowTilt, 0f..60f, "%.0f°") { v -> update { it.copy(mapSlowTilt = snap(v, 5f)) } }
        SliderLine("速いとき (この速度以上)", d.mapFastSpeed, 20f..200f, "%.0f km/h") { v -> update { it.copy(mapFastSpeed = snap(v, 5f)) } }
        SliderLine("　ズーム", d.mapFastZoom, 10f..20f, "%.1f") { v -> update { it.copy(mapFastZoom = snap(v * 10f, 5f) / 10f) } }
        SliderLine("　傾き", d.mapFastTilt, 0f..60f, "%.0f°") { v -> update { it.copy(mapFastTilt = snap(v, 5f)) } }
        Hint("その間の速度では、ズーム・傾きをなめらかにつなぎます。")
    } else {
        SliderLine("ズーム (大きいほど拡大)", d.mapZoom, 10f..20f, "%.1f") { v -> update { it.copy(mapZoom = snap(v * 10f, 5f) / 10f) } }
        SliderLine("傾き (0 = 真上から)", d.mapTilt, 0f..60f, "%.0f°") { v -> update { it.copy(mapTilt = snap(v, 5f)) } }
    }
    SwitchLine("地図をタップしたらボタンを出す", "上の真ん中に「＋」「－」「傾」(真上 → 斜め → 強めの斜め) と「自動」のボタンを 4 秒出します", d.mapControls) { v -> update { it.copy(mapControls = v) } }
    Hint("2 本指でつまむとズーム、2 本指で上下になぞると傾きが変わります。")
    SliderLine("さわらなくなってから元に戻すまで (0 = 戻さない)", d.mapOverrideSec, 0f..60f, "%.0f 秒") { v -> update { it.copy(mapOverrideSec = snap(v, 1f)) } }

    Head("地図の種類・レイヤ")
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        for ((key, label) in listOf("PLAIN" to "地図", "NORMAL" to "地図 + 地名", "SATELLITE" to "航空写真", "HYBRID" to "航空写真 + 地名", "TERRAIN" to "地形")) {
            FilterChip(d.mapType == key, { update { it.copy(mapType = key) } }, { Text(label) }, Modifier.padding(end = 6.dp))
        }
    }
    if (d.mapType == "NORMAL" || d.mapType == "PLAIN") SwitchLine("暗い配色", "夜やダッシュボード向けの暗い地図にします", d.mapDark) { v -> update { it.copy(mapDark = v) } }
    SwitchLine("渋滞情報 (交通状況)", "道路を混み具合で色分けします", d.mapTraffic) { v -> update { it.copy(mapTraffic = v) } }
    SwitchLine("建物を立体で表示", "拡大して傾けたときに建物を立体で見せます", d.mapBuildings) { v -> update { it.copy(mapBuildings = v) } }

    Head("フェードアウト")
    SwitchLine("左右の端をフェードアウト", null, d.mapFadeH) { v -> update { it.copy(mapFadeH = v) } }
    SwitchLine("上下の端をフェードアウト", null, d.mapFadeV) { v -> update { it.copy(mapFadeV = v) } }
    if (d.mapFadeH || d.mapFadeV) {
        // 片側の幅 (100% = 中央まで)
        SliderLine("フェードの幅 (100% = 中央まで)", d.mapFadeWidth * 200, 4f..100f, "%.0f%%") { v -> update { it.copy(mapFadeWidth = snap(v, 1f) / 200f) } }
        ColorLine("フェードの色 (ページの背景の色に合わせる)", d.mapFadeColor, Color.Black) { c -> update { it.copy(mapFadeColor = c) } }
        Hint("端をこの色に向かって溶け込ませます。ページの背景の色 (背景画像なら近い色) にすると、地図の端が消えたように見えます。")
    }

    Head("現在地の矢印")
    ColorLine("矢印の色", d.mapArrowColor, Color(0xFF2F9BFF)) { c -> update { it.copy(mapArrowColor = c) } }
    SliderLine("矢印の大きさ", d.mapArrowSize * 100, 30f..300f, "%.0f%%") { v -> update { it.copy(mapArrowSize = snap(v, 5f) / 100f) } }
    CardSwitch(d, update, g.style)
    RecessRectSection(d, update)
}
