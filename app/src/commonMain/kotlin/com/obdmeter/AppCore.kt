package com.obdmeter

import kotlinx.coroutines.delay
import com.obdmeter.session.ConnectionState
import com.obdmeter.core.PidCatalog
import com.obdmeter.data.AppSettings
import com.obdmeter.data.CustomPid
import com.obdmeter.data.Dashboard
import com.obdmeter.data.Defaults
import com.obdmeter.data.FontEntry
import com.obdmeter.data.HistoryStore
import com.obdmeter.data.ReadPlan
import com.obdmeter.core.DeviceItems
import com.obdmeter.data.Repository
import com.obdmeter.session.LogBuffer
import com.obdmeter.session.ObdSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlin.concurrent.Volatile

/**
 * アプリ全体で 1 つだけ持つ状態 (保存データ・車両との接続)。
 * アプリの画面とフロート表示 (別ウィンドウ) の両方から同じ接続・同じ値を使うため、
 * 画面 (ViewModel) ではなくプロセスに 1 つ置く。
 */
class AppCore(val platform: AppPlatform) {
    val scope = CoroutineScope(
        SupervisorJob() + kotlinx.coroutines.Dispatchers.Default +
            kotlinx.coroutines.CoroutineExceptionHandler { _, e -> println("AppCore: " + e.stackTraceToString()) }
    )
    /** ページの保存は待たずに画面へ反映する (書き込みは裏で) */
    val repo: Repository = com.obdmeter.data.FastDashboardsRepository(platform.repo, scope)
    val log = LogBuffer()
    val session = ObdSession(scope, log, platform)
    /** 折れ線グラフ用の値の記録 */
    val history: HistoryStore = platform.history
    /** 折れ線グラフの項目の記録のしかた (間隔・変化したときだけか) */
    @Volatile private var recordRules: Map<ReadPlan.RecordTarget, ReadPlan.RecordRule> = emptyMap()
    /** 変動監視で、変動したときに前後の値を残す項目 (メーター → 項目キー) */
    @Volatile private var captureKeys: Map<String, List<String>> = emptyMap()
    /** 端末のセンサー (傾き・加速度など。テスト用の項目) */
    val deviceSensors: DeviceSensorSource = platform.deviceSensors

    val settings: StateFlow<AppSettings> =
        repo.settings.stateIn(scope, SharingStarted.Eagerly, AppSettings())
    val dashboards: StateFlow<List<Dashboard>> =
        repo.dashboards.stateIn(scope, SharingStarted.Eagerly, Defaults.dashboards)
    val customPids: StateFlow<List<CustomPid>> =
        repo.customPids.stateIn(scope, SharingStarted.Eagerly, emptyList())
    val fonts: StateFlow<List<FontEntry>> =
        repo.fonts.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /**
     * 保存してある設定・ページ・カスタム PID・フォントを読み終えたか。
     * 読み終えるまでは既定の画面 (初期ページ) が見えないよう、画面を出さない
     */
    val ready = MutableStateFlow(false)

    /** 標準項目 + カスタム PID。式が不正なカスタム PID は一覧から外す */
    val catalog: StateFlow<PidCatalog> = customPids
        .map { list -> PidCatalog(list.mapNotNull { runCatching { it.toDef() }.getOrNull() }) }
        .stateIn(scope, SharingStarted.Eagerly, PidCatalog())

