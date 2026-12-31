package com.obdmeter.ui

import com.obdmeter.util.format

import kotlin.math.roundToInt
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.horizontalScroll
import com.obdmeter.data.mapKeysFor
import com.obdmeter.data.ImportMode
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.obdmeter.data.AppSettings
import com.obdmeter.data.ConnectionType
import com.obdmeter.data.UsbAdapter
import com.obdmeter.session.ConnectionState
import com.obdmeter.ui.gauges.GaugeColors

@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit, onOpenCustomPids: () -> Unit) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val connection by vm.connection.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        TopBar("設定", onBack)
        Column(
            Modifier.fillMaxSize().let { m -> val sc = rememberScrollState(); m.guardTapsWhileScrolling(sc).verticalScroll(sc) }.padding(horizontal = 16.dp)
        ) {
            if (!isWebApp && connection !is ConnectionState.Disconnected) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("変更は次の接続から反映されます", color = GaugeColors.SubText, modifier = Modifier.weight(1f))
                    FilledTonalButton(onClick = vm::connect) { Text("再接続") }
                }
                Spacer(Modifier.height(8.dp))
            }

            Section("表示項目")
            val customCount = vm.customPids.collectAsStateWithLifecycle().value.size
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpenCustomPids).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("カスタム PID")
                    Text("標準にない値を、モード・PID と換算式で登録 (登録済み $customCount 件)",
                        color = GaugeColors.SubText, fontSize = 12.sp)
                }
                Text("›", fontSize = 22.sp, color = GaugeColors.SubText)
            }

            Section("項目ごとの取得周期")
            PollIntervalSection(vm, s)

            if (!isWebApp) {
            Section("接続方式")
            ConnectionType.entries.forEach { t ->
                RadioRow(t.label, null, s.connectionType == t) { vm.updateSettings { it.copy(connectionType = t) } }
            }

            if (s.connectionType == ConnectionType.WIFI) {
                Section("Wi-Fi アダプター")
                Text(
                    "端末の Wi-Fi を、アダプターが出しているアクセスポイント (MHD の場合は MHD_… など) につないでから接続します。" +
                        "アダプターの Wi-Fi はインターネットにつながらないので、「インターネットに接続されていません」と出ても接続したままにしてください。" +
                        "MHD の Wi-Fi アダプターは、ポート 23・通信のしかた「K+DCAN ケーブル (INPA 互換)」でつなぎます " +
                        "(設定のポートが開いていなければ 23 番・35000 番も自動で試します)。" +
                        "ほかのアダプターは、まず「接続テスト」でどのポートが応答するかを調べてください。",
                    color = GaugeColors.SubText, fontSize = 12.sp,
                )
                var host by remember(s.wifiHost) { mutableStateOf(s.wifiHost) }
                var port by remember(s.wifiPort) { mutableStateOf(s.wifiPort.toString()) }
                OutlinedTextField(
                    value = host,
                    onValueChange = { v -> host = v.filter { it.isDigit() || it == '.' }; vm.updateSettings { it.copy(wifiHost = host) } },
                    label = { Text("接続先の IP (空欄 = Wi-Fi のゲートウェイ)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { v ->
                        port = v.filter(Char::isDigit).take(5)
                        port.toIntOrNull()?.takeIf { it in 1..65535 }?.let { p -> vm.updateSettings { it.copy(wifiPort = p) } }
                    },
                    label = { Text("ポート (MHD は 23、ELM327 互換は 35000 が多い)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                )
            }

            Section(if (s.connectionType == ConnectionType.WIFI) "アダプターの通信のしかた" else "USB アダプター")
            UsbAdapter.entries.forEach { a ->
                RadioRow(a.label, a.detail, s.usbAdapter == a, enabled = s.connectionType != ConnectionType.SIMULATOR) {
                    vm.updateSettings { it.copy(usbAdapter = a) }
                }
            }

            if (s.usbAdapter == UsbAdapter.OBDLINK) {
                Section("OBDLink / ELM327 詳細")
                Label("ボーレート (OBDLink SX/EX の初期値は 115200)")
                Text(
                    "115200 より上を選ぶと、接続のたびに 115200 でつないでからアダプターに速度の切り替えを指示します。" +
                        "切り替えられなければ 115200 のまま使います (通信ログに結果が出ます)。",
                    color = GaugeColors.SubText, fontSize = 12.sp,
                )
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    AppSettings.ELM_BAUD_RATES.forEach { b ->
                        FilterChip(
                            selected = s.elmBaudRate == b,
                            onClick = { vm.updateSettings { it.copy(elmBaudRate = b) } },
                            label = { Text(if (b >= 1_000_000) "${b / 1_000_000}M" else if (b >= 1000) "${b / 1000}k" else "$b") },
                            modifier = Modifier.padding(end = 4.dp),
                        )
                    }
                }
                Label("通信プロトコル")
                AppSettings.ELM_PROTOCOLS.forEach { (code, label) ->
                    RadioRow(label, "ATSP$code", s.elmProtocol == code) {
                        vm.updateSettings { it.copy(elmProtocol = code) }
                    }
                }
                SwitchRow(
                    "高速応答モード",
                    "要求に応答数を付けて待ち時間を減らす。値が出ない場合は OFF に",
                    s.elmSingleResponseHint,
                ) { v -> vm.updateSettings { it.copy(elmSingleResponseHint = v) } }
            } else {
                Section("K+DCAN ケーブル詳細")
                Text(
                    "ケーブルのスイッチ: 2007/03 以降の E90 は D-CAN 側、それ以前は K-Line 側にしてください。" +
                        "通信は 115200bps 固定です。",
                    color = GaugeColors.SubText, fontSize = 13.sp,
                )
                Spacer(Modifier.height(8.dp))
                var addrText by remember(s.dcanTargetAddress) { mutableStateOf("%02X".format(s.dcanTargetAddress)) }
                OutlinedTextField(
                    value = addrText,
                    onValueChange = { t ->
                        addrText = t.uppercase().filter { it.isDigit() || it in 'A'..'F' }.take(2)
                        // 2 桁そろったら保存 (1 桁入力中に値が書き換わらないように)
                        if (addrText.length == 2) {
                            addrText.toIntOrNull(16)?.let { v -> vm.updateSettings { it.copy(dcanTargetAddress = v) } }
                        }
                    },
                    label = { Text("問い合わせ先 ECU アドレス (16進, DME = 12)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("ケーブルのエコーや、応答の前に付く余計なバイトは自動で読み飛ばします", color = GaugeColors.SubText, fontSize = 12.sp)
            }

            Section("フロート表示")
            FloatSection(vm, s)

            Section("接続テスト")
            ConnectionTestSection(vm)
            }

            Section("バックアップ")
            BackupSection(vm)

            Section("画面サイズ")
            ScreenSizeSection(vm)
            GlowLinkSection(vm)

            Section("その他")
            if (!isWebApp) SwitchRow(
                "iDrive・方向キーでページを切り替え",
                "車載ナビのダイヤルの回転・上下左右・PageUp/Down でダッシュボードのページを切り替えます。" +
                    "効かないときは、操作してから「ログ」画面の「入力: …」を送ってください",
                s.keyPageNav,
            ) { v -> vm.updateSettings { it.copy(keyPageNav = v) } }
            MapKeySection(vm)
            SwitchRow(
                "接続時にメーターをスイープ",
                "車と接続したときに、アナログ・バー・デジタルのメーターを最小 → 最大 → 最小と一度振ります (約 2 秒。その間は最大値を記録しません)",
                s.sweepOnConnect,
            ) { v -> vm.updateSettings { it.copy(sweepOnConnect = v) } }
            if (s.sweepOnConnect) {
                SwitchRow(
                    "車のメーターパネルも振る (BMW E8x / E9x)",
                    "K+DCAN などで接続したとき、メーターパネルのセルフテストで針を振ります (ランプも点きます)。" +
                        "安全のため、メーターパネルの車速が 0 km/h のときだけ動かします。結果は通信ログに出ます",
                    s.sweepCluster,
                ) { v -> vm.updateSettings { it.copy(sweepCluster = v) } }
                if (s.sweepCluster) {
                    val scope = androidx.compose.runtime.rememberCoroutineScope()
                    var msg by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
                    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        androidx.compose.material3.OutlinedButton(onClick = {
                            msg = "実行中…"
                            scope.launch {
                                com.obdmeter.ui.gauges.Sweep.start(scope)
                                msg = vm.core.sweepCluster()
                            }
                        }) { androidx.compose.material3.Text("今すぐ試す") }
                        androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.width(12.dp))
                        androidx.compose.material3.Text(msg, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                    }
                }
            }
            SwitchRow(
                "ダッシュボードのバーを常に表示",
                "OFF のときは、接続状態や編集・設定のボタンを隠してメーターを全画面に表示し、右上のボタンで呼び出します",
                s.alwaysShowToolbar,
            ) { v -> vm.updateSettings { it.copy(alwaysShowToolbar = v) } }
            if (!isWebApp) {
            SwitchRow(
                "起動時に自動接続",
                if (s.floatOnLeave) "フロート表示が ON のため、常に自動接続します"
                else "アプリを開いたら「接続」を押さなくても接続を始めます",
                s.autoConnectEffective,
                enabled = !s.floatOnLeave,
            ) { v -> vm.updateSettings { it.copy(autoConnect = v) } }
            SwitchRow("自動再接続", "通信が切れたら 3 秒後に再接続", s.autoReconnect) { v ->
                vm.updateSettings { it.copy(autoReconnect = v) }
            }
            SwitchRow(
                "イグニッション OFF でも接続して待機",
                "アダプターに接続したまま 5 秒ごとに車両を確認し、イグニッション ON で自動的に表示を始めます。" +
                    "待機中もバッテリー電圧は表示されます",
                s.waitForVehicle,
            ) { v -> vm.updateSettings { it.copy(waitForVehicle = v) } }
            if (s.waitForVehicle) {
                Text("待機の上限", color = GaugeColors.SubText, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                Row {
                    listOf(5, 15, 30, 60, 0).forEach { m ->
                        FilterChip(
                            selected = s.waitTimeoutMin == m,
                            onClick = { vm.updateSettings { it.copy(waitTimeoutMin = m) } },
                            label = { Text(if (m == 0) "無制限" else "${m}分") },
                            modifier = Modifier.padding(end = 4.dp),
                        )
                    }
                }
                Text(
                    "待機中は車両に問い合わせを送るため、車両側の機器が起きたままになることがあります。" +
                        "長時間つないだまま放置すると、バッテリーが減る可能性があります。",
                    color = GaugeColors.SubText, fontSize = 12.sp,
                )
            }
            SwitchRow("接続中は画面を消灯しない", null, s.keepScreenOn) { v ->
                vm.updateSettings { it.copy(keepScreenOn = v) }
            }
            }
            Spacer(Modifier.height(16.dp))
            val version = remember { vm.core.platform.appVersion.ifBlank { "?" } }
            Text("バージョン $version", color = GaugeColors.SubText, fontSize = 12.sp)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(16.dp))
    Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = GaugeColors.Accent)
    HorizontalDivider(Modifier.padding(vertical = 6.dp))
}

@Composable
private fun Label(text: String) {
    Text(text, color = GaugeColors.SubText, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
}

@Composable
private fun RadioRow(label: String, detail: String?, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Spacer(Modifier.width(4.dp))
        Column {
            Text(label, color = if (enabled) GaugeColors.Text else GaugeColors.SubText)
            if (detail != null) Text(detail, color = GaugeColors.SubText, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SwitchRow(
    label: String,
    detail: String?,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = if (enabled) GaugeColors.Text else GaugeColors.SubText)
            if (detail != null) Text(detail, color = GaugeColors.SubText, fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

/** "21:00-FF, 22:0000-3FFF" を (サービス, 範囲) の一覧にする。読めない部分は飛ばす */
private fun parseSearchRanges(text: String): List<Pair<Int, IntRange>> =
    text.split(',', '、', ' ').mapNotNull { part ->
        val m = Regex("""^(21|22|30):([0-9A-F]{1,4})-([0-9A-F]{1,4})$""").find(part.trim()) ?: return@mapNotNull null
        val svc = m.groupValues[1].toInt(16)
        val a = m.groupValues[2].toInt(16)
        val b = m.groupValues[3].toInt(16)
        val max = if (svc == 0x22) 0xFFFF else 0xFF
        if (a > b || b > max) null else svc to (a..b)
    }

/**
 * フロート表示の設定。ON にすると、アプリを離れたときに表示中のページのメーターを
 * ほかのアプリやホーム画面の上に出す。「ほかのアプリの上に重ねて表示」の許可が必要。
 */
@Composable
private fun FloatSection(vm: MainViewModel, s: AppSettings) {
    val permission = rememberFloatPermission()

    SwitchRow(
        "メーターをフロート表示",
        "ホームボタンなどでアプリを離れると、表示していたページのメーターを 1 つずつ、ほかのアプリやホーム画面の上に小さく表示します。" +
            "ON のときは起動時の自動接続も ON になります",
        s.floatOnLeave,
    ) { v ->
        vm.updateSettings { it.copy(floatOnLeave = v, autoConnect = if (v) true else it.autoConnect) }
        if (v) permission.request()
    }
    if (s.floatOnLeave && !permission.canDraw) {
        Text(
            "「ほかのアプリの上に重ねて表示」が許可されていないため、フロート表示できません",
            color = GaugeColors.Warn, fontSize = 12.sp,
        )
        OutlinedButton(onClick = permission.openSettings) {
            Text("許可の画面を開く")
        }
    }
    if (s.floatOnLeave) {
        Text(
            "メーターの編集画面で「フロート表示のグループ」を同じにしたメーターは、1 つのウィンドウにまとめて表示します。" +
                "フロート表示の操作 (ウィンドウごと): ドラッグで移動、2 本指または右下の ◢ で大きさ変更、" +
                "タップで「開く」「✕」ボタン、ダブルタップでアプリを開く。位置と大きさはメーターごとに保存されます。" +
                "✕ で閉じたメーターは、次にアプリを離れたときにまた表示されます",
            color = GaugeColors.SubText, fontSize = 12.sp,
        )
        SwitchRow(
            "起動時にフロート表示で始める",
            "アプリを開くと自動で接続し、すぐにホーム画面に戻ってメーターをフロート表示します。" +
                "アプリの画面は、フロート表示の「開く」か通知から出せます",
            s.startInFloat,
        ) { v -> vm.updateSettings { it.copy(startInFloat = v) } }
        FloatSlider("不透明度", s.floatOpacity, 0.2f..1f) { v -> vm.updateSettings { it.copy(floatOpacity = v) } }
        FloatSlider("背景の濃さ", s.floatBackground, 0f..1f) { v -> vm.updateSettings { it.copy(floatBackground = v) } }
    }
}

@Composable
private fun FloatSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    // ドラッグ中は手元の値で動かし、離したときに保存する
    var v by remember(value) { mutableStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(96.dp), fontSize = 14.sp)
        Slider(
            value = v, onValueChange = { v = it }, valueRange = range,
            onValueChangeFinished = { onChange((v * 20).roundToInt() / 20f) },
            modifier = Modifier.weight(1f),
        )
        Text("%.0f%%".format(v * 100), Modifier.width(48.dp), fontSize = 13.sp, color = GaugeColors.SubText)
    }
}


/**
 * 設定のエクスポート / インポート。
 * ダッシュボード (メーターの配置・色・角度・背景画像などすべて) とカスタム PID を 1 つの zip にまとめる。
 */
@Composable
private fun BackupSection(vm: MainViewModel) {
    val toast = rememberToast()
    val busy by vm.backupBusy.collectAsStateWithLifecycle()
    val message by vm.backupMessage.collectAsStateWithLifecycle()
    val pending by vm.pendingImport.collectAsStateWithLifecycle()

    val exporter = rememberFileSaver("application/zip") { target -> vm.exportBackup(target.write) }
    // 今のページだけ (読み込むときは「追加」でページを足せる)
    val currentPage = vm.currentPage()
    val pageExporter = rememberFileSaver("application/zip") { target -> vm.exportBackup(target.write, onlyPage = currentPage?.id) }
    val importer = rememberFileOpener(listOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) { f ->
        vm.loadBackup(f.read)
    }

    Text(
        "ダッシュボード (メーターの配置・色・角度・背景画像など)、カスタム PID、取り込んだフォントを 1 つのファイル (zip) に保存します。" +
            "機種変更や再インストールのときに、画像も含めてそのまま戻せます。" +
            "「今のページだけ」は表示中のページ (と使っているカスタム PID・フォント) だけを保存します。読み込むときに「追加」を選ぶと、今のページに足せます。",
        color = GaugeColors.SubText, fontSize = 12.sp,
    )
    Row(Modifier.padding(vertical = 8.dp)) {
        FilledTonalButton(
            enabled = !busy,
            onClick = {
                val stamp = com.obdmeter.util.DateFmt("yyyyMMdd_HHmm").format(com.obdmeter.util.nowMs())
                exporter("OBDMeter_$stamp.zip")
            },
        ) { Text("エクスポート") }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(
            enabled = !busy && currentPage != null,
            onClick = {
                val stamp = com.obdmeter.util.DateFmt("yyyyMMdd_HHmm").format(com.obdmeter.util.nowMs())
                val safe = (currentPage?.name ?: "page").replace(Regex("[\\\\/:*?\"<>|\\s]"), "_").take(30)
                pageExporter("OBDMeter_page_${safe}_$stamp.zip")
            },
        ) { Text("今のページだけ (${currentPage?.name ?: "-"})", maxLines = 1) }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(
            enabled = !busy,
            onClick = {
                if (!importer()) toast("この端末ではファイルを選ぶ画面を開けません")
            },
        ) { Text("インポート") }
        if (busy) {
            Spacer(Modifier.width(12.dp))
            CircularProgressIndicator(Modifier.size(24.dp).align(Alignment.CenterVertically), strokeWidth = 2.dp)
        }
    }

    pending?.let { b ->
        AlertDialog(
            onDismissRequest = vm::cancelImport,
            title = { Text("設定ファイルを読み込みます") },
            text = {
                Column {
                    Text(
                        "ページ ${b.pageCount} (メーター ${b.gaugeCount})\n" +
                            "カスタム PID ${b.customPidCount}\n" +
                            "背景画像 ${b.imageCount}\n" +
                            "フォント ${b.fontCount}" +
                            (if (b.manifest.exportedAt.isNotBlank()) "\n作成日時 ${b.manifest.exportedAt}" else "") +
                            (if (b.manifest.appVersion.isNotBlank()) "  (バージョン ${b.manifest.appVersion})" else ""),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("置き換え: 今のページとカスタム PID を消して、ファイルの内容にします。", fontSize = 13.sp, color = GaugeColors.SubText)
                    Text("追加: 今の内容は残したまま、ファイルのページとカスタム PID を追加します。", fontSize = 13.sp, color = GaugeColors.SubText)
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { vm.applyImport(ImportMode.MERGE) }) { Text("追加") }
                    TextButton(onClick = { vm.applyImport(ImportMode.REPLACE) }) { Text("置き換え", color = GaugeColors.Warn) }
                }
            },
            dismissButton = { TextButton(onClick = vm::cancelImport) { Text("キャンセル") } },
        )
    }

    message?.let { m ->
        AlertDialog(
            onDismissRequest = vm::clearBackupMessage,
            text = { Text(m) },
            confirmButton = { TextButton(onClick = vm::clearBackupMessage) { Text("OK") } },
        )
    }
}


/** うまくつながらないときの接続テスト。結果は共有ボタンでテキストとして送れる */
@Composable
private fun ConnectionTestSection(vm: MainViewModel) {
    val lines by vm.testLines.collectAsStateWithLifecycle()
    val running by vm.testRunning.collectAsStateWithLifecycle()
    val share = rememberShareText()

    Text(
        "アダプター・ケーブル・車両のどこで止まっているかを調べます。接続中の場合はいったん切断します。" +
            "結果を共有して送ってもらえれば、原因を特定できます。",
        color = GaugeColors.SubText, fontSize = 12.sp,
    )
    FilledTonalButton(onClick = vm::runConnectionTest, enabled = !running, modifier = Modifier.padding(vertical = 8.dp)) {
        Text(if (running) "テスト中…" else "接続テストを実行")
    }

    // BimmerLink などに出ている値が、DME のどの ID にあるかを探す
    Text(
        "BMW の値を探す: BimmerLink などで見える値 (失火カウンタなど) を入力すると、DME の BMW 独自の値を順に読んで、" +
            "その値が入っている ID を探します (数分かかります。エンジン停止・イグニッション ON で実行してください)",
        color = GaugeColors.SubText, fontSize = 12.sp,
    )
    var targetText by remember { mutableStateOf("") }
    OutlinedTextField(
        value = targetText,
        onValueChange = { targetText = it },
        label = { Text("探す値 (カンマ区切り。例: 14,50,27,27,71,37)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    val targets = targetText.split(',', ' ', '、').mapNotNull { it.trim().toDoubleOrNull()?.toLong() }
    var rangeText by remember { mutableStateOf("30:00-FF") }
    OutlinedTextField(
        value = rangeText,
        onValueChange = { rangeText = it.uppercase() },
        label = { Text("探す範囲 (21 / 22 / 30:開始-終了、16進。30 は「30 xx 01」で読む)") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    val ranges = parseSearchRanges(rangeText)
    FilledTonalButton(
        onClick = { vm.runBmwSearch(targets, ranges) },
        enabled = !running && targets.size >= 2 && ranges.isNotEmpty(),
        modifier = Modifier.padding(vertical = 8.dp),
    ) { Text("BMW の値を探す") }

    lines?.let { list ->
        AlertDialog(
            onDismissRequest = vm::closeConnectionTest,
            title = { Text(if (running) "実行中…" else "結果") },
            text = {
                val scroll = rememberScrollState()
                LaunchedEffect(list.size) { scroll.animateScrollTo(scroll.maxValue) }
                Column(Modifier.heightIn(max = 460.dp).guardTapsWhileScrolling(scroll).verticalScroll(scroll)) {
                    list.forEach { l ->
                        Text(
                            l, fontFamily = FontFamily.Monospace, fontSize = 11.sp,
                            color = when {
                                l.startsWith("✗") -> GaugeColors.Warn
                                l.startsWith("○") -> Color(0xFF81C784)
                                l.startsWith("---") || l.startsWith("==") -> GaugeColors.Accent
                                else -> GaugeColors.Text
                            },
                        )
                    }
                    if (running) CircularProgressIndicator(Modifier.padding(8.dp).size(20.dp), strokeWidth = 2.dp)
                }
            },
            confirmButton = {
                Row {
                    TextButton(enabled = !running, onClick = {
                        share("OBD Meter 接続テスト", list.joinToString("\n"))
                    }) { Text("共有") }
                    if (running) TextButton(onClick = vm::stopTest) { Text("中止") }
                    TextButton(enabled = !running, onClick = vm::closeConnectionTest) { Text("閉じる") }
                }
            },
        )
    }
}

/**
 * ページで使っている項目ごとに、車から読む周期を選ぶ。変化が遅い項目 (水温・油温・電圧など) の周期を
 * 長くすると、そのぶん回転数などの速い項目の更新が速くなる
 */
@Composable
private fun PollIntervalSection(vm: MainViewModel, s: AppSettings) {
    val dashboards by vm.dashboards.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    Text(
        "変化が遅い項目 (水温・油温・電圧など) は周期を長くすると、回転数などの速い項目の更新が速くなります。" +
            "「毎回」は表示中は毎サイクル読みます。設定はその項目を使うすべてのメーター・グラフに共通です。",
        color = GaugeColors.SubText, fontSize = 12.sp,
    )
    // 変動時の前後の値を残す変動監視: 監視する項目と、一緒に読む項目
    val captureMonitors = remember(dashboards) {
        dashboards.flatMap { it.gauges }.filter { it.style == com.obdmeter.data.GaugeStyle.MONITOR && it.design.monitorCaptureKeys.isNotEmpty() }
    }
    val monitoredKeys = remember(captureMonitors) { captureMonitors.flatMap { it.chartAllKeys }.toSet() }
    val captureKeys = remember(captureMonitors) { captureMonitors.flatMap { it.design.monitorCaptureKeys }.toSet() }
    val keys = remember(dashboards) {
        dashboards.flatMap { it.gauges }.flatMap { g ->
            com.obdmeter.data.ReadPlan.gaugeKeys(g) + listOfNotNull(g.fallbackKey) +
                (if (g.style == com.obdmeter.data.GaugeStyle.MONITOR) g.design.monitorCaptureKeys else emptyList())
        }.distinct()
            // 失火履歴そのものは読まない (失火カウンタ #1〜#6 から数える) ので、周期は失火カウンタの方で決める
            .filterNot { com.obdmeter.core.DeviceItems.isMisfireLog(it) }
    }
    if (dashboards.any { p -> p.gauges.any { com.obdmeter.core.DeviceItems.isMisfireLog(it.pidKey) } }) {
        Text(
            "失火履歴: 失火履歴そのものは読まず、失火カウンタ #1〜#6 (失火#1〜#6 または 生涯失火#1〜#6) を読んで増えたかを見ます。" +
                "読む間隔はその 6 項目の周期で決まります (ページを表示していない間は 6 項目の周期の短い方、最短 2 秒)。",
            color = GaugeColors.SubText, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
        )
    }
    if (captureMonitors.isNotEmpty()) {
        Text(
            "変動時の記録: 「変動時に記録する項目」は、ここの周期ではなく監視の読み出しと一緒に約 1 秒ごとに読みます " +
                "(1 カウント = 監視する項目の周期。1 秒未満は 1 秒)。前後の値の間隔を変えたいときは、監視する項目の周期を変えてください。",
            color = GaugeColors.SubText, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
        )
    }
    val changed = s.pollIntervalsMs.count { it.value > 0 }
    TextButton(onClick = { open = !open }) {
        Text(if (open) "閉じる" else "項目の一覧を開く (ページで使用中 ${keys.size} 項目、周期を変えたもの $changed 項目)")
    }
    if (!open) return
    // ページで使っていない項目も、名前で探して設定できる (先に設定しておける)
    var query by remember { mutableStateOf("") }
    androidx.compose.material3.OutlinedTextField(
        value = query, onValueChange = { query = it }, singleLine = true,
        placeholder = { Text("ほかの項目を探す (例: ブースト、水温、5A2C)") },
        modifier = Modifier.fillMaxWidth(),
    )
    val shownKeys = if (query.isBlank()) {
        // 使用中の項目 + 周期を変えてある項目
        (keys + s.pollIntervalsMs.keys).distinct()
    } else {
        val q = query.trim()
        catalog.all.filter { it.name.contains(q, ignoreCase = true) || it.shortName.contains(q, ignoreCase = true) ||
            it.key.contains(q, ignoreCase = true) }.map { it.key }.take(40)
    }
    if (query.isNotBlank() && shownKeys.isEmpty()) Text("見つかりません", color = GaugeColors.SubText, fontSize = 12.sp)
    val options = listOf(0 to "毎回", 500 to "0.5秒", 1000 to "1秒", 2000 to "2秒", 5000 to "5秒", 10000 to "10秒", 30000 to "30秒")
    shownKeys.forEach { key ->
        val def = catalog.get(key)
        val cur = s.pollIntervalsMs[key] ?: 0
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Text(def?.name ?: key, fontSize = 14.sp)
            if (def?.slow == true && cur == 0) Text("既定では 8 サイクルに 1 回読みます", color = GaugeColors.SubText, fontSize = 11.sp)
            if (key in monitoredKeys) Text(
                "変動時の記録の 1 カウントの間隔にもなります (今は約 ${maxOf(cur, 1000) / 1000} 秒)",
                color = GaugeColors.Accent, fontSize = 11.sp,
            )
            if (key in captureKeys && key !in monitoredKeys) Text(
                "変動時の記録では、この周期ではなく監視の読み出しと一緒に読みます (表示用の周期だけ変わります)",
                color = GaugeColors.Accent, fontSize = 11.sp,
            )
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                options.forEach { (ms, label) ->
                    FilterChip(cur == ms, {
                        vm.updateSettings { st ->
                            st.copy(pollIntervalsMs = if (ms == 0) st.pollIntervalsMs - key else st.pollIntervalsMs + (key to ms))
                        }
                    }, { Text(label) }, Modifier.padding(end = 6.dp))
                }
            }
        }
    }
}



/** ライト連動の発光 ON / OFF (車載ナビ。画面が夜用になるのを読む) */
@Composable
private fun GlowLinkSection(vm: MainViewModel) {
    val light = vm.core.platform.displayLight ?: return
    val settings by vm.settings.collectAsStateWithLifecycle()
    val now by light.collectAsStateWithLifecycle()
    Text("ライト連動 (発光の ON / OFF)", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
    Text(
        "車載ナビがライトの点灯で画面を夜用 (暗く) にするのに合わせて、全ページのメーターの発光を切り替えます (ライト ON で発光 ON)。" +
            "ナビによって、ナイトモードが切り替わるものと、画面の明るさの設定値だけが下がるものがあります。" +
            "下の「今の状態」がライトの ON / OFF で変わる方を選んでください。切り替わったときだけ変えるので、そのあと発光ボタンで手で切り替えることもできます。",
        color = GaugeColors.SubText, fontSize = 12.sp,
    )
    Text(
        "今の状態: ナイトモード ${if (now.nightMode) "ON" else "OFF"}・画面の明るさ ${now.brightness ?: "読めません"}" +
            (com.obdmeter.data.GlowLinkRule.lightOn(now, settings)?.let { if (it) " → ライト ON とみなす" else " → ライト OFF とみなす" } ?: ""),
        modifier = Modifier.padding(top = 6.dp),
    )
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp)) {
        com.obdmeter.data.GlowLink.entries.forEach { m ->
            FilterChip(settings.glowLink == m, { vm.updateSettings { it.copy(glowLink = m) } }, { Text(m.label) }, Modifier.padding(end = 6.dp))
        }
    }
    if (settings.glowLink == com.obdmeter.data.GlowLink.BRIGHTNESS) {
        Text("この値以下ならライト ON: ${settings.glowLinkBrightness}", modifier = Modifier.padding(top = 6.dp))
        Slider(
            value = settings.glowLinkBrightness.toFloat(),
            onValueChange = { v -> vm.updateSettings { it.copy(glowLinkBrightness = v.roundToInt()) } },
            valueRange = 0f..255f,
        )
        Text("ライト OFF のときと ON のときの「画面の明るさ」の間の値にしてください。", color = GaugeColors.SubText, fontSize = 12.sp)
    }
    if (settings.glowLink == com.obdmeter.data.GlowLink.SYSTEM_VALUE) {
        Text(
            if (settings.glowLinkKey.isEmpty()) "まだ選んでいません。下の「ライトで変わる値を調べる」で選んでください。"
            else "${settings.glowLinkKey} が「${settings.glowLinkValue}」のときライト ON (今: ${now.custom ?: "読めません"})",
            fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
        )
    }
    if (settings.glowLink == com.obdmeter.data.GlowLink.TIME || settings.glowLink == com.obdmeter.data.GlowLink.TIME_CAR_LIGHT) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            GlowTimeField("ライト ON の時刻", settings.glowLinkOnTime, Modifier.weight(1f)) { t -> vm.updateSettings { it.copy(glowLinkOnTime = t) } }
            Spacer(Modifier.width(8.dp))
            GlowTimeField("ライト OFF の時刻", settings.glowLinkOffTime, Modifier.weight(1f)) { t -> vm.updateSettings { it.copy(glowLinkOffTime = t) } }
        }
        val inTime = com.obdmeter.data.GlowLinkRule.inNightTime(settings, com.obdmeter.util.nowMs())
        Text(
            "ON の時刻から OFF の時刻までをライト ON とみなします (日をまたいでも可、日本時間)。今: ${if (inTime) "ライト ON の時間" else "ライト OFF の時間"}" +
                if (settings.glowLink == com.obdmeter.data.GlowLink.TIME_CAR_LIGHT) "。それ以外の時間でも、車のライトが点いていればライト ON にします (トンネルなど)" else "",
            color = GaugeColors.SubText, fontSize = 12.sp,
        )
    }
    if (settings.glowLink.usesCar) {
        val values by vm.core.values.collectAsStateWithLifecycle()
        val v = values[com.obdmeter.core.BmwItems.FRM_LIGHT_KEY]
        Text(
            "車のライト (FRM の KL58G): " + when { v == null -> "まだ読めていません (車と接続中に読みます)"; v >= 0.5 -> "ON"; else -> "OFF" },
            fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
        )
        Text("車のライトを読む間隔: ${settings.glowLinkCarIntervalSec} 秒", modifier = Modifier.padding(top = 6.dp))
        Slider(
            value = settings.glowLinkCarIntervalSec.toFloat(),
            onValueChange = { v -> vm.updateSettings { it.copy(glowLinkCarIntervalSec = (v / 5f).roundToInt().coerceAtLeast(1) * 5) } },
            valueRange = 5f..300f,
        )
        Text(
            "FRM にランプの状態を問い合わせて読みます (読むだけで書き込みはしません)。" +
                "ただし頻繁に問い合わせると、FRM の球切れ検知が誤って「ウィンカー故障」などを記録・警告することがあります。間隔は長めにしてください (既定 30 秒)。",
            color = GaugeColors.Warn, fontSize = 12.sp,
        )
    }
    GlowLinkProbe(vm)
    if (settings.glowLink != com.obdmeter.data.GlowLink.OFF) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("逆にする (ライト ON で発光 OFF)", Modifier.weight(1f))
            Switch(settings.glowLinkInvert, { v -> vm.updateSettings { it.copy(glowLinkInvert = v) } })
        }
    }
}


/** 時刻 "HH:MM" の入力 (正しい形になったときだけ保存) */
@Composable
private fun GlowTimeField(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) {
    var text by remember { mutableStateOf(value) }
    val ok = com.obdmeter.data.GlowLinkRule.parseTime(text) != null
    OutlinedTextField(
        value = text,
        onValueChange = { t ->
            text = t
            com.obdmeter.data.GlowLinkRule.parseTime(t)?.let { m -> onChange("%02d:%02d".format(m / 60, m % 60)) }
        },
        label = { Text(label) },
        isError = !ok,
        supportingText = { Text(if (ok) "例: 17:30" else "HH:MM の形で入れてください", fontSize = 11.sp) },
        singleLine = true,
        modifier = modifier,
    )
}

/**
 * ライト連動の調査: 30 秒の間、端末の設定値・システムの値を 1 秒ごとに読み、変わったものを並べる。
 * その間にライトを ON / OFF してもらい、ライトに合わせて変わった値を選ぶ
 */
@Composable
private fun GlowLinkProbe(vm: MainViewModel) {
    val platform = vm.core.platform
    val scope = rememberCoroutineScope()
    var left by remember { mutableStateOf(0) }
    var changes by remember { mutableStateOf<List<Pair<String, List<String>>>?>(null) }
    OutlinedButton(
        enabled = left == 0,
        onClick = {
            scope.launch {
                val base = platform.systemValues() ?: return@launch
                val seen = LinkedHashMap<String, MutableList<String>>()
                for (i in 30 downTo 1) {
                    left = i
                    kotlinx.coroutines.delay(1000)
                    val now = platform.systemValues() ?: break
                    for ((k, v) in now) {
                        val b = base[k] ?: ""
                        if (v != b || k in seen) {
                            val list = seen.getOrPut(k) { mutableListOf(b) }
                            if (list.last() != v) list += v
                        }
                    }
                }
                left = 0
                // 行ったり来たりした (2 種類の値の) ものほど上に
                changes = seen.entries.map { it.key to it.value }
                    .sortedWith(compareBy<Pair<String, List<String>>> { if (it.second.distinct().size == 2) 0 else 1 }.thenByDescending { it.second.size })
            }
        },
        modifier = Modifier.padding(top = 8.dp),
    ) { Text(if (left > 0) "調べています… ライトを ON / OFF してください (残り $left 秒)" else "ライトで変わる値を調べる (30 秒)") }
    Text(
        "押してから 30 秒の間に、ライトを 2〜3 回 ON / OFF してください。その間に変わった端末の値を下に並べます。" +
            "ライトに合わせて変わったものを見つけたら、ライト ON のときの値を押すと、その値で連動します。",
        color = GaugeColors.SubText, fontSize = 12.sp,
    )
    changes?.let { list ->
        if (list.isEmpty()) Text("変わった値はありませんでした (この端末では、アプリから見える値ではライトが分かりません)", fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        list.take(30).forEach { (key, values) ->
            Column(Modifier.padding(top = 6.dp)) {
                Text(key, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(values.joinToString(" → ").take(200), fontSize = 12.sp, color = GaugeColors.SubText)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    values.distinct().take(4).forEach { v ->
                        TextButton(onClick = {
                            vm.updateSettings { it.copy(glowLink = com.obdmeter.data.GlowLink.SYSTEM_VALUE, glowLinkKey = key, glowLinkValue = v) }
                        }) { Text("「${v.take(20)}」のときライト ON") }
                    }
                }
            }
        }
    }
}


/** iDrive で地図を操作する (地図操作モード) の設定と、キーの割り当て */
@Composable
private fun MapKeySection(vm: MainViewModel) {
    val s by vm.settings.collectAsState()
    val learning by vm.mapKeyLearning.collectAsState()
    Section("iDrive で地図を操作")
    Text(
        "地図のあるページで iDrive を押し込むと「地図操作モード」になり、回すと拡大・縮小、倒すと地図が動きます。" +
            "もう一度押し込む・戻るで、ページめくりに戻ります。割り当ては「覚えさせる」を押してから iDrive を操作すると変えられます。",
        color = GaugeColors.SubText, fontSize = 12.sp,
    )
    var timeout by remember(s.mapModeTimeoutSec) { mutableStateOf(s.mapModeTimeoutSec) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("操作しなくなってから抜けるまで", Modifier.weight(1f), fontSize = 14.sp)
        Text("${timeout.roundToInt()} 秒", fontSize = 13.sp, color = GaugeColors.SubText)
    }
    Slider(
        value = timeout, onValueChange = { timeout = it }, valueRange = 5f..60f,
        onValueChangeFinished = { vm.updateSettings { it.copy(mapModeTimeoutSec = timeout.roundToInt().toFloat()) } },
    )
    // 1 回倒したときに動かす量 (左右・上下)
    for ((label, cur, setter) in listOf<Triple<String, Float, (AppSettings, Float) -> AppSettings>>(
        Triple("1 回で動かす量 (左右)", s.mapPanStepX) { st, v -> st.copy(mapPanStepX = v) },
        Triple("1 回で動かす量 (上下)", s.mapPanStepY) { st, v -> st.copy(mapPanStepY = v) },
    )) {
        var step by remember(cur) { mutableStateOf(cur) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 14.sp)
            Text("地図の ${(step * 100).roundToInt()}%", fontSize = 13.sp, color = GaugeColors.SubText)
        }
        Slider(
            value = step, onValueChange = { step = it }, valueRange = 0.02f..0.5f,
            onValueChangeFinished = { val v = (step * 100).roundToInt() / 100f; vm.updateSettings { setter(it, v) } },
        )
    }
    SwitchRow("抜けたら現在地に戻す", "OFF にすると、動かした地図のまま (しばらくさわらなければ地図の設定の秒数で戻ります)", s.mapModeRecenterOnExit) { v ->
        vm.updateSettings { it.copy(mapModeRecenterOnExit = v) }
    }
    for (a in com.obdmeter.data.MapKeyAction.entries) {
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(a.label, fontSize = 14.sp)
                Text(
                    s.mapKeysFor(a).joinToString(" / ") { it.removePrefix("KEYCODE_") } + if (s.mapKeys.containsKey(a.name)) "" else " (既定)",
                    color = GaugeColors.SubText, fontSize = 11.sp,
                )
            }
            if (learning == a) {
                TextButton(onClick = { vm.mapKeyLearning.value = null }) { Text("iDrive を操作… (やめる)") }
            } else {
                TextButton(onClick = { vm.mapKeyLearning.value = a }) { Text("覚えさせる") }
                if (s.mapKeys.containsKey(a.name)) TextButton(onClick = { vm.setMapKey(a, null) }) { Text("既定") }
            }
        }
    }
}
