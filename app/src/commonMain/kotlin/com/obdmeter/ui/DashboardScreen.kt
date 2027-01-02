package com.obdmeter.ui

import com.obdmeter.util.format

import androidx.compose.ui.zIndex
import com.obdmeter.ui.gauges.PageBackgroundView
import com.obdmeter.data.HistorySlot
import com.obdmeter.data.forGlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import com.obdmeter.ui.gauges.ChartSeries
import androidx.compose.foundation.Canvas
import kotlinx.coroutines.delay
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obdmeter.core.PidCatalog
import com.obdmeter.core.PidDef
import com.obdmeter.core.Pids
import com.obdmeter.data.ConnectionType
import com.obdmeter.data.Dashboard
import com.obdmeter.data.GaugeConfig
import com.obdmeter.data.GaugeStyle
import com.obdmeter.data.Layout
import com.obdmeter.data.shownPages
import com.obdmeter.session.ConnectionState
import com.obdmeter.ui.gauges.GaugeCard
import com.obdmeter.ui.gauges.GaugeColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun DashboardScreen(vm: MainViewModel, onNavigate: (Screen) -> Unit, onCreateCustomPid: () -> Unit) {
    val dashboards by vm.dashboards.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()
    val values by vm.values.collectAsStateWithLifecycle()
    val rate by vm.rate.collectAsStateWithLifecycle()
    val supported by vm.supported.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()

    /** レイアウト編集モード (メーターをドラッグで移動・サイズ変更) */
    var editing by rememberSaveable { mutableStateOf(false) }
    // 切り替えで出すページ (隠したページは編集中だけ出す)。
    // ページの並びが変わったら、表示中のページのまま (隠れたら近くのページへ) 並びを差し替える
    val wanted = remember(dashboards, editing) { dashboards.shownPages(editing) }
    var pages by remember { mutableStateOf(wanted) }
    // 最後に表示していたページから始める (先頭ページが一瞬見えないよう、最初からそのページで作る)
    val pager = rememberPagerState(initialPage = remember { vm.initialPageIndex() }) { pages.size }
    LaunchedEffect(wanted) {
        if (wanted == pages) return@LaunchedEffect
        val id = pages.getOrNull(pager.currentPage)?.id
        var idx = wanted.indexOfFirst { it.id == id }
        if (idx < 0 && id != null) {
            // 隠れたページ: 元の並びで後ろ (無ければ前) の、出ているページへ
            val all = dashboards.indexOfFirst { it.id == id }
            val ids = wanted.map { it.id }.toSet()
            idx = (dashboards.drop(all + 1).firstOrNull { it.id in ids } ?: dashboards.take(maxOf(all, 0)).lastOrNull { it.id in ids })
                ?.let { p -> wanted.indexOfFirst { it.id == p.id } } ?: 0
        }
        pages = wanted
        pager.requestScrollToPage(idx.coerceIn(0, maxOf(wanted.size - 1, 0)))
    }
    // ページの並びが同じなら (メーターの編集など)、最新の内容をすぐ使う
    val shown = if (wanted.size == pages.size && wanted.indices.all { wanted[it].id == pages[it].id }) wanted else pages
    val scope = rememberCoroutineScope()
    val clipboard by vm.clipboard.collectAsStateWithLifecycle()
    val toast = rememberToast()
    /** 設定ダイアログを開いているメーターの id */
    var settingsFor by remember { mutableStateOf<Long?>(null) }
    /** メーター追加の項目選択ダイアログ (null = 閉じる) */
    var pickerFor by remember { mutableStateOf<Long?>(null) }
    var arrangeMenu by remember { mutableStateOf(false) }
    var gridMenu by remember { mutableStateOf(false) }
    /** グループにするメーターを選んでいる (編集中) */
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    /** 微調整するメーター (編集中) */
    var focusId by remember { mutableStateOf<Long?>(null) }
    /** オブジェクト一覧を開いている */
    var listOpen by remember { mutableStateOf(false) }
    /** 編集中だけ一時的に隠しているメーター */
    var editHidden by remember { mutableStateOf(emptySet<Long>()) }
    /** 微調整パッドを左に置く (右のメーターを触るとき用) */
    var padLeft by remember { mutableStateOf(false) }
    /** 一覧でチェックしたメーター (グループにする) */
    var listChecked by remember { mutableStateOf(emptySet<Long>()) }
    /** フロート表示の一覧を開いている・チェックしたメーター */
    var floatListOpen by remember { mutableStateOf(false) }
    var floatChecked by remember { mutableStateOf(emptySet<Long>()) }
    /** レイアウトモード (編集中に上下のバーを隠して、ページ全体で配置する) */
    var layoutMode by remember { mutableStateOf(false) }
    LaunchedEffect(editing) { if (!editing) layoutMode = false }
    PlatformBackHandler(enabled = editing && layoutMode) { layoutMode = false }

    val current = shown.getOrNull(pager.currentPage)
    // ページを変えた・編集をやめたら選択をやめる
    LaunchedEffect(current?.id, editing) {
        selecting = false; selected = emptySet(); focusId = null; editHidden = emptySet(); listChecked = emptySet(); floatChecked = emptySet()
        if (!editing) { listOpen = false; floatListOpen = false }
    }

    // 表示中のページの項目だけを読み出す
    // iDrive・方向キーでのページ切替 (最後のページの次は先頭に戻る)
    // (画面が入れ替わるとき、新しい画面が有効にした後に古い画面が消えても、無効にしてしまわないように)
    DisposableEffect(editing) {
        val owner = Any()
        vm.keyNavOwner = owner
        vm.dashboardKeyNav = !editing
        onDispose { if (vm.keyNavOwner === owner) vm.dashboardKeyNav = false }
    }
    LaunchedEffect(Unit) {
        vm.pageNav.collect { d ->
            val n = pager.pageCount
            // めくっている途中に指でさわる・地図を動かすなどで止められても、受け付けをやめない
            // (止められると例外になり、受け付けが終わってページを切り替えられなくなっていた)
            if (n > 1) try {
                pager.animateScrollToPage((pager.currentPage + d).mod(n))
            } catch (e: kotlinx.coroutines.CancellationException) {
                kotlinx.coroutines.currentCoroutineContext().let { c -> if (c[kotlinx.coroutines.Job]?.isActive == false) throw e }
            }
        }
    }
    // 編集中でなければ、画面の部品にキー操作のフォーカスを取らせない (最初のダイヤル操作が空振りしないように)
    BlockKeyFocus(!editing)
    // 地図のあるページがあれば、地図の部品を前もって読み込む (初めて開くときに重くならないように)
    if (dashboards.any { d -> d.gauges.any { it.style == GaugeStyle.MAP } }) WarmUpMap()
    // ページを変えたら地図操作モードを抜ける (地図の無いページでダイヤル・カーソルが効かなくならないように)
    LaunchedEffect(current?.id) { vm.exitMapMode() }
    // ページを表示したとき (切り替え・最初の表示): 「表示したときにも出す」アナログは今の値と最大値を大きく出す
    LaunchedEffect(current?.id, editing) {
        if (editing) return@LaunchedEffect
        val page = current ?: return@LaunchedEffect
        delay(300) // めくり終わってから
        page.gauges.filter { it.style == GaugeStyle.ANALOG && it.design.tapPop && it.design.tapPopOnShow }
            .forEach { com.obdmeter.ui.gauges.TapPop.request(it.id.toString()) }
    }

    // 最後に表示していたページから始める (戻すまでは表示中のページを記録しない)
    var pageRestored by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        vm.pageToRestore()?.let { id ->
            val idx = shown.indexOfFirst { it.id == id }
            if (idx >= 0 && idx != pager.currentPage) {
                // 画面側のページ数が追いつくのを待ってから移動する
                withTimeoutOrNull(2000) { snapshotFlow { pager.pageCount }.first { it > idx } }
                pager.scrollToPage(idx)
            }
        }
        pageRestored = true
    }
    LaunchedEffect(current?.id, pageRestored) {
        if (pageRestored) vm.setActivePage(current?.id)
    }

    // ---- 上部バー (接続状態・接続ボタン・編集・ログ・設定) ----
    val topBar: @Composable (Modifier) -> Unit = { modifier ->
        Row(
            modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (editing && selecting) {
                Text("グループにするメーターをタップして選んでください (グループのメーターはまとめて選ばれます)",
                    color = GaugeColors.Peak, fontSize = 13.sp, modifier = Modifier.weight(1f),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            } else if (editing) {
                Text("レイアウト編集中: ドラッグで移動、◢ でサイズ変更、タップで設定、長押しでコピー。パッドで微調整、「一覧」で隠れたものも選べます",
                    color = GaugeColors.Accent, fontSize = 13.sp, modifier = Modifier.weight(1f),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                val canUndo by vm.canUndo.collectAsStateWithLifecycle()
                val canRedo by vm.canRedo.collectAsStateWithLifecycle()
                FilledTonalButton(onClick = { layoutMode = true }) { Text("レイアウトモード") }
                Spacer(Modifier.width(6.dp))
                OutlinedButton(onClick = { vm.undo() }, enabled = canUndo) { Text("元に戻す") }
                Spacer(Modifier.width(6.dp))
                OutlinedButton(onClick = { vm.redo() }, enabled = canRedo) { Text("やり直す") }
                Spacer(Modifier.width(6.dp))
                Box {
                    OutlinedButton(onClick = { gridMenu = true }) {
                        Text("グリッド " + (Layout.GRID_STEPS.firstOrNull { it.first == settings.gridStep }?.second ?: ""))
                    }
                    DropdownMenu(expanded = gridMenu, onDismissRequest = { gridMenu = false }) {
                        Layout.GRID_STEPS.forEach { (step, label) ->
                            DropdownMenuItem(
                                text = { Text((if (step == settings.gridStep) "✓ " else "    ") + label + "ごとに吸着") },
                                onClick = { vm.updateSettings { it.copy(gridStep = step) }; gridMenu = false },
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(onClick = { editing = false }) {
                    Icon(Icons.Default.Check, null); Spacer(Modifier.width(4.dp)); Text("完了")
                }
            } else {
                StatusIndicator(connection, rate, Modifier.weight(1f))
                val mode = if (settings.connectionType == ConnectionType.SIMULATOR) "SIM" else settings.usbAdapter.name
                Text(mode, color = GaugeColors.SubText, fontSize = 12.sp, modifier = Modifier.padding(end = 8.dp))
                if (connection is ConnectionState.Disconnected) {
                    FilledTonalButton(onClick = vm::connect) { Text("接続") }
                } else {
                    OutlinedButton(onClick = vm::disconnect) { Text("切断") }
                }
                // 車載の画面でも押しやすいよう大きめに
                val big = Modifier.padding(start = 6.dp).size(56.dp)
                IconButton(onClick = { editing = true }, big) { Icon(Icons.Default.Edit, "レイアウト編集", Modifier.size(32.dp)) }
                IconButton(onClick = { onNavigate(Screen.LOG) }, big) { Icon(Icons.AutoMirrored.Filled.List, "通信ログ", Modifier.size(32.dp)) }
                IconButton(onClick = { onNavigate(Screen.SETTINGS) }, big) { Icon(Icons.Default.Settings, "設定", Modifier.size(32.dp)) }
            }
        }
    }

    // ---- ダッシュボード (左右スワイプで切替。編集中はスワイプしない) ----
    // ページの画像を先に読んでおく (ページを切り替えたとき、背景が遅れて出ないように)
    val allImages = remember(shown) { com.obdmeter.data.BackupLogic.referencedImages(shown).toSet() }
    PreloadGaugeImages(allImages)

    val pagerContent: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier) {
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !editing) { page ->
            shown.getOrNull(page)?.let { d ->
                // 今表示しているページだけ、画面いっぱいの最大値を出せる (前もって組み立てたとなりのページは出さない)
                androidx.compose.runtime.CompositionLocalProvider(
                    com.obdmeter.ui.gauges.LocalPageActive provides (page == pager.settledPage),
                ) {
                DashboardCanvas(
                    dashboard = d,
                    onToggleGlow = { vm.togglePageGlow(d.id) },
                    values = values,
                    supported = supported,
                    catalog = catalog,
                    editing = editing,
                    onCommit = { g, x, y, w, h ->
                        vm.updateGauge(d.id, g.id) { it.copy(x = x, y = y, w = w, h = h) }
                    },
                    onTap = { g -> if (editing) settingsFor = g.id },
                    onCopy = { g ->
                        val group = Layout.groups(d.gauges)[g.layoutGroup]
                        if (group != null) vm.copyGauges(group) else vm.copyGauge(g)
                        toast(
                            (if (group != null) "グループ (${group.size} 個) を" else "") +
                                "コピーしました。下の「貼り付け」で、このページや別のページに貼り付けられます"
                        )
                    },
                    onCellAspect = vm::reportCellAspect,
                    onCellSize = vm::reportCellSize,
                    gridStep = settings.gridStep,
                    onMoveZ = { g, delta -> vm.moveZ(d.id, g.id, delta) },
                    onCommitMany = { placements -> vm.placeGauges(d.id, placements) },
                    selecting = selecting && d.id == current?.id,
                    selected = selected,
                    onToggleSelect = { g ->
                        // グループのメーターはグループごと選ぶ
                        val ids = Layout.groups(d.gauges)[g.layoutGroup]?.map { it.id }?.toSet() ?: setOf(g.id)
                        selected = if (g.id in selected) selected - ids else selected + ids
                    },
                    focused = if (editing && !selecting && d.id == current?.id) focusId else null,
                    onFocus = { g -> if (!selecting) focusId = g.id },
                    editHidden = if (editing) editHidden else emptySet(),
                )
                }
            }
        }
        // 最大値を更新したあと、画面いっぱいに大きく (編集中は出さない)
        if (!editing) com.obdmeter.ui.gauges.PeakPopOverlay(Modifier.matchParentSize())
        // 失火を検知したら画面の下にトースト (その時に検知した分だけ)
        MisfireToast(shown, Modifier.align(Alignment.BottomCenter))
        // 編集中: オブジェクト一覧と微調整パッド (メーターの上に重ねる。バーに重ならないよう上下に余白)
        if (editing && !selecting && current != null) {
            val focusGauge = current.gauges.firstOrNull { it.id == focusId }
            val inset = if (settings.alwaysShowToolbar || layoutMode) Modifier.padding(8.dp) else Modifier.padding(start = 8.dp, end = 8.dp, top = 64.dp, bottom = 64.dp)
            if (floatListOpen) {
                FloatListPanel(
                    gauges = current.gauges, catalog = catalog, checked = floatChecked,
                    onCheck = { g -> floatChecked = if (g.id in floatChecked) floatChecked - g.id else floatChecked + g.id },
                    onCheckAll = { all -> floatChecked = if (all) current.gauges.map { it.id }.toSet() else emptySet() },
                    onApply = { show, group -> vm.setFloatGroup(current.id, floatChecked, show, group) },
                    onClose = { floatListOpen = false; floatChecked = emptySet() },
                    modifier = inset.align(if (padLeft) Alignment.TopEnd else Alignment.TopStart),
                )
            } else if (listOpen) {
                GaugeListPanel(
                    gauges = current.gauges, catalog = catalog, focused = focusId, hidden = editHidden,
                    onSelect = { g -> focusId = g.id },
                    onToggleHidden = { g -> editHidden = if (g.id in editHidden) editHidden - g.id else editHidden + g.id },
                    onMoveZ = { g, delta -> vm.moveZ(current.id, g.id, delta) },
                    onSettings = { g -> focusId = g.id; settingsFor = g.id },
                    onClose = { listOpen = false; listChecked = emptySet() },
                    checked = listChecked,
                    onCheck = { g ->
                        // グループのメーターはグループごと選ぶ
                        val ids = Layout.groups(current.gauges)[g.layoutGroup]?.map { it.id }?.toSet() ?: setOf(g.id)
                        listChecked = if (g.id in listChecked) listChecked - ids else listChecked + ids
                    },
                    onGroup = {
                        vm.groupGauges(current.id, listChecked)
                        toast("${listChecked.size} 個をグループにしました")
                        listChecked = emptySet()
                    },
                    onUngroup = { vm.ungroupGauges(current.id, listChecked); listChecked = emptySet() },
                    onClearChecks = { listChecked = emptySet() },
                    modifier = inset.align(if (padLeft) Alignment.TopEnd else Alignment.TopStart),
                )
            }
            if (focusGauge != null) {
                FineTunePad(
                    gauge = focusGauge, catalog = catalog,
                    onNudge = { dx, dy, resize -> vm.nudgeGauge(current.id, focusGauge.id, dx, dy, resize) },
                    onPlace = { x, y, w, h -> vm.updateGauge(current.id, focusGauge.id) { it.copy(x = x, y = y, w = w, h = h) } },
                    onSettings = { settingsFor = focusGauge.id },
                    onSwapSide = { padLeft = !padLeft },
                    onClose = { focusId = null },
                    modifier = inset.align(if (padLeft) Alignment.CenterStart else Alignment.CenterEnd),
                )
            }
        }
        }
    }

    // ---- 下部: 編集ツールバー / ページ名タブ ----
    val bottomBar: @Composable (Modifier) -> Unit = { modifier ->
        if (editing) {
            Row(
                modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 編集中もページを切り替えられるように (別のページへの貼り付け用)
                if (shown.size > 1) {
                    IconButton(
                        onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } },
                        enabled = pager.currentPage > 0,
                    ) { Text("◀") }
                }
                // 長いページ名でボタンが押し出されないように、名前は 1 行で省略する
                Text(current?.name ?: "", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (current?.hidden == true) GaugeColors.SubText else Color.Unspecified,
                    modifier = Modifier.widthIn(max = 180.dp))
                if (current?.hidden == true) Text("(隠しページ)", color = GaugeColors.SubText, fontSize = 12.sp)
                if (shown.size > 1) {
                    IconButton(
                        onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                        enabled = pager.currentPage < shown.size - 1,
                    ) { Text("▶") }
                }
                if (current != null && !selecting) {
                    val hideAll = !current.hidden && dashboards.count { !it.hidden } <= 1
                    OutlinedButton(
                        onClick = {
                            if (hideAll) toast("ほかに出ているページが無いので隠せません")
                            else vm.setDashboardHidden(current.id, !current.hidden)
                        },
                    ) { Text(if (current.hidden) "隠すのをやめる" else "ページを隠す") }
                }
                Spacer(Modifier.weight(1f))
                if (selecting) {
                    val groupedSelected = current?.gauges?.any { it.id in selected && it.layoutGroup != null } == true
                    FilledTonalButton(
                        onClick = { current?.let { vm.groupGauges(it.id, selected) }; selecting = false; selected = emptySet() },
                        enabled = selected.size >= 2,
                    ) { Text("グループにする (${selected.size})") }
                    OutlinedButton(
                        onClick = { current?.let { vm.ungroupGauges(it.id, selected) }; selecting = false; selected = emptySet() },
                        enabled = groupedSelected,
                    ) { Text("グループ解除") }
                    OutlinedButton(onClick = { selecting = false; selected = emptySet() }) { Text("やめる") }
                } else {
                // 開いている一覧のボタンは塗りつぶしで表す (文字の長さを変えず、バーがはみ出さないように)
                val listShown = listOpen && !floatListOpen
                val onList = { listOpen = !listShown; floatListOpen = false }
                if (listShown) FilledTonalButton(onClick = onList) { Text("一覧") }
                else OutlinedButton(onClick = onList, enabled = current != null) { Text("一覧") }
                val onFloat = { floatListOpen = !floatListOpen; if (floatListOpen) listOpen = false }
                if (floatListOpen) FilledTonalButton(onClick = onFloat) { Text("フロート") }
                else OutlinedButton(onClick = onFloat, enabled = current != null) { Text("フロート") }
                OutlinedButton(onClick = { selecting = true; selected = emptySet() }, enabled = current != null) { Text("グループ") }
                if (clipboard != null) {
                    FilledTonalButton(onClick = { current?.let { vm.pasteGauge(it.id) } }, enabled = current != null) {
                        Text("貼り付け")
                    }
                }
                FilledTonalButton(onClick = { pickerFor = 0L }, enabled = current != null) {
                    Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("メーター追加")
                }
                Box {
                    OutlinedButton(onClick = { arrangeMenu = true }, enabled = current != null) { Text("並べ直す") }
                    DropdownMenu(expanded = arrangeMenu, onDismissRequest = { arrangeMenu = false }) {
                        (1..4).forEach { c ->
                            DropdownMenuItem(
                                text = { Text("$c 列で均等に並べる") },
                                onClick = { current?.let { vm.arrangeInGrid(it.id, c) }; arrangeMenu = false },
                            )
                        }
                    }
                }
                OutlinedButton(onClick = { onNavigate(Screen.EDIT) }) { Text("ページ管理") }
                }
            }
        } else if (shown.size > 1) {
            // ページが多い・名前が長いときは 1 行のまま横にスクロール (折り返してバーが高くなり、上のボタンを覆わないように)
            val tabScroll = rememberScrollState()
            BoxWithConstraints(modifier.fillMaxWidth()) {
                val boxW = constraints.maxWidth
                Row(
                    Modifier.widthIn(min = maxWidth).horizontalScroll(tabScroll).padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                shown.forEachIndexed { i, d ->
                    val selected = i == pager.currentPage
                    var tabX by remember { mutableStateOf(0 to 0) }
                    // 今のページのタブが見えるように寄せる
                    LaunchedEffect(selected, tabX) {
                        if (selected && tabX.second > 0) {
                            val (x, w) = tabX
                            val target = (x + w / 2 - boxW / 2).coerceIn(0, tabScroll.maxValue)
                            if (x < tabScroll.value || x + w > tabScroll.value + boxW) tabScroll.animateScrollTo(target)
                        }
                    }
                    Text(
                        d.name,
                        color = if (selected) GaugeColors.Text else GaugeColors.SubText,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 13.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .onGloballyPositioned { c -> tabX = c.positionInParent().x.toInt() to c.size.width }
                            .widthIn(max = 220.dp)
                            .padding(horizontal = 4.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) GaugeColors.CardBorder else Color.Transparent)
                            .clickable { scope.launch { pager.animateScrollToPage(i) } }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
                }
            }
        }
    }

    // 通常はメーターを全画面に出し、バーはボタンで呼び出す (編集中・「常に表示」設定のときは常に表示)
    // 編集中と完了後でメーターの大きさが変わらないよう、編集中もバーは上に重ねて表示する
    // (バーの分だけメーターの領域が縮むのは「常に表示」のときだけ。そのときは編集中も同じ)
    val barsPinned = settings.alwaysShowToolbar
    var barsShown by remember { mutableStateOf(false) }
    LaunchedEffect(barsShown, barsPinned) {
        if (barsShown && !barsPinned) {
            delay(6000)
            barsShown = false
        }
    }

    /**
     * レイアウトモードのメニュー: 動かせる小さな丸ボタン。タップでメニュー (元に戻す・一覧・グリッドなど)
     */
    @Composable
    fun LayoutModeMenu() {
        var pos by remember { mutableStateOf(Offset.Zero) }
        var open by remember { mutableStateOf(false) }
        val canUndo by vm.canUndo.collectAsStateWithLifecycle()
        val canRedo by vm.canRedo.collectAsStateWithLifecycle()
        Box(
            Modifier.padding(12.dp)
                .offset { IntOffset(pos.x.roundToInt(), pos.y.roundToInt()) }
                .zIndex(10f),
        ) {
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(26.dp))
                    .background(GaugeColors.Accent.copy(alpha = 0.85f))
                    .border(2.dp, GaugeColors.Background.copy(alpha = 0.6f), RoundedCornerShape(26.dp))
                    .pointerInput(Unit) {
                        detectDragGestures { change, amount -> change.consume(); pos += amount }
                    }
                    .clickable { open = true },
                contentAlignment = Alignment.Center,
            ) { Text("配置", color = GaugeColors.Background, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text("元に戻す") }, enabled = canUndo, onClick = { vm.undo() })
                DropdownMenuItem(text = { Text("やり直す") }, enabled = canRedo, onClick = { vm.redo() })
                DropdownMenuItem(
                    text = { Text((if (listOpen && !floatListOpen) "✓ " else "") + "一覧") },
                    onClick = { listOpen = !(listOpen && !floatListOpen); floatListOpen = false; open = false },
                )
                DropdownMenuItem(
                    text = { Text((if (floatListOpen) "✓ " else "") + "フロート") },
                    onClick = { floatListOpen = !floatListOpen; if (floatListOpen) listOpen = false; open = false },
                )
                DropdownMenuItem(
                    text = { Text("グリッド: " + (Layout.GRID_STEPS.firstOrNull { it.first == settings.gridStep }?.second ?: "") + " (タップで切替)") },
                    onClick = {
                        val steps = Layout.GRID_STEPS.map { it.first }
                        val next = steps[(steps.indexOf(settings.gridStep) + 1).mod(steps.size)]
                        vm.updateSettings { it.copy(gridStep = next) }
                    },
                )
                DropdownMenuItem(text = { Text("メーター追加") }, enabled = current != null, onClick = { pickerFor = 0L; open = false })
                DropdownMenuItem(text = { Text("通常の編集に戻る") }, onClick = { layoutMode = false; open = false })
                DropdownMenuItem(text = { Text("編集を完了") }, onClick = { layoutMode = false; editing = false; open = false })
            }
        }
    }

    val inLayoutMode = editing && layoutMode
    if (barsPinned) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                // レイアウトモードでも、メーターの大きさが変わらないようバーの場所は空けておく (見えなくして触れないように)
                Box { topBar(if (inLayoutMode) Modifier.alpha(0f) else Modifier); if (inLayoutMode) BlockTouches(Modifier.matchParentSize()) }
                pagerContent(Modifier.weight(1f).fillMaxWidth())
                Box { bottomBar(if (inLayoutMode) Modifier.alpha(0f) else Modifier); if (inLayoutMode) BlockTouches(Modifier.matchParentSize()) }
            }
            if (inLayoutMode) LayoutModeMenu()
        }
    } else {
        Box(Modifier.fillMaxSize()) {
            pagerContent(Modifier.fillMaxSize())
            if (inLayoutMode) {
                LayoutModeMenu()
            } else if (editing) {
                // 背景だけの部分は触れても下のメーターに届く (ボタンだけが反応する)
                topBar(Modifier.align(Alignment.TopCenter).background(GaugeColors.Background.copy(alpha = 0.8f)))
                bottomBar(Modifier.align(Alignment.BottomCenter).background(GaugeColors.Background.copy(alpha = 0.8f)))
            } else if (barsShown) {
                // 画面のどこかをタップしたら閉じる
                Box(Modifier.fillMaxSize().clickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null,
                ) { barsShown = false })
                topBar(Modifier.align(Alignment.TopCenter).background(GaugeColors.Background.copy(alpha = 0.92f)))
                bottomBar(Modifier.align(Alignment.BottomCenter).background(GaugeColors.Background.copy(alpha = 0.92f)))
            } else {
                MenuButton(connection, Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 20.dp)) { barsShown = true }
            }
        }
    }

    // ---- メーターのデザイン編集 (全画面) ----
    val gaugeInSettings = current?.gauges?.firstOrNull { it.id == settingsFor }
    if (current != null && gaugeInSettings != null) {
        GaugeSettingsDialog(
            vm = vm,
            gauge = gaugeInSettings,
            catalog = catalog,
            supported = supported,
            liveValue = values[gaugeInSettings.pidKey],
            historySlot = HistorySlot.of(current.id, gaugeInSettings.id),
            onChange = { updated -> vm.updateGauge(current.id, updated.id) { updated } },
            onBringToFront = { vm.bringToFront(current.id, gaugeInSettings.id) },
            onMoveZ = { delta -> vm.moveZ(current.id, gaugeInSettings.id, delta) },
            onDelete = { vm.removeGauge(current.id, gaugeInSettings.id); settingsFor = null; focusId = null },
            groupSize = Layout.groups(current.gauges)[gaugeInSettings.layoutGroup]?.size ?: 1,
            onCreateCustomPid = { settingsFor = null; onCreateCustomPid() },
            onDismiss = { settingsFor = null },
        )
    } else if (settingsFor != null && current?.gauges?.none { it.id == settingsFor } == true) {
        LaunchedEffect(settingsFor) { settingsFor = null }
    }

    // ---- メーター追加: 項目選択 ----
    if (current != null && pickerFor != null) {
        ItemPickerDialog(
            catalog = catalog,
            supported = supported,
            onPick = { def ->
                // 空いている場所に置く。位置と大きさはドラッグで調整してもらう
                vm.addGauge(current.id, def.key, defaultStyleFor(def))
                if (!editing) editing = true
                pickerFor = null
            },
            onCreateCustom = { pickerFor = null; onCreateCustomPid() },
            onDismiss = { pickerFor = null },
        )
    }
}