    /** メーターに出す値 (車から読んだ値 + 端末のセンサーの値) */
    val values: StateFlow<Map<String, Double>> = combine(session.values, deviceSensors.values, settings, com.obdmeter.data.MisfireLog.counts) { car0, dev, st, mis ->
        // デモ表示 (シミュレーター) では、値をメーターで設定した目盛りの範囲 (無ければ項目の範囲) に収める
        val car = if (st.connectionType == com.obdmeter.data.ConnectionType.SIMULATOR) demoClamp(car0) else car0
        // 失火履歴 (今の接続で失火カウンタが増えた件数)
        (if (dev.isEmpty()) car else car + dev) + com.obdmeter.data.MisfireLog.values(mis)
    }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /**
     * 車のメーターパネル (KOMBI) のセルフテストを 1 回動かす (針が最大まで振れて戻る)。
     * 安全のため、メーターパネルの車速が 0 km/h のときだけ。結果を文章で返す
     */
    suspend fun sweepCluster(): String {
        val sp = session.testQuery(com.obdmeter.core.BmwItems.kombiSpeedRequest)
        val d = sp.data ?: return "メーターパネルの車速が読めないので動かしません (${sp.error ?: "応答なし"})"
        if (d.size < 2) return "メーターパネルの車速が読めないので動かしません (応答が短い)"
        val speed = (d[0] shl 8) or d[1]
        if (speed != 0) return "走行中 ($speed km/h) なのでメーターパネルは動かしません"
        val k = com.obdmeter.core.BmwItems
        // 速度計・回転計の目盛りの最大と換算を読む
        val tInfo = session.testQuery(k.kombiTachoInfoRequest)
        val rInfo = session.testQuery(k.kombiRpmInfoRequest)
        val tacho = tInfo.data?.let(k::kombiTachoScale)
        val rpm = rInfo.data?.let(k::kombiRpmScale)
        if (tacho == null && rpm == null) {
            val st = session.testQuery(k.kombiSelfTestRequest)
            return if (st.data != null) "メーターパネルのセルフテストを始めました"
            else "メーターパネルの設定が読めず (${tInfo.error ?: "換算できない応答"})、セルフテストも通りませんでした (${st.error})"
        }
        // アプリのスイープと同じ動き (0 → 最大 → 0) で針を動かす
        var err: String? = null
        try {
            coroutineScope {
                val t0 = com.obdmeter.util.nowMs()
                val up = 900L; val hold = 150L; val down = 900L
                while (true) {
                    val t = com.obdmeter.util.nowMs() - t0
                    if (t > up + hold + down) break
                    val f = when {
                        t < up -> t.toFloat() / up
                        t < up + hold -> 1f
                        else -> 1f - (t - up - hold).toFloat() / down
                    }.coerceIn(0f, 1f)
                    val p = (f * f * (3f - 2f * f)).toDouble()
                    // 2 つを同時に頼む (同じ合間にまとめて送られる)
                    val a = tacho?.let { s -> async { session.testQuery(k.kombiTachoRequest(s.raw(s.limit * p))) } }
                    val b = rpm?.let { s -> async { session.testQuery(k.kombiRpmRequest(s.raw(s.limit * p))) } }
                    val ra = a?.await(); val rb = b?.await()
                    val e = ra?.error ?: rb?.error
                    if (e != null) { err = e; break }
                    kotlinx.coroutines.delay(30)
                }
            }
        } finally {
            // 必ず元に戻す (車の値で動くようにする)
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                if (tacho != null) session.testQuery(k.kombiTachoOffRequest)
                if (rpm != null) session.testQuery(k.kombiRpmOffRequest)
            }
        }
        val what = listOfNotNull(tacho?.let { "速度計 (最大 ${it.limit} km/h)" }, rpm?.let { "回転計 (最大 ${it.limit} rpm)" }).joinToString("・")
        return if (err == null) "メーターパネルの${what}を振りました" else "メーターパネルの${what}を動かせませんでした ($err)"
    }

    init {
        // 接続したら (設定していれば) 車のメーターパネルもスイープする
        scope.launch {
            var was = false
            session.state.collect { st ->
                val now = st is ConnectionState.Connected
                val s = settings.value
                if (now && !was && s.sweepOnConnect && s.sweepCluster && s.connectionType != com.obdmeter.data.ConnectionType.SIMULATOR) {
                    launch { log.log(com.obdmeter.core.CommLogger.Direction.INFO, "スイープ: " + sweepCluster()) }
                }
                was = now
            }
        }
        // 失火履歴: 失火カウンタ #1〜#6 を見て、増えた気筒と時刻を残す (接続ごと。表示していないページのメーターでも見る)
        scope.launch {
            var was = false
            val lastSample = HashMap<com.obdmeter.data.MisfireLog.Source, Long>()
            while (true) {
                delay(500)
                val connected = session.state.value is ConnectionState.Connected
                // 接続し直したら、前の接続の履歴と基準は捨てる (最初の値をまた基準にする)
                if (connected && !was) { com.obdmeter.data.MisfireLog.resetAll(); lastSample.clear() }
                was = connected
                if (!connected) continue
                val sources = ReadPlan.misfireSources(dashboards.value)
                if (sources.isEmpty()) continue
                for (src in sources) {
                    // 表示中のメーターで読んでいる項目はその値を使い、それ以外は下の間隔で読む
                    val live = values.value
                    val active = session.activePids.mapTo(HashSet()) { it.key }
                    val read = HashMap<String, Double>()
                    for (k in src.keys) if (k in active) live[k]?.let { read[k] = it }
                    val need = src.keys.filter { it !in read }
                    val now = com.obdmeter.util.nowMs()
                    if (need.isNotEmpty()) {
                        // ページを表示していない間は、失火カウンタ #1〜#6 の取得周期の短い方 (最短 2 秒) ごとに読む
                        val poll = settings.value.pollIntervalsMs
                        val every = src.keys.minOf { (poll[it] ?: 0).toLong() }.coerceAtLeast(2_000L)
                        if (now - (lastSample[src] ?: 0L) < every) {
                            if (read.isEmpty()) continue
                        } else {
                            lastSample[src] = now
                            val defs = need.mapNotNull { catalog.value.get(it) }
                            if (defs.isNotEmpty()) session.sample(defs)?.let { read.putAll(it) }
                            if (session.state.value !is ConnectionState.Connected) continue
                        }
                    }
                    com.obdmeter.data.MisfireLog.observe(src, read, com.obdmeter.util.nowMs())
                }
            }
        }
    }

    init {
        // ※ values より後ろに置く (前に置くと、まだ作られていない values を読んで落ちる)
        // ライト連動: ナビがライトの点灯で画面を夜用にしたら、全ページの発光を ON にする (消えたら OFF)。
        // 切り替わったときだけ変えるので、そのあとボタンで手で切り替えることもできる
        platform.displayLight?.let { light ->
            scope.launch {
                settings.collect { s ->
                    platform.watchSystemValue(if (s.glowLink == com.obdmeter.data.GlowLink.SYSTEM_VALUE) s.glowLinkKey else "")
                }
            }
            scope.launch {
                // 時刻で切り替えるので、時計も見る (15 秒ごと)
                val clock = kotlinx.coroutines.flow.flow { while (true) { emit(com.obdmeter.util.nowMs()); kotlinx.coroutines.delay(15_000) } }
                kotlinx.coroutines.flow.combine(light, settings, values, clock) { l, s, v, now ->
                    com.obdmeter.data.GlowLinkRule.lightOn(l, s, v[com.obdmeter.core.BmwItems.FRM_LIGHT_KEY], now)
                }
                    .distinctUntilChanged()
                    .collect { on ->
                        if (on == null) return@collect
                        val glowOff = !on xor settings.value.glowLinkInvert
                        val pages = repo.dashboards.first()
                        if (pages.any { it.glowOff != glowOff }) repo.saveDashboards(pages.map { it.copy(glowOff = glowOff) })
                    }
            }
        }
    }

    private fun demoClamp(v: Map<String, Double>): Map<String, Double> {
        val ranges = com.obdmeter.core.SimulatorRanges.ranges
        val cat = catalog.value
        return v.mapValues { (k, x) ->
            val (lo, hi) = ranges[k] ?: cat.get(k)?.let { it.min to it.max } ?: return@mapValues x
            if (hi > lo && !x.isNaN()) x.coerceIn(lo, hi) else x
        }
    }

    /** グラフの記録で使っている端末のセンサーの項目 */
    private val recordingDeviceKeys = MutableStateFlow<Set<String>>(emptySet())
    /** 表示中のページで使っている端末のセンサーの項目 */
    private val shownDeviceKeys = MutableStateFlow<Set<String>>(emptySet())

    /** アプリの画面が前面に出ているか */
    val appVisible = MutableStateFlow(false)
    /** アプリのダッシュボードで表示中のページ */
    val appPage = MutableStateFlow<Long?>(null)
    /** フロート表示中のページ (表示していなければ null) */
    val floatPage = MutableStateFlow<Long?>(null)
    /** フロート表示が有効か (✕ で閉じるまで。アプリが前面にある間は隠れる) */
    val floatActive = MutableStateFlow(false)

    /** アプリのダッシュボードの 1 マスの縦横比 (幅 / 高さ)。フロート表示の形をアプリと合わせるのに使う */
    val cellAspect = MutableStateFlow(platform.defaultCellAspect())
    /** ダッシュボードの 1 マスの実際の大きさ (dp、幅と高さ)。編集画面のプレビューを実物と同じ大きさで描くのに使う */
    val cellSizeDp = MutableStateFlow<Pair<Float, Float>?>(null)

    /** 起動時の自動接続をこのプロセスで済ませたか */
    @Volatile var autoConnectDone = false

    /** 「起動時にフロート表示で始める」をこのプロセスで済ませたか */
    @Volatile var startInFloatDone = false

    /** 誰も見ていないので切断した。次にアプリが前面に来たら再接続する */
    @Volatile var reconnectOnReturn = false

    private var idleDisconnect: kotlinx.coroutines.Job? = null

    /**
     * アプリの画面もフロート表示も出ていなくなった。しばらく (1 分) 戻ってこなければ切断し、
     * 次にアプリが前面に来たときに再接続する。すぐ戻ってきたとき (アプリの切り替えなど) は接続を続ける
     */
    fun scheduleIdleDisconnect() {
        if (session.state.value == com.obdmeter.session.ConnectionState.Disconnected) return
        idleDisconnect?.cancel()
        idleDisconnect = scope.launch {
            kotlinx.coroutines.delay(60_000)
            if (!appVisible.value && !floatActive.value && session.state.value != com.obdmeter.session.ConnectionState.Disconnected) {
                session.disconnect()
                reconnectOnReturn = true
            }
        }
    }

    /** アプリの画面かフロート表示が出たので、予定していた切断を取りやめる */
    fun cancelIdleDisconnect() {
        idleDisconnect?.cancel()
        idleDisconnect = null
    }

    init {
        // 項目一覧 (約 1,200 項目) を裏で先に作っておく (画面の最初の描画を待たせない)
        scope.launch { com.obdmeter.core.Pids.get("RPM") }
        scope.launch {
            // 保存内容を読み、上の StateFlow にも反映されるのを待つ (念のため最大 3 秒)
            val d = repo.dashboards.first()
            val s = repo.settings.first()
            val c = repo.customPids.first()
            repo.fonts.first()
            withTimeoutOrNull(3_000) {
                dashboards.first { it == d }
                settings.first { it == s }
                customPids.first { it == c }
            }
            ready.value = true
        }
        // 画面に出ているページ (アプリ / フロート) の項目だけを読み出す
        scope.launch {
            combine(dashboards, catalog, appVisible, appPage, floatPage) { pages, cat, visible, app, float ->
                ReadPlan.activeItems(ReadPlan.shownPages(pages, visible, app, float), cat) to cat
            }.combine(settings) { (r, cat), st ->
                // ライト連動で車のライトを使うときは、FRM のランプの状態も読む
                val extra = if (st.glowLink.usesCar) listOfNotNull(cat.get(com.obdmeter.core.BmwItems.FRM_LIGHT_KEY)) else emptyList()
                (r.first + extra).distinctBy { it.key } to r.second
            }.collect { (pids, fallbacks) ->
                // 端末のセンサーの項目は車に問い合わせない
                session.activePids = pids.filter { !DeviceItems.isDevice(it) }
                session.activeFallbacks = fallbacks
                shownDeviceKeys.value = pids.filter { DeviceItems.isDevice(it) }.mapTo(HashSet()) { it.key }
            }
        }
        // 折れ線グラフごとの記録のしかたと保存期間 (記録はグラフごとに別々)
        scope.launch {
            // 保存内容を読み終えるまでは何もしない (初期値のページで古い記録を消さないように)
            ready.first { it }
            var adopted = false
            combine(dashboards, appVisible, appPage, floatPage, settings) { pages, visible, app, float, s ->
                Triple(pages, if (visible) app else float, s.pollIntervalsMs.mapValues { it.value.toLong() })
            }.collect { (pages, shownPage, poll) ->
                if (!adopted) {
                    // 以前の版の、項目ごとに共有していた記録を各グラフへ振り分ける (1 回だけ)
                    adopted = true
                    history.adoptShared(ReadPlan.chartKeys(pages))
                }
                recordRules = ReadPlan.recordRules(pages, shownPage, poll)
                captureKeys = ReadPlan.captureKeys(pages)
                history.retentions = ReadPlan.retentions(pages)
                recordingDeviceKeys.value = recordRules.keys.mapNotNullTo(HashSet()) { t -> t.key.takeIf { it.startsWith("DEV_") } }
            }
        }
        // デモ表示 (シミュレーター) の値は、メーターで設定した目盛りの範囲の中で動かす
        scope.launch {
            dashboards.collect { pages ->
                val m = HashMap<String, Pair<Double, Double>>()
                for (g in pages.flatMap { it.gauges }) {
                    val d = g.design
                    if (d.min == null && d.max == null) continue
                    val def = catalog.value.get(g.pidKey) ?: com.obdmeter.core.Pids.get(g.pidKey) ?: continue
                    val lo = d.min ?: def.min
                    val hi = d.max ?: def.max
                    if (hi > lo) m[g.pidKey] = lo to hi
                }
                com.obdmeter.core.SimulatorRanges.ranges = m
            }
        }
        // 項目ごとの取得周期
        scope.launch {
            settings.collect { s ->
                val iv = s.pollIntervalsMs.mapValues { it.value.toLong() }
                // 車のライト (FRM) は決めた間隔でだけ読む (頻繁に問い合わせると FRM が球切れを誤検知することがある)
                session.pollIntervals = if (s.glowLink.usesCar && com.obdmeter.core.BmwItems.FRM_LIGHT_KEY !in iv)
                    iv + (com.obdmeter.core.BmwItems.FRM_LIGHT_KEY to s.glowLinkCarIntervalSec.coerceIn(1, 3600) * 1000L)
                else iv
            }
        }
        // 端末のセンサーは、表示中か記録中の項目のぶんだけ動かす
        scope.launch {
            combine(shownDeviceKeys, recordingDeviceKeys) { a, b -> a + b }.collect { deviceSensors.setActive(it) }
        }
        // 記録: 接続した直後に全項目を 1 回読み、その後は項目ごとの間隔で読む
        // (表示中のページに無い項目も読む。端末のセンサーの項目は接続していなくても記録する)
        // 「変化したときだけ記録する」項目は、項目の取得周期ごとに値を見て、前回記録した値から変わったときだけ記録する
        scope.launch {
            val nextDue = HashMap<ReadPlan.RecordTarget, Long>()
            val changes = com.obdmeter.data.ChangeRecorder()
            // 変動監視: 最後に記録した値 (記録の最後の行から始める)
            val eventLast = HashMap<ReadPlan.RecordTarget, Double?>()
            // 変動監視: 変動したときの前後の値
            val capture = com.obdmeter.data.MonitorCapture { k, v -> catalog.value.get(k)?.format(v) ?: v.toString() }
            suspend fun saveCaptures(files: List<com.obdmeter.data.MonitorCapture.File>) {
                for (f in files) runCatching { history.saveCapture(f.slot, f.name, f.text) }
            }
            var wasConnected = false
            while (true) {
                delay(ReadPlan.CHANGE_MIN_MS)
                val connected = session.state.value is ConnectionState.Connected
                if (connected && !wasConnected) nextDue.keys.removeAll { !it.key.startsWith("DEV_") }
                // 通信が切れたら、読み終わっていない前後の値はそこまでの分で書き出す
                if (!connected && wasConnected) saveCaptures(capture.flush())
                wasConnected = connected
                val now = com.obdmeter.util.nowMs()
                val rules = recordRules
                // 記録をリセットしたメーターは、覚えている前回の値も捨てて初回の計測からやり直す
                for (slot in history.takeCleared()) {
                    eventLast.keys.removeAll { it.slot == slot }
                    changes.forget(slot)
                    capture.forget(slot)
                }
                // 記録しなくなった項目 (表示中だけのグラフのページを離れた など) は、最後に見た時刻まで書いて終える
                history.storeRows(changes.retain(rules.keys))
                val due = rules.filter { (t, _) -> (nextDue[t] ?: 0L) <= now && (connected || t.key.startsWith("DEV_")) }
                val caps = captureKeys
                capture.retain(caps.keys)
                if (due.isEmpty()) continue
                // 同じ項目を複数のグラフで記録するときも、読むのは 1 回
                val dueKeys = due.keys.mapTo(HashSet()) { it.key }
                // 前後の値を残す変動監視は、監視の読み出しのたびに選んだ項目も読む (表示中で読んでいる項目はその値を使う)
                val capSlots = due.keys.mapNotNullTo(HashSet()) { t -> t.slot.takeIf { connected && it in caps } }
                for (slot in capSlots) dueKeys += caps.getValue(slot)
                // 表示中のメーターで読んでいる項目 (と端末のセンサー) は、その最新の値を使う
                val live = values.value
                val activeKeys = session.activePids.mapTo(HashSet()) { it.key } + deviceSensors.values.value.keys
                val (reuse, need) = ReadPlan.splitSample(dueKeys, live, activeKeys)
                val defs = need.filter { !it.startsWith("DEV_") }.mapNotNull { catalog.value.get(it) }
                val got = if (defs.isEmpty() || !connected) emptyMap() else (session.sample(defs) ?: continue)
                val read = reuse + got
                val time = com.obdmeter.util.nowMs()
                val rows = HashMap<String, HashMap<String, Double>>()
                val changeRows = ArrayList<com.obdmeter.data.HistoryRow>()
                val eventRows = ArrayList<com.obdmeter.data.HistoryRow>()
                val slotEvents = HashMap<String, MutableList<Pair<String, Double>>>()
                for ((t, rule) in due) {
                    // 表示していない項目を記録のために読むときは、変化だけの記録でも 1 秒に 1 回まで
                    // 前後の値を残す変動監視も、選んだ項目を毎回読むので 1 秒に 1 回まで (1 カウント = 約 1 秒)
                    val ms = if ((t.key in need && !t.key.startsWith("DEV_")) || t.slot in capSlots) maxOf(rule.intervalMs, ReadPlan.CHANGE_SAMPLE_MIN_MS) else rule.intervalMs
                    nextDue[t] = now + ms
                    val v = read[t.key] ?: continue
                    if (rule.events) {
                        if (t !in eventLast) eventLast[t] = history.lastRow(t.slot, t.key)?.first?.v
                        if (com.obdmeter.data.Monitor.shouldRecord(v, eventLast[t], rule.increaseOnly)) {
                            eventRows += com.obdmeter.data.HistoryRow(t.slot, t.key, time, v, cont = false)
                            // 初回の計測 (前回の値が無い) は変動ではない
                            if (eventLast[t] != null) slotEvents.getOrPut(t.slot) { ArrayList() } += t.key to v
                            eventLast[t] = v
                        }
                    } else if (rule.onChangeOnly) {
                        // アプリを起動し直した後は、記録の最後の行から続ける
                        if (!changes.has(t)) history.lastRow(t.slot, t.key).let { changes.seed(t, it?.first, it?.second == true) }
                        changeRows += changes.observe(t, v, time, ms)
                    }
                    else rows.getOrPut(t.slot) { HashMap() }[t.key] = v
                }
                history.store(rows, time)
                history.storeRows(changeRows)
                history.storeEvents(eventRows)
                for (slot in capSlots) {
                    val keys = caps.getValue(slot)
                    val monitored = due.keys.filter { it.slot == slot }.map { it.key }
                    val snap = com.obdmeter.data.MonitorCapture.Snapshot(
                        time, (keys + monitored).mapNotNull { k -> read[k]?.let { k to it } }.toMap(),
                    )
                    saveCaptures(capture.observe(slot, snap, slotEvents[slot].orEmpty(), keys))
                }
            }
        }
    }

    companion object
}