/** 通常時に右上に出す小さなボタン。接続状態の色の点付き。タップでバーを呼び出す */
@Composable
private fun MenuButton(state: ConnectionState, modifier: Modifier, onClick: () -> Unit) {
    val dot = statusColor(state)
    Box(
        modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(GaugeColors.Card.copy(alpha = 0.55f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Default.MoreVert, "メニュー", Modifier.size(34.dp), tint = GaugeColors.Text.copy(alpha = 0.8f))
        Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(12.dp).clip(CircleShape).background(dot))
    }
}

/** 折れ線グラフの項目 (先頭はメーターの項目、続いて追加した項目) */
fun chartSeries(g: GaugeConfig, def: PidDef, values: Map<String, Double>, catalog: PidCatalog?): List<ChartSeries> =
    listOf(ChartSeries(def, values[def.key] ?: g.fallbackKey?.let { values[it] }, g.isRightAxis(0, def.key),
        g.itemOverrides[g.pidKey]?.color?.let { androidx.compose.ui.graphics.Color(it) }, g.axisNo(0, def.key))) +
        g.chartKeys.mapIndexedNotNull { j, k ->
            catalog?.get(k)?.let { base ->
                // 表示名を変えてあればその名前で出す。値テーブルは項目ごとの範囲・警告値・桁数も使う
                val ov = if (g.style == com.obdmeter.data.GaugeStyle.TABLE || g.style == com.obdmeter.data.GaugeStyle.CHART) g.itemOverrides[k] else null
                val named = g.itemLabels[k]?.takeIf { it.isNotBlank() }?.let { base.copy(shortName = it) } ?: base
                val def2 = ov?.applyTo(named) ?: named
                ChartSeries(def2, values[base.key], g.isRightAxis(j + 1, k), ov?.color?.let { androidx.compose.ui.graphics.Color(it) }, g.axisNo(j + 1, k))
            }
        }

/** 接続状態を表す色 (ダッシュボードとフロート表示の点) */
fun statusColor(state: ConnectionState): Color = when (state) {
    ConnectionState.Disconnected -> GaugeColors.SubText
    is ConnectionState.Connecting -> Color(0xFFFFC107)
    is ConnectionState.Connected -> Color(0xFF4CAF50)
    is ConnectionState.WaitingForVehicle -> Color(0xFF64B5F6)
    is ConnectionState.Error -> GaugeColors.Warn
}

fun defaultStyleFor(def: PidDef): GaugeStyle = when (def.key) {
    com.obdmeter.core.DeviceItems.BUTTON -> GaugeStyle.BUTTON
    com.obdmeter.core.DeviceItems.IMAGE -> GaugeStyle.IMAGE
    com.obdmeter.core.DeviceItems.MAP -> GaugeStyle.MAP
    com.obdmeter.core.DeviceItems.MISFIRE_LOG, com.obdmeter.core.DeviceItems.MISFIRE_LOG_LIFE -> GaugeStyle.LAMP
    "RPM", "SPEED", "LOAD", "THROTTLE", "PEDAL", "BOOST", "TIMING" -> GaugeStyle.ANALOG
    "STFT1", "STFT2", "LTFT1", "LTFT2", "FUEL_LEVEL", "COOLANT", "OIL_TEMP" -> GaugeStyle.BAR
    else -> GaugeStyle.DIGITAL
}

@Composable
private fun StatusIndicator(state: ConnectionState, rate: Double, modifier: Modifier = Modifier) {
    val (color, text) = when (state) {
        ConnectionState.Disconnected -> GaugeColors.SubText to "未接続"
        is ConnectionState.Connecting -> Color(0xFFFFC107) to state.message
        is ConnectionState.Connected -> if (state.ignitionOff) {
            Color(0xFF4CAF50) to "接続中 (イグニッション OFF: エンジンの値は ON で表示)"
        } else {
            Color(0xFF4CAF50) to "接続中  %.1f PID/s".format(rate)
        }
        is ConnectionState.WaitingForVehicle -> Color(0xFF64B5F6) to (
            "車両の応答待ち (イグニッション ON で自動開始)" +
                (state.voltage?.let { "  バッテリー %.1fV".format(it) } ?: "")
            )
        is ConnectionState.Error -> GaugeColors.Warn to (state.message + if (state.retrying) "  (再接続待ち)" else "")
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(text, color = GaugeColors.Text, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * メーターを [Layout.COLS] × [Layout.ROWS] のマス目に配置して描く。
 * 編集モードでは、ドラッグで移動、右下のつまみでサイズ変更 (マス目に吸着)、タップで設定。
 */
@Composable
private fun DashboardCanvas(
    dashboard: Dashboard,
    values: Map<String, Double>,
    supported: Set<Int>?,
    catalog: PidCatalog,
    editing: Boolean,
    onCommit: (GaugeConfig, Int, Int, Int, Int) -> Unit,
    onTap: (GaugeConfig) -> Unit,
    onCopy: (GaugeConfig) -> Unit = {},
    onCellAspect: (Float) -> Unit = {},
    onCellSize: (Float, Float) -> Unit = { _, _ -> },
    /** 移動・大きさ変更の吸着の間隔 (単位) */
    gridStep: Int = Layout.SCALE,
    /** 重なり順を変える (編集中の ▲ ▼ ボタン) */
    onMoveZ: (GaugeConfig, Int) -> Unit = { _, _ -> },
    /** グループの移動・大きさ変更の確定 (メーター id → x, y, w, h) */
    onCommitMany: (Map<Long, IntArray>) -> Unit = {},
    /** グループにするメーターを選んでいる */
    selecting: Boolean = false,
    selected: Set<Long> = emptySet(),
    onToggleSelect: (GaugeConfig) -> Unit = {},
    /** ボタン: このページの発光の ON / OFF */
    onToggleGlow: () -> Unit = {},
    /** 微調整中のメーター (枠で囲む。隠れていても枠は見える) */
    focused: Long? = null,
    /** ドラッグ・大きさ変更を終えたメーター (微調整の対象にする) */
    onFocus: (GaugeConfig) -> Unit = {},
    /** 編集中だけ一時的に隠すメーター */
    editHidden: Set<Long> = emptySet(),
) {
    // メーターごとのピーク値リセット回数 (長押しで増やす)
    val peakResets = remember { mutableStateMapOf<Long, Int>() }
    // 失火履歴のランプをタップしたら、増えた気筒と時刻を出す
    var misfirePopup by remember { mutableStateOf<GaugeConfig?>(null) }
    // 配置のグループと、グループをドラッグ中の移動量・大きさ変更量 (px)
    val groups = remember(dashboard.gauges) { Layout.groups(dashboard.gauges) }
    var groupMove by remember { mutableStateOf<Pair<Long, Offset>?>(null) }
    var groupResize by remember { mutableStateOf<Pair<Long, Offset>?>(null) }
    // 指を離してから保存が反映されるまでの間、元の位置に戻って見えないよう保持する
    var groupPending by remember { mutableStateOf<Map<Long, IntArray>?>(null) }
    LaunchedEffect(dashboard.gauges) { groupPending = null }
    // ページからはみ出した部分は切り取る (隣のページに映らないように)
    Box(Modifier.fillMaxSize().clipToBounds()) {
    // ページの背景 (色・柄・画像)。メーターは必ずこの上に描く
    PageBackgroundView(dashboard.background, Modifier.matchParentSize())
    misfirePopup?.let { g -> MisfireLogDialog(g) { misfirePopup = null } }
    val gaugesNow by rememberUpdatedState(dashboard.gauges)
    val foreground = dashboard.foreground()
    // タップの受け取りは作り直さないので、最新の処理を呼ぶ
    val toggleGlowNow by rememberUpdatedState(onToggleGlow)
    var cellPx by remember { mutableStateOf(0f to 0f) }
    BoxWithConstraints(Modifier.fillMaxSize().padding(4.dp).then(
        if (editing) Modifier
        else Modifier.pointerInput("view") {
            // 通常表示中: タップでボタンを押す・長押しでピーク値をリセット。
            // 背景の無いメーターが前に重なっていても、見えている部分 (カード・文字盤・ランプなど) があるメーターを優先する
            fun hit(p: Offset): GaugeConfig? = viewHit(gaugesNow, p, cellPx.first, cellPx.second, 2.dp.toPx(), 6.dp.toPx())
            detectTapGestures(
                onTap = { p ->
                    val g = hit(p)
                    if (g?.style == GaugeStyle.BUTTON) com.obdmeter.ui.gauges.ButtonActions.press(g) { toggleGlowNow() }
                    else if (g != null && com.obdmeter.core.DeviceItems.isMisfireLog(g.pidKey)) misfirePopup = g
                    // 地図: ズーム・傾きのボタンを出す
                    else if (g?.style == GaugeStyle.MAP) com.obdmeter.ui.gauges.MapControls.show(g.id.toString())
                    // アナログ: 今の値と最大値を大きく出す
                    else if (g?.style == GaugeStyle.ANALOG && g.design.tapPop) com.obdmeter.ui.gauges.TapPop.request(g.id.toString())
                },
                onLongPress = { p -> hit(p)?.let { g -> peakResets[g.id] = (peakResets[g.id] ?: 0) + 1 } },
            )
        }
    )) {
        val cellW = maxWidth / Layout.COLS
        val cellH = maxHeight / Layout.ROWS
        val density = LocalDensity.current
        val cellWPx = with(density) { cellW.toPx() }
        val cellHPx = with(density) { cellH.toPx() }
        SideEffect { cellPx = cellWPx to cellHPx }
        LaunchedEffect(cellWPx, cellHPx) {
            if (cellHPx > 0f) onCellAspect(cellWPx / cellHPx)
            onCellSize(cellW.value, cellH.value)
        }

        if (editing) {
            // マス目のガイド
            Canvas(Modifier.fillMaxSize()) {
                // 吸着の間隔ごとに点を打つ (点が詰まりすぎるときは間引く)。1 マスごとの点は少し大きく
                var step = gridStep.coerceAtLeast(1)
                while (step * cellWPx < 6f && step < Layout.COLS) step *= 2
                for (x in 0..Layout.COLS step step) for (y in 0..Layout.ROWS step step) {
                    val major = x % Layout.SCALE == 0 && y % Layout.SCALE == 0
                    drawCircle(GaugeColors.CardBorder, if (major) 2f else 1.2f, Offset(x * cellWPx, y * cellHPx))
                }
            }
        }

        if (dashboard.gauges.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    if (editing) "下の「メーター追加」から追加してください"
                    else "メーターがありません。右上の鉛筆ボタンから追加してください",
                    color = GaugeColors.SubText,
                )
            }
        }

        /** グループをドラッグ中 (または確定待ち) の各メーターの配置 */
        fun groupPreview(): Map<Long, IntArray> {
            groupPending?.let { return it }
            groupMove?.let { (gid, o) ->
                val members = groups[gid] ?: return emptyMap()
                val b = Layout.bounds(members)
                val dx = if (o.x != 0f) Layout.snap(b[0] + (o.x / cellWPx).roundToInt(), gridStep) - b[0] else 0
                val dy = if (o.y != 0f) Layout.snap(b[1] + (o.y / cellHPx).roundToInt(), gridStep) - b[1] else 0
                return Layout.moveGroup(members, dx, dy)
            }
            groupResize?.let { (gid, o) ->
                val members = groups[gid] ?: return emptyMap()
                val b = Layout.bounds(members)
                val nw = if (o.x != 0f) Layout.snap(b[0] + b[2] + (o.x / cellWPx).roundToInt(), gridStep) - b[0] else b[2]
                val nh = if (o.y != 0f) Layout.snap(b[1] + b[3] + (o.y / cellHPx).roundToInt(), gridStep) - b[1] else b[3]
                return Layout.resizeGroup(members, nw, nh)
            }
            return emptyMap()
        }
        val preview = groupPreview()
        fun commitGroup() {
            val p = groupPreview()
            groupMove = null; groupResize = null
            val changed = p.filter { (id, r) ->
                dashboard.gauges.firstOrNull { it.id == id }?.let { g -> g.x != r[0] || g.y != r[1] || g.w != r[2] || g.h != r[3] } == true
            }
            if (changed.isNotEmpty()) { groupPending = p; onCommitMany(changed) }
        }

        dashboard.gauges.forEachIndexed { zi, g ->
            if (g.id in editHidden) return@forEachIndexed
            key(g.id) {
                // 発光 OFF のページでは、発光 OFF 用のデザインがあればそちらで描く
                val gv = g.forGlow(dashboard.glowOff)
                val def = gv.resolvedDef(catalog)
                val gid = g.layoutGroup?.takeIf { it in groups }
                val needle = remember(g.id) { androidx.compose.runtime.mutableFloatStateOf(0f) }
                GaugeOnGrid(
                    gauge = g,
                    cellWPx = cellWPx,
                    cellHPx = cellHPx,
                    editing = editing,
                    onCommit = { cg, x, y, w, h -> onCommit(cg, x, y, w, h); onFocus(cg) },
                    onTap = onTap,
                    onLongPress = { peakResets[g.id] = (peakResets[g.id] ?: 0) + 1 },
                    onCopy = onCopy,
                    grouped = gid != null,
                    override = preview[g.id],
                    onGroupDrag = { d -> if (gid != null) groupMove = gid to ((groupMove?.second ?: Offset.Zero) + d) },
                    onGroupDragEnd = { commitGroup(); onFocus(g) },
                    onGroupDragCancel = { groupMove = null },
                    selecting = selecting,
                    selected = g.id in selected,
                    onToggleSelect = onToggleSelect,
                    gridStep = gridStep,
                    onMoveZ = onMoveZ,
                    // 重なり順はリストの順番。描く順を明示して、並べ替えたらすぐ反映されるようにする
                    zOrder = zi.toFloat(),
                    // アナログの針は、ほかのメーター (中に重ねて置いたものも) より手前に描く
                    // (グループにするメーターを選んでいる間は、選んだ印が隠れないよう針もメーターと一緒に描く)
                    // 「針をメーターと同じ重なり順に描く」にしたメーターは、針もメーター本体と一緒に描く
                    overlay = if (g.style == GaugeStyle.ANALOG && def != null && !(editing && selecting) && !g.design.needleSameZ) {
                        { GaugeView(gv, def, values, supported, layer = com.obdmeter.ui.gauges.GaugeLayer.NEEDLE, needleState = needle, glowOff = dashboard.glowOff, foreground = foreground) }
                    } else null,
                ) {
                    GaugeView(gv, def, values, supported, peakResets[g.id] ?: 0, catalog = catalog, interactive = !editing,
                        historySlot = HistorySlot.of(dashboard.id, g.id),
                        layer = if (g.style == GaugeStyle.ANALOG && !(editing && selecting) && !g.design.needleSameZ) com.obdmeter.ui.gauges.GaugeLayer.BODY
                            else com.obdmeter.ui.gauges.GaugeLayer.ALL,
                        needleState = needle, glowOff = dashboard.glowOff, foreground = foreground, popsOnTop = !editing)
                }
            }
        }

        // メーターいっぱいに大きく出す表示 (タップ・最大値の更新): どのメーター・針よりも手前に描く
        if (!editing) dashboard.gauges.forEach { g ->
            val pop = com.obdmeter.ui.gauges.CardPops.states[g.id.toString()] ?: return@forEach
            key("pop", g.id) {
                val r = preview[g.id] ?: intArrayOf(g.x, g.y, g.w, g.h)
                Box(
                    Modifier.zIndex(NEEDLE_Z + 1f)
                        .offset(with(density) { (r[0] * cellWPx).toDp() }, with(density) { (r[1] * cellHPx).toDp() })
                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                        .size(with(density) { (r[2] * cellWPx).toDp() }, with(density) { (r[3] * cellHPx).toDp() })
                        // メーター本体と同じ余白 (枠 3dp + カードの中 2dp / カードありは 8dp)
                        .padding(3.dp).padding(if (g.design.showCard) 8.dp else 2.dp)
                ) {
                    com.obdmeter.ui.gauges.PeakPopText(pop.text, pop.unit, null, pop.color, pop.font, pop.visible, Modifier.fillMaxSize(), pop.bg, sub = pop.sub)
                }
            }
        }

        // 微調整中のメーターの枠 (一番手前に描く。触っても下に届く)
        dashboard.gauges.firstOrNull { it.id == focused }?.let { g ->
            val r = preview[g.id] ?: intArrayOf(g.x, g.y, g.w, g.h)
            val ox = with(density) { (r[0] * cellWPx).toDp() }
            val oy = with(density) { (r[1] * cellHPx).toDp() }
            Canvas(
                Modifier.zIndex(NEEDLE_Z + 2f).offset(ox, oy).wrapContentSize(Alignment.TopStart, unbounded = true)
                    .size(with(density) { (r[2] * cellWPx).toDp() }, with(density) { (r[3] * cellHPx).toDp() })
            ) {
                drawRect(GaugeColors.Accent, style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
                drawRect(GaugeColors.Accent.copy(alpha = 0.08f))
            }
        }

        // グループの囲み (点線) と、グループの大きさ変更のつまみ
        if (editing && !selecting) {
            groups.forEach { (gid, members) ->
                key("group", gid) {
                    val b = members.map { m -> preview[m.id] ?: intArrayOf(m.x, m.y, m.w, m.h) }.let { rs ->
                        val x0 = rs.minOf { it[0] }; val y0 = rs.minOf { it[1] }
                        intArrayOf(x0, y0, rs.maxOf { it[0] + it[2] } - x0, rs.maxOf { it[1] + it[3] } - y0)
                    }
                    val active = groupMove?.first == gid || groupResize?.first == gid
                    val commitNow by rememberUpdatedState({ commitGroup() })
                    val ox = with(density) { (b[0] * cellWPx).toDp() }
                    val oy = with(density) { (b[1] * cellHPx).toDp() }
                    val ow = with(density) { (b[2] * cellWPx).toDp() }
                    val oh = with(density) { (b[3] * cellHPx).toDp() }
                    val pageW = with(density) { (Layout.COLS * cellWPx).toDp() }
                    val pageH = with(density) { (Layout.ROWS * cellHPx).toDp() }
                    // 点線の囲みはメーターの後ろに描く (メーターの操作の邪魔をしない)
                    Canvas(Modifier.zIndex(-1f).offset(ox, oy).wrapContentSize(Alignment.TopStart, unbounded = true).size(ow, oh)) {
                        drawRoundRect(
                            if (active) GaugeColors.Warn else GaugeColors.Peak,
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(
                                2.dp.toPx(),
                                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                            ),
                        )
                    }
                    // 右上: グループの印 (▲▼ ボタンと重ならないよう、囲みの上の辺に載せる)
                    Box(
                        Modifier.zIndex(NEEDLE_Z + 1f).offset(ox, oy).wrapContentSize(Alignment.TopStart, unbounded = true)
                            .size(minOf(ow, pageW - ox), 0.dp).wrapContentSize(Alignment.TopEnd, unbounded = true)
                    ) {
                        Box(
                            Modifier.offset(x = (-44).dp, y = (-9).dp).clip(RoundedCornerShape(11.dp))
                                .background(GaugeColors.Peak).padding(horizontal = 6.dp, vertical = 2.dp),
                        ) { Text("グループ", color = GaugeColors.Background, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                    // 右下: グループの大きさ変更のつまみ
                    Box(
                        Modifier
                            .zIndex(NEEDLE_Z + 1f)
                            // ページの外にはみ出していても、つまみはページ内の見える角に置く
                            .offset(minOf(ox + ow, pageW) - 40.dp, minOf(oy + oh, pageH) - 40.dp)
                            .size(40.dp)
                            .pointerInput(gid) {
                                detectDragGestures(
                                    onDragEnd = { commitNow() },
                                    onDragCancel = { groupResize = null },
                                ) { change, amount ->
                                    change.consume()
                                    // 大きさの上限・下限を超えた分は貯めない (戻すとすぐ小さくなるように)
                                    val o = (groupResize?.second ?: Offset.Zero) + amount
                                    val mb = Layout.bounds(members)
                                    groupResize = gid to Offset(
                                        o.x.coerceIn((Layout.MIN_SIZE - mb[2]) * cellWPx, (Layout.widthRange.last - mb[2]) * cellWPx),
                                        o.y.coerceIn((Layout.MIN_SIZE - mb[3]) * cellHPx, (Layout.heightRange.last - mb[3]) * cellHPx),
                                    )
                                }
                            },
                        contentAlignment = Alignment.BottomEnd,
                    ) {
                        Canvas(Modifier.size(28.dp).padding(3.dp)) {
                            val path = androidx.compose.ui.graphics.Path().apply {
                                moveTo(size.width, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close()
                            }
                            drawPath(path, GaugeColors.Peak)
                        }
                    }
                }
            }
        }
    }
    }
}

/** アナログの針の層の描く順番 (どのメーターよりも手前) */
private const val NEEDLE_Z = 100_000f

/** メーター 1 つ (アプリのダッシュボードとフロート表示で共通) */
@Composable
fun GaugeView(
    g: GaugeConfig,
    def: PidDef?,
    values: Map<String, Double>,
    supported: Set<Int>?,
    peakResetKey: Int = 0,
    /** true = 四角いカードの背景を描かない (フロート表示で背景を透過させる) */
    noCard: Boolean = false,
    /** 折れ線グラフの追加項目を探すのに使う */
    catalog: PidCatalog? = null,
    /** 折れ線グラフをドラッグで操作できるか */
    interactive: Boolean = false,
    /** 折れ線グラフの記録の置き場所 ([HistorySlot]) */
    historySlot: String? = null,
    /** 描く部分 (アナログの針を別の層にして、ほかのメーターより手前に出すとき) */
    layer: com.obdmeter.ui.gauges.GaugeLayer = com.obdmeter.ui.gauges.GaugeLayer.ALL,
    needleState: androidx.compose.runtime.MutableFloatState? = null,
    /** ページの発光を止めている (ボタン)。メーターの発光の設定値はそのまま、描くときだけ 0 にする */
    glowOff: Boolean = false,
    /** ページの前景色 (発光の ON / OFF ボタンで設定。色, 変える部分)。null = 各メーターの色のまま */
    foreground: Pair<Color, Set<com.obdmeter.data.ColorPart>>? = null,
    /** 大きく出す表示をほかのメーターより手前の層に描く (ダッシュボード) */
    popsOnTop: Boolean = false,
) {
    if (def != null) {
        GaugeCard(
            def = def,
            // メインの値が無いときは代替項目の値を出す (イグニッション OFF 時など)
            // 接続時のスイープ中は、目盛りの範囲を振る
            value = sweepValue(g, def) ?: values[def.key] ?: g.fallbackKey?.let { values[it] },
            style = g.style,
            unsupported = isUnsupported(def, supported) && g.fallbackKey == null,
            look = g.look(def).let { if (noCard) it.copy(showCard = false) else it }
                .let { if (glowOff) it.copy(glow = 0f, scaleGlow = 0f, needleGlow = 0f, imageGlow = 0f) else it }
                .let { l -> if (foreground != null && g.style != GaugeStyle.BUTTON) l.withForeground(foreground.first, foreground.second, g.style) else l },
            // 発光の ON / OFF ボタンは、発光している間ずっと点灯
            buttonOn = if (g.style == GaugeStyle.BUTTON && g.design.buttonAction == com.obdmeter.data.ButtonAction.TOGGLE_GLOW) !glowOff else null,
            modifier = Modifier.fillMaxSize(),
            peakResetKey = peakResetKey,
            peakKey = g.id.toString(),
            // 「エンジン停止中は最大値を記録しない」: 回転数が読めていて 400 rpm 以上のときだけ記録する
            // スイープ中は記録しない
            peakAllowed = com.obdmeter.ui.gauges.Sweep.progress == null && (!(g.design.showPeak && g.design.peakEngineRunningOnly) ||
                (values[com.obdmeter.data.ReadPlan.engineRpmKey(g.pidKey)]?.let { it >= com.obdmeter.core.BmwItems.ENGINE_RUNNING_RPM } == true)),
            series = if (g.style == GaugeStyle.CHART || g.style == GaugeStyle.TABLE || g.style == GaugeStyle.MONITOR) chartSeries(g, def, values, catalog) else emptyList(),
            interactive = interactive,
            historySlot = historySlot,
            layer = layer,
            needleState = needleState,
            popsOnTop = popsOnTop && layer != com.obdmeter.ui.gauges.GaugeLayer.NEEDLE,
        )
    } else if (layer != com.obdmeter.ui.gauges.GaugeLayer.NEEDLE) {
        // 削除されたカスタム PID など
        Box(
            Modifier.fillMaxSize().background(GaugeColors.Card, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) { Text("項目が見つかりません\n(${g.pidKey})", color = GaugeColors.SubText, fontSize = 12.sp) }
    }
}

@Composable
private fun GaugeOnGrid(
    gauge: GaugeConfig,
    cellWPx: Float,
    cellHPx: Float,
    editing: Boolean,
    onCommit: (GaugeConfig, Int, Int, Int, Int) -> Unit,
    onTap: (GaugeConfig) -> Unit,
    onLongPress: () -> Unit,
    onCopy: (GaugeConfig) -> Unit = {},
    /** 配置のグループに入っている (ドラッグでグループごと動かす。個別の大きさ変更はしない) */
    grouped: Boolean = false,
    /** グループのドラッグ中などに外から決まる配置 */
    override: IntArray? = null,
    onGroupDrag: (Offset) -> Unit = {},
    onGroupDragEnd: () -> Unit = {},
    onGroupDragCancel: () -> Unit = {},
    selecting: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: (GaugeConfig) -> Unit = {},
    /** ほかのメーターより手前に重ねて描くもの (アナログの針)。触っても下のメーターに届く */
    overlay: (@Composable () -> Unit)? = null,
    /** 移動・大きさ変更の吸着の間隔 (単位) */
    gridStep: Int = Layout.SCALE,
    /** 重なり順を変える (編集中の ▲ ▼ ボタン)。+MAX = 最前面、MIN = 最背面 */
    onMoveZ: (GaugeConfig, Int) -> Unit = { _, _ -> },
    /** 描く順番 (大きいほど手前) */
    zOrder: Float = 0f,
    content: @Composable () -> Unit,
) {
    val isGrouped by rememberUpdatedState(grouped)
    val groupDrag by rememberUpdatedState(onGroupDrag)
    val groupDragEnd by rememberUpdatedState(onGroupDragEnd)
    val groupDragCancel by rememberUpdatedState(onGroupDragCancel)
    val toggleSelect by rememberUpdatedState(onToggleSelect)
    val moveZ by rememberUpdatedState(onMoveZ)
    val g by rememberUpdatedState(gauge)
    // ドラッグ中の累積移動量 (px)
    var move by remember { mutableStateOf(Offset.Zero) }
    var resize by remember { mutableStateOf(Offset.Zero) }
    // 指を離してから保存が反映されるまでの間、元の位置に戻って見えないよう保持する
    var pending by remember { mutableStateOf<IntArray?>(null) }
    LaunchedEffect(gauge.x, gauge.y, gauge.w, gauge.h) { pending = null }

    fun preview(): IntArray {
        override?.let { return it }
        pending?.let { return it }
        // 動かした・大きさを変えた向きだけ、グリッドの間隔 [gridStep] に吸着させる
        val x = if (move.x != 0f) Layout.snap(g.x + (move.x / cellWPx).roundToInt(), gridStep) else g.x
        val y = if (move.y != 0f) Layout.snap(g.y + (move.y / cellHPx).roundToInt(), gridStep) else g.y
        val w = if (resize.x != 0f) Layout.snap(g.x + g.w + (resize.x / cellWPx).roundToInt(), gridStep) - g.x else g.w
        val h = if (resize.y != 0f) Layout.snap(g.y + g.h + (resize.y / cellHPx).roundToInt(), gridStep) - g.y else g.h
        // ページの外へのはみ出しも可 (つかめるよう、少なくとも 1 マスはページ内に残す)
        return Layout.clampPlacement(x, y, w, h)
    }

    val r = preview()
    val density = LocalDensity.current
    val dragging = move != Offset.Zero || resize != Offset.Zero || override != null
    // メーターのうちページ内に見えている部分の右端・下端 (メーターの中の座標。▲▼ とつまみをここに置く)
    val visRight = with(density) { ((minOf(r[0] + r[2], Layout.COLS) - maxOf(r[0], 0)).coerceAtLeast(1) * cellWPx + (maxOf(r[0], 0) - r[0]) * cellWPx).toDp() } - 6.dp
    val visBottom = with(density) { ((minOf(r[1] + r[3], Layout.ROWS) - r[1]) * cellHPx).toDp() } - 6.dp
    val visTop = with(density) { (maxOf(0, -r[1]) * cellHPx).toDp() }

    // 手前の層 (アナログの針)。同じ位置・大きさで、ほかのメーターより上に重ねる
    overlay?.let { o ->
        Box(
            Modifier
                .zIndex(NEEDLE_Z)
                .offset(with(density) { (r[0] * cellWPx).toDp() }, with(density) { (r[1] * cellHPx).toDp() })
                // ページより大きいメーターも、その大きさのまま置く (size だけだとページの大きさに縮められてしまう)
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .size(with(density) { (r[2] * cellWPx).toDp() }, with(density) { (r[3] * cellHPx).toDp() })
                .padding(3.dp)
        ) { o() }
    }

    Box(
        Modifier
            .zIndex(zOrder)
            .offset(with(density) { (r[0] * cellWPx).toDp() }, with(density) { (r[1] * cellHPx).toDp() })
            // ページより大きいメーターも、その大きさのまま置く (size だけだとページの大きさに縮められてしまう)
            .wrapContentSize(Alignment.TopStart, unbounded = true)
            .size(with(density) { (r[2] * cellWPx).toDp() }, with(density) { (r[3] * cellHPx).toDp() })
            .padding(3.dp)
            .then(
                if (editing && selecting) Modifier
                    // グループにするメーターを選ぶ
                    .border(if (selected) 4.dp else 2.dp, if (selected) GaugeColors.Peak else GaugeColors.CardBorder, RoundedCornerShape(14.dp))
                    // キーを状態ごとに変える (同じキーだと、前の状態の処理が動き続けてタップが効かなかった)
                    .pointerInput(gauge.id, "select") { detectTapGestures(onTap = { toggleSelect(g) }) }
                else if (editing) Modifier
                    .border(2.dp, if (dragging) GaugeColors.Warn else GaugeColors.Accent, RoundedCornerShape(14.dp))
                    // タップ (設定)・長押し (コピー)・ドラッグ (移動) を 1 つの処理で見分ける
                    .pointerInput(gauge.id, "edit") {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val slop = viewConfiguration.touchSlop
                            val longMs = viewConfiguration.longPressTimeoutMillis
                            val started = kotlin.time.TimeSource.Monotonic.markNow()
                            var dragging = false
                            var longDone = false
                            var total = Offset.Zero
                            var finished = false
                            fun dragBy(amount: Offset) { if (isGrouped) groupDrag(amount) else move += amount }
                            try {
                                while (true) {
                                    val event = if (!dragging && !longDone) {
                                        val left = longMs - started.elapsedNow().inWholeMilliseconds
                                        if (left <= 0) null else withTimeoutOrNull(left) { awaitPointerEvent() }
                                    } else awaitPointerEvent()
                                    if (event == null) {
                                        // 長押し: コピー
                                        longDone = true
                                        onCopy(g)
                                        continue
                                    }
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    // 中のボタンやサイズ変更のつまみが使った操作は、メーターの移動・タップにしない
                                    if (!dragging && change.isConsumed) break
                                    if (!change.pressed) {
                                        if (dragging) {
                                            finished = true
                                            if (isGrouped) groupDragEnd()
                                            else {
                                                val p = preview()
                                                pending = p
                                                move = Offset.Zero
                                                if (p[0] != g.x || p[1] != g.y) onCommit(g, p[0], p[1], p[2], p[3]) else pending = null
                                            }
                                        } else if (!longDone) onTap(g)
                                        break
                                    }
                                    val delta = change.position - change.previousPosition
                                    if (dragging) {
                                        change.consume()
                                        dragBy(delta)
                                    } else {
                                        total += delta
                                        if (total.getDistance() > slop) {
                                            dragging = true
                                            change.consume()
                                            dragBy(total)
                                        }
                                    }
                                }
                            } finally {
                                if (dragging && !finished) { if (isGrouped) groupDragCancel() else move = Offset.Zero }
                            }
                        }
                    }
                // 通常表示中のタップ・長押しは、ページ全体で受けて見えている部分で振り分ける ([viewHit])
                else Modifier
            )
    ) {
        content()
        if (editing && !gauge.floatShow) {
            // フロート表示しないメーター (左上)
            Box(
                Modifier.align(Alignment.TopStart).padding(4.dp).clip(RoundedCornerShape(11.dp))
                    .background(GaugeColors.SubText).padding(horizontal = 6.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) { Text("フロートなし", color = GaugeColors.Background, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
        } else if (editing && gauge.floatGroup != null) {
            // フロート表示のグループ (左上)
            Box(
                Modifier.align(Alignment.TopStart).padding(4.dp).size(22.dp).clip(CircleShape)
                    .background(GaugeColors.Accent),
                contentAlignment = Alignment.Center,
            ) { Text(GaugeConfig.groupLabel(gauge.floatGroup), color = GaugeColors.Background, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        }
        if (editing && selecting && selected) {
            Box(
                Modifier.align(Alignment.Center).size(36.dp).clip(CircleShape).background(GaugeColors.Peak),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Check, null, tint = GaugeColors.Background) }
        }
        if (editing && !selecting) {
            // 重なり順 (右上): ▲ 最前面 / ▼ 最背面
            Row(Modifier.align(Alignment.TopStart).offset(visRight - 72.dp, visTop).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("▲" to Int.MAX_VALUE, "▼" to Int.MIN_VALUE).forEach { (label, delta) ->
                    Box(
                        Modifier.size(30.dp).clip(RoundedCornerShape(8.dp))
                            .background(GaugeColors.Background.copy(alpha = 0.75f))
                            .border(1.dp, GaugeColors.Accent, RoundedCornerShape(8.dp))
                            .pointerInput(gauge.id, delta) { detectTapGestures(onTap = { moveZ(g, delta) }) },
                        contentAlignment = Alignment.Center,
                    ) { Text(label, color = GaugeColors.Accent, fontSize = 13.sp) }
                }
            }
        }
        if (editing && !selecting && !grouped) {
            // サイズ変更のつまみ (右下)
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset(visRight - 36.dp, visBottom - 36.dp)
                    .size(36.dp)
                    .pointerInput(gauge.id) {
                        detectDragGestures(
                            onDragEnd = {
                                val p = preview()
                                pending = p
                                resize = Offset.Zero
                                if (p[2] != g.w || p[3] != g.h) onCommit(g, p[0], p[1], p[2], p[3]) else pending = null
                            },
                            onDragCancel = { resize = Offset.Zero },
                        ) { change, amount ->
                            change.consume()
                            // 大きさの上限・下限を超えた分は貯めない (超えたら枠は広がらず、戻すとすぐ小さくなる)
                            val r = resize + amount
                            resize = Offset(
                                r.x.coerceIn((Layout.MIN_SIZE - g.w) * cellWPx, (Layout.widthRange.last - g.w) * cellWPx),
                                r.y.coerceIn((Layout.MIN_SIZE - g.h) * cellHPx, (Layout.heightRange.last - g.h) * cellHPx),
                            )
                        }
                    },
                contentAlignment = Alignment.BottomEnd,
            ) {
                Canvas(Modifier.size(22.dp).padding(4.dp)) {
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(size.width, 0f); lineTo(size.width, size.height); lineTo(0f, size.height); close()
                    }
                    drawPath(path, GaugeColors.Accent)
                }
            }
        }
    }
}

fun isUnsupported(def: PidDef, supported: Set<Int>?): Boolean {
    if (supported == null) return false
    return when (def.kind) {
        PidDef.Kind.MODE01 -> def.pid !in supported
        PidDef.Kind.ADAPTER_VOLTAGE, PidDef.Kind.CUSTOM, PidDef.Kind.REQUEST, PidDef.Kind.BMW_BLOCK, PidDef.Kind.DEVICE -> false
        PidDef.Kind.DERIVED -> def.deps.mapNotNull { Pids.get(it) }.any { isUnsupported(it, supported) }
    }
}

/** 一覧などで使う短い説明 ("カスタム 22 4205" / "PID 0C") */
fun PidDef.sourceLabel(): String = when (kind) {
    PidDef.Kind.MODE01 -> "PID %02X".format(pid)
    PidDef.Kind.CUSTOM -> "カスタム $request"
    PidDef.Kind.REQUEST -> "OBD Mode %02X MID %s".format(request?.mode ?: 0, request?.pid?.joinToString("") { "%02X".format(it) } ?: "")
    PidDef.Kind.BMW_BLOCK -> "BMW DME 測定値 %04X".format(blockId)
    PidDef.Kind.ADAPTER_VOLTAGE -> "アダプター測定"
    PidDef.Kind.DERIVED -> "計算値"
    PidDef.Kind.DEVICE -> "端末のセンサー"
}



/**
 * 通常表示中にタップした位置 [p] (px) のメーター。前 (リストの後ろ) から見て、その位置に見えている部分
 * (カード・文字盤・背景画像・リング・ランプの玉) があるメーターを選ぶ。無ければ、範囲に入っている一番前のメーター
 */
internal fun viewHit(
    gauges: List<GaugeConfig>, p: Offset, cellW: Float, cellH: Float,
    /** カードの無いメーターの、描く範囲の内側の余白 (px) */
    inset: Float = 0f,
    /** 文字の範囲を広げて判定する量 (px。細い文字も触りやすく) */
    slop: Float = 0f,
): GaugeConfig? {
    if (cellW <= 0f || cellH <= 0f) return null
    var fallback: GaugeConfig? = null
    for (g in gauges.asReversed()) {
        val l = g.x * cellW
        val t = g.y * cellH
        val w = g.w * cellW
        val h = g.h * cellH
        if (p.x < l || p.y < t || p.x > l + w || p.y > t + h) continue
        if (fallback == null) fallback = g
        if (solidAt(g, p.x - l, p.y - t, w, h)) return g
        // 文字 (数値・名前・単位・最大値など) の部分
        if (com.obdmeter.ui.gauges.TextHits.hit(g.id.toString(), p.x - l - inset, p.y - t - inset, slop)) return g
    }
    return fallback
}

/** メーター [g] (大きさ [w]×[h]) の中の位置 ([x], [y]) に、見えている部分 (背景のある部分) があるか */
internal fun solidAt(g: GaugeConfig, x: Float, y: Float, w: Float, h: Float): Boolean {
    val d = g.design
    if (d.showCard) return true
    val cx = w / 2
    val cy = h / 2
    fun inCircle(r: Float) = (x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r
    fun inFace(): Boolean {
        val sw = w * d.faceScale
        val sh = h * d.faceScale
        return kotlin.math.abs(x - cx) <= sw / 2 && kotlin.math.abs(y - cy) <= sh / 2
    }
    return when (g.style) {
        GaugeStyle.ANALOG -> (d.faceColor != null || d.backgroundImage != null || d.ring != com.obdmeter.data.RingStyle.NONE) &&
            inCircle(minOf(w, h) / 2)
        // ランプ・ボタンは玉がいつも見えている
        GaugeStyle.LAMP, GaugeStyle.BUTTON -> inCircle(minOf(w, h) * 0.42f) || (d.faceColor != null && inFace()) || d.backgroundImage != null
        GaugeStyle.BAR, GaugeStyle.DIGITAL, GaugeStyle.POLY -> (d.faceColor != null && inFace()) || d.backgroundImage != null
        // 値テーブルは背景が無ければ文字だけ。グラフ・変動監視は中で操作するので範囲全体
        GaugeStyle.TABLE -> d.tableValueImage != null || d.tableValueBg != null
        GaugeStyle.CHART, GaugeStyle.MONITOR -> true
        // 画像は飾りなので、通常表示中のタップは下のメーターに届ける
        GaugeStyle.IMAGE -> false
        GaugeStyle.MAP -> true
    }
}


/** ページの前景色 (発光の ON / OFF ボタンの設定。今の発光の状態に合う色)。設定が無ければ null */
fun com.obdmeter.data.Dashboard.foreground(): Pair<Color, Set<com.obdmeter.data.ColorPart>>? {
    val b = gauges.firstOrNull { it.style == GaugeStyle.BUTTON && it.design.buttonAction == com.obdmeter.data.ButtonAction.TOGGLE_GLOW }
        ?: return null
    val c = (if (glowOff) b.design.glowOffColor else b.design.glowOnColor) ?: return null
    return Color(c) to com.obdmeter.data.ColorPart.normalize(b.design.colorParts)
}

/** 前景色 [c] を、選んだ部分 [parts] にまとめて使う */
fun com.obdmeter.ui.gauges.GaugeLook.withForeground(
    c: Color, parts: Set<com.obdmeter.data.ColorPart>, style: GaugeStyle,
): com.obdmeter.ui.gauges.GaugeLook {
    var l = this
    // 数値は表示形式ごとに選ぶ (このメーターの表示形式のものだけ見る)
    val valuePart = com.obdmeter.data.ColorPart.valueOf(style)
    for (p in parts) l = when (p) {
        com.obdmeter.data.ColorPart.TICKS -> l.copy(tickColor = c)
        com.obdmeter.data.ColorPart.LABELS -> l.copy(labelColor = c)
        com.obdmeter.data.ColorPart.NAME -> l.copy(nameColor = c)
        com.obdmeter.data.ColorPart.UNIT -> l.copy(unitColor = c)
        com.obdmeter.data.ColorPart.VALUE -> l.copy(valueColor = c)
        com.obdmeter.data.ColorPart.VALUE_ANALOG, com.obdmeter.data.ColorPart.VALUE_BAR, com.obdmeter.data.ColorPart.VALUE_DIGITAL,
        com.obdmeter.data.ColorPart.VALUE_LAMP, com.obdmeter.data.ColorPart.VALUE_TABLE, com.obdmeter.data.ColorPart.VALUE_MONITOR ->
            if (p == valuePart) l.copy(valueColor = c) else l
        com.obdmeter.data.ColorPart.NEEDLE -> l.copy(needleColor = c)
        com.obdmeter.data.ColorPart.ACCENT -> l.copy(accent = c)
        com.obdmeter.data.ColorPart.PEAK -> l.copy(peakColor = c, peakTextColor = c)
    }
    return l
}


/** 接続時のスイープ中の値 (アナログ・バー・デジタルだけ)。スイープ中でなければ null */
private fun sweepValue(g: GaugeConfig, def: PidDef): Double? {
    val p = com.obdmeter.ui.gauges.Sweep.progress ?: return null
    if (g.style != GaugeStyle.ANALOG && g.style != GaugeStyle.BAR && g.style != GaugeStyle.DIGITAL) return null
    val lo = g.design.min ?: def.min
    val hi = g.design.max ?: def.max
    return lo + (hi - lo) * p
}

/** 下に触れさせない (見えなくしたバーのボタンが反応しないように) */
@Composable
private fun BlockTouches(modifier: Modifier) {
    Box(modifier.pointerInput(Unit) {
        awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
    })
}


/** 失火履歴: 今の接続で失火カウンタが増えた気筒と時刻 (新しい順に設定した件数。無ければ "--") */
@Composable
private fun MisfireToast(pages: List<com.obdmeter.data.Dashboard>, modifier: Modifier) {
    val pagesNow by androidx.compose.runtime.rememberUpdatedState(pages)
    var shown by remember { mutableStateOf<Pair<GaugeConfig, com.obdmeter.data.MisfireLog.Detection>?>(null) }
    var seq by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        com.obdmeter.data.MisfireLog.detected.collect { det ->
            // そのカウンタを見ている失火履歴のランプで、トーストを出す設定のもの
            val g = pagesNow.asSequence().flatMap { it.gauges.asSequence() }.firstOrNull {
                com.obdmeter.core.DeviceItems.isMisfireLog(it.pidKey) && it.design.misfireToast &&
                    com.obdmeter.data.MisfireLog.sourceOf(it.pidKey) == det.source
            } ?: return@collect
            if (det.events.isEmpty()) return@collect
            shown = g to det
            seq++
        }
    }
    val cur = shown ?: return
    LaunchedEffect(seq) {
        delay((cur.first.design.misfireToastSec.coerceIn(1f, 60f) * 1000).toLong())
        shown = null
    }
    val g = cur.first
    val title = g.design.label?.takeIf { it.isNotBlank() } ?: com.obdmeter.core.Pids.get(g.pidKey)?.shortName ?: "失火履歴"
    Column(
        modifier.padding(bottom = 24.dp).background(Color(0xE6202024), RoundedCornerShape(12.dp))
            .border(1.dp, Color(0xFFFF5A3C), RoundedCornerShape(12.dp)).padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("$title: 失火を検知", fontSize = 14.sp, color = Color(0xFFFF8A70), fontWeight = FontWeight.Bold)
        cur.second.events.forEach { e ->
            Text(com.obdmeter.data.MisfireLog.format(e), fontSize = 20.sp, color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun MisfireLogDialog(g: GaugeConfig, onClose: () -> Unit) {
    val all by com.obdmeter.data.MisfireLog.events.collectAsStateWithLifecycle()
    val src = com.obdmeter.data.MisfireLog.sourceOf(g.pidKey)
    val list = all[src].orEmpty()
    val counts by com.obdmeter.data.MisfireLog.counts.collectAsStateWithLifecycle()
    val total = counts[src] ?: list.size
    val n = g.design.misfireLogCount.coerceIn(1, com.obdmeter.data.MisfireLog.MAX_SHOWN)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        // タイトルは表示名 (表示名を出さない設定なら無し)
        title = if (!g.design.showName) null else {
            { Text(g.design.label?.takeIf { it.isNotBlank() } ?: com.obdmeter.core.Pids.get(g.pidKey)?.shortName ?: "失火履歴") }
        },
        text = {
            Column {
                if (list.isEmpty()) Text("--", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                else list.take(n).forEach { e ->
                    Text(com.obdmeter.data.MisfireLog.format(e), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.size(8.dp))
                Text(
                    if (total > n) "新しい順に $n 件 (この接続で全 $total 件)" else "この接続で $total 件 (新しい順)",
                    fontSize = 12.sp, color = GaugeColors.SubText,
                )
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onClose) { Text("閉じる") } },
    )
}
