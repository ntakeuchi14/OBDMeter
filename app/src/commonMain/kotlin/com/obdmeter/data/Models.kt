package com.obdmeter.data

import com.obdmeter.core.PidDef
import com.obdmeter.core.Pids
import kotlinx.serialization.Serializable

/** 接続方式 */
enum class ConnectionType(val label: String) {
    SIMULATOR("シミュレーター (車なしで動作確認)"),
    USB("USB 接続"),
    WIFI("Wi-Fi 接続 (MHD の Wi-Fi アダプターなど)"),
}

/** USB で使うアダプターの種類 (設定で切り替え) */
enum class UsbAdapter(val label: String, val detail: String) {
    OBDLINK("OBDLink SX / EX (ELM327 互換)", "汎用 OBD2。E90 では最も確実な方式"),
    DCAN("K+DCAN ケーブル (INPA 互換)", "BMW-FAST で DME に直接問い合わせ。実験的"),
}

data class AppSettings(
    val connectionType: ConnectionType = ConnectionType.SIMULATOR,
    val usbAdapter: UsbAdapter = UsbAdapter.OBDLINK,
    // --- OBDLink / ELM327 ---
    val elmBaudRate: Int = 115200,
    /** ATSP の値。2007/03 以降の E90 (D-CAN) に合わせて CAN 11bit 500k を既定にする */
    val elmProtocol: String = "6",
    val elmSingleResponseHint: Boolean = true,
    // --- K+DCAN ---
    val dcanTargetAddress: Int = 0x12,
    val dcanEcho: Boolean = true,
    // --- Wi-Fi アダプター ---
    /** 接続先の IP。空 = つながっている Wi-Fi のゲートウェイ (アダプター自身であることが多い) */
    val wifiHost: String = "",
    /** 接続先のポート (ELM327 互換の Wi-Fi アダプターは 35000 が多い) */
    val wifiPort: Int = 35000,
    // --- 共通 ---
    val autoReconnect: Boolean = true,
    /** 接続したときに、メーターの針・数値を最小 → 最大 → 最小と一度振る (スイープ) */
    val sweepOnConnect: Boolean = false,
    /** スイープのとき、車のメーターパネルもセルフテストで振る (BMW E8x / E9x、停車中だけ) */
    val sweepCluster: Boolean = false,
    /** アプリ起動時に自動で接続する */
    val autoConnect: Boolean = false,
    /** ダッシュボード上部のバーを常に表示する (OFF なら右上のボタンで呼び出す) */
    val alwaysShowToolbar: Boolean = false,
    /** イグニッション OFF でもアダプターに接続し、車両が応答するまで待つ */
    val waitForVehicle: Boolean = true,
    /** 待機の上限 (分)。0 = 無制限。待機中も車両に問い合わせるので、バッテリー保護のため */
    val waitTimeoutMin: Int = 15,
    val keepScreenOn: Boolean = true,
    // --- フロート表示 (ほかのアプリやホーム画面の上にメーターを出す) ---
    /** フロート表示するページの id (null = 先頭のページ) */
    val floatPageId: Long? = null,
    /** メーターごとのフロート表示の位置・大きさ (キーはメーターの id)。無いメーターは自動で並べる */
    val floatPlacements: Map<Long, FloatPlacement> = emptyMap(),
    /** フロート表示全体の不透明度 (0.2〜1) */
    val floatOpacity: Float = 1f,
    /** フロート表示の背景の濃さ (0 = 透明) */
    val floatBackground: Float = 0f,
    /**
     * フロート表示: ホームボタンなどでアプリを離れたら、表示していたページのメーターを
     * ほかのアプリやホーム画面の上に小さなウィンドウで出す。ON のときは起動時の自動接続も ON 扱い
     */
    val floatOnLeave: Boolean = false,
    /** アプリを起動したら、すぐにホーム画面に戻ってフロート表示で始める (フロート表示が ON のときだけ) */
    val startInFloat: Boolean = false,
    /** iDrive (ダイヤル・方向キー) でダッシュボードのページを切り替える */
    val keyPageNav: Boolean = true,
    /** iDrive で地図を操作するときのキーの割り当て ([MapKeyAction] の名前 → 入力の名前。無い操作は既定の割り当て) */
    val mapKeys: Map<String, List<String>> = emptyMap(),
    /** 地図操作モードを、iDrive をさわらなくなってから抜けるまでの秒数 */
    val mapModeTimeoutSec: Float = 15f,
    /** 地図操作モードを抜けたら現在地に戻す */
    val mapModeRecenterOnExit: Boolean = true,
    /** 地図操作モードで 1 回倒したときに動かす量 (地図の幅・高さに対する比率) 左右 / 上下 */
    val mapPanStepX: Float = 0.2f,
    val mapPanStepY: Float = 0.1f,
    /** レイアウト編集で、移動・大きさ変更を吸着させる間隔 ([Layout.GRID_STEPS]、単位) */
    val gridStep: Int = Layout.SCALE,
    /** 再現する画面の大きさ "幅x高さx倍率" (空 = 端末・ウィンドウの大きさのまま) */
    val screenSize: String = "",
    /** ライト (ヘッドライト・スモール) 連動で発光を ON / OFF する方法 */
    val glowLink: GlowLink = GlowLink.OFF,
    /** 画面の明るさで判定するとき、この値以下ならライト ON とみなす (0〜255) */
    val glowLinkBrightness: Int = 100,
    /** 逆にする (ライト ON で発光 OFF) */
    val glowLinkInvert: Boolean = false,
    /** 端末の値で判定するときの値の名前 ("system:名前" / "global:名前" / "secure:名前" / "prop:名前") */
    val glowLinkKey: String = "",
    /** 端末の値がこれのときライト ON */
    val glowLinkValue: String = "",
    /** 時刻で切り替えるとき: ライト ON にする時刻・OFF にする時刻 ("HH:MM") */
    val glowLinkOnTime: String = "17:00",
    val glowLinkOffTime: String = "06:00",
    /** 車のライト (FRM) を読む間隔 (秒)。FRM に頻繁に問い合わせると、ウィンカーなどの球切れ検知が誤って故障を記録することがある */
    val glowLinkCarIntervalSec: Int = 30,
    /** 項目ごとの取得周期 (項目キー → ミリ秒)。無い項目は毎回 (遅い項目は 8 回に 1 回) */
    val pollIntervalsMs: Map<String, Int> = emptyMap(),
    /** 最後に表示していたダッシュボードのページ (次の起動時にこのページから始める) */
    val lastPageId: Long? = null,
) {
    /** 起動時に自動接続するか (フロート表示が ON なら常に接続する) */
    val autoConnectEffective: Boolean get() = autoConnect || floatOnLeave

    companion object {
        val ELM_BAUD_RATES = listOf(9600, 38400, 115200, 230400, 500000, 1000000, 2000000)
        val ELM_PROTOCOLS = listOf(
            "0" to "自動判別",
            "6" to "ISO 15765-4 CAN 11bit 500k (2007/03 以降の E90)",
            "5" to "ISO 14230-4 KWP 高速初期化 (2007/03 以前の E90)",
            "4" to "ISO 14230-4 KWP 5baud 初期化",
            "3" to "ISO 9141-2",
        )
    }
}

enum class GaugeStyle(val label: String) {
    ANALOG("アナログ"),
    BAR("バー"),
    DIGITAL("デジタル"),
    /** 2 値ランプ: 条件式を満たすと点灯 */
    LAMP("ランプ"),
    /** 折れ線グラフ: 複数項目の推移 */
    CHART("折れ線グラフ"),
    /** 値テーブル: 項目名・値・単位を縦に並べる (最大行数を超えたら段組み) */
    TABLE("値テーブル"),
    /** 変動監視: 複数項目の値が変わった回数を期間ごとにランキング表示 (記録はメーターを削除するまで残す) */
    MONITOR("変動監視"),
    /** ボタン: タップで操作する (見た目はランプと同じ) */
    BUTTON("ボタン"),
    /** 画像: 画像を置くだけ (項目の値は使わない) */
    IMAGE("画像"),
    /** 地図: 現在地を中心にした Google マップ (進行方向が上)。項目は読まない */
    MAP("地図"),
    /** 折れ線メーター: 目盛りが折れ線 (角の位置を角度と距離で指定) に沿って並び、針がその上を動く (BMW のデジタルメーター風) */
    POLY("折れ線メーター"),
}

/** 折れ線メーターの角: 中心から見た角度 (12 時 = 0°、時計回り) と距離 (枠の端 = 1。横は幅、縦は高さの半分が 1) */
@Serializable
data class PolyPoint(val angle: Float, val dist: Float)

/** ライト連動で発光を切り替える方法 (車載ナビはライトを点けると画面を夜用にする) */
enum class GlowLink(val label: String) {
    OFF("連動しない"),
    /** Android のナイトモード (ダークモード) が ON になったらライト ON */
    NIGHT_MODE("ナイトモード"),
    /** 画面の明るさの設定値が下がったらライト ON */
    BRIGHTNESS("画面の明るさ"),
    /** 端末の設定値・システムの値のうち、調べて選んだもの ([AppSettings.glowLinkKey]) が決めた値になったらライト ON */
    SYSTEM_VALUE("端末の値 (調べて選ぶ)"),
    /** 車の FRM (フットウェルモジュール) からライト (イルミネーション = KL58G) の状態を読む */
    CAR_LIGHT("車のライト (FRM)"),
    /** 決めた時刻で切り替える ([AppSettings.glowLinkOnTime] 〜 [AppSettings.glowLinkOffTime] がライト ON) */
    TIME("時刻"),
    /** 時刻 + 車のライト: 決めた時刻の間か、車のライトが点いていればライト ON (昼間のトンネルなど) */
    TIME_CAR_LIGHT("時刻 + 車のライト (FRM)"),
    ;

    /** 車の FRM に問い合わせる */
    val usesCar: Boolean get() = this == CAR_LIGHT || this == TIME_CAR_LIGHT
}

/** ボタンを押したときの動作 */
enum class ButtonAction(val label: String) {
    /** 全ページのメーターの最大値 (ピーク値) をリセットする */
    RESET_PEAKS("全ページの最大値をリセット"),
    /** このページのメーターの発光 (数値・目盛り・針) を ON / OFF する (各メーターの発光の設定値は残す) */
    TOGGLE_GLOW("このページの発光の ON / OFF"),
}

/** 発光の ON / OFF ボタンで、前景色をまとめて変える部分 */
enum class ColorPart(val label: String) {
    TICKS("目盛り"),
    LABELS("目盛りの数字"),
    NAME("名前"),
    UNIT("単位"),
    /** 旧: すべての表示形式の数値 (以前の保存データ用。今は下の表示形式ごとのものを使う) */
    VALUE("数値"),
    VALUE_ANALOG("数値 (アナログ)"),
    VALUE_BAR("数値 (バー)"),
    VALUE_DIGITAL("数値 (デジタル)"),
    VALUE_LAMP("数値 (ランプ)"),
    VALUE_TABLE("数値 (値テーブル)"),
    VALUE_MONITOR("数値 (変動監視)"),
    NEEDLE("針"),
    ACCENT("値の弧・バー"),
    PEAK("最大値の印・文字"),
    ;

    companion object {
        /** 表示形式ごとの数値 */
        val VALUES: List<ColorPart> get() = listOf(VALUE_ANALOG, VALUE_BAR, VALUE_DIGITAL, VALUE_LAMP, VALUE_TABLE, VALUE_MONITOR)

        /** 画面で選べるもの (旧「数値」は出さない) */
        val SELECTABLE: List<ColorPart> get() = entries.filter { it != VALUE }

        /** 旧「数値」を表示形式ごとの数値に置き換える */
        fun normalize(parts: Collection<ColorPart>): Set<ColorPart> =
            if (VALUE in parts) (parts - VALUE + VALUES).toSet() else parts.toSet()

        /** 表示形式 [style] の数値の部分 */
        fun valueOf(style: GaugeStyle): ColorPart? = when (style) {
            GaugeStyle.ANALOG -> VALUE_ANALOG
            GaugeStyle.BAR -> VALUE_BAR
            GaugeStyle.DIGITAL -> VALUE_DIGITAL
            GaugeStyle.LAMP -> VALUE_LAMP
            GaugeStyle.TABLE -> VALUE_TABLE
            GaugeStyle.MONITOR -> VALUE_MONITOR
            else -> null
        }
    }
}

/** 数値の代わりに出す文字。計測値 x が条件 [condition] (例: `x == 0`) に合うとき、数値の代わりに [text] を出す */
@Serializable
data class ValueText(val condition: String = "", val text: String = "")

/** 目盛りの可変間隔の点: 値 [value] を目盛りの始めから [pos] (0〜1) の位置に置く (点と点の間は直線でつなぐ) */
@Serializable
data class ScalePoint(val value: Double, val pos: Float)

/** アナログ時計の針 1 本 ([length] は目盛りまでの長さに対する比率、[width] は針の太さの倍率。[color] = null は針の色) */
@Serializable
data class ClockHand(val show: Boolean = true, val color: Long? = null, val length: Float = 1f, val width: Float = 1f)

/**
 * メーター 1 個ごとの見た目の上書き設定。null の項目は PID 定義の既定値を使う。
 */
@Serializable
data class GaugeDesign(
    /** 表示名 */
    val label: String? = null,
    /** 目盛りの範囲 */
    val min: Double? = null,
    val max: Double? = null,
    /** true なら警告値は PID 定義の既定値。false なら下の 2 つ (null = 警告なし) を使う */
    val useDefaultWarn: Boolean = true,
    val warnAbove: Double? = null,
    val warnBelow: Double? = null,
    /** 小数点以下の桁数 */
    val decimals: Int? = null,
    /** メーターの色 (ARGB)。null = 既定の水色 */
    val color: Long? = null,

    // ---- 角度 (アナログ) : 12 時 = 0°、時計回りが正 ----
    val startAngle: Float = -120f,
    val endAngle: Float = 120f,
    /** アナログ: 開始角度から終了角度へ反時計回りに進む (下側の扇形を左から右へ動かすときなど) */
    val counterClockwise: Boolean = false,

    // ---- 目盛り ----
    /** 主目盛りの区間数。null = 範囲から自動 */
    val majorDivisions: Int? = null,
    /** 主目盛りの間の小目盛りの数 */
    val minorDivisions: Int = 0,
    /** 主目盛りの間の真ん中の小目盛りを長く描く (小目盛りの数が奇数のとき) */
    val midTick: Boolean = false,
    /** 真ん中の小目盛りの長さ (主目盛りの長さに対する比率) */
    val midTickLength: Float = 0.7f,
    /** アナログ: 目盛りの外側に、最小から最大まで線を引く (色は目盛りと同じ) */
    val scaleOutline: Boolean = false,
    /** 目盛りの可変間隔 (アナログ)。null = 等間隔 */
    val scaleWarp: List<ScalePoint>? = null,
    /** アナログ: 主目盛り・小目盛りの長さ (標準 = 1.0) */
    val majorTickLength: Float = 1f,
    val minorTickLength: Float = 1f,
    /** アナログ: 数字と目盛りの距離の増減 (直径に対する比率、標準 = 0) */
    val labelGap: Float = 0f,
    /** アナログ: 主目盛り・小目盛りの太さ (標準 = 1.0) */
    val majorTickWidth: Float = 1f,
    val minorTickWidth: Float = 1f,
    /** アナログ: 数字を主目盛り何本おきに出すか (1 = すべて。最大値の数字は必ず出す) */
    val labelEvery: Int = 1,
    /** アナログ: 数字の置き方 "RADIAL" = 目盛りの内側 (中心寄り)、"RIGHT" = 目盛りの内側の端の右 (左寄せ) */
    val labelAnchor: String = "RADIAL",
    /** アナログ: 数字の位置のずれ (直径に対する比率) */
    val labelOffsetX: Float = 0f,
    val labelOffsetY: Float = 0f,
    /** アナログ: 単位を最大値の数字のすぐ右に出す (数値の下ではなく) */
    val unitAtLastLabel: Boolean = false,
    val showLabels: Boolean = true,
    /** 目盛りを描く位置 (外周 = 1.0)。背景画像の枠の内側に合わせる */
    val tickRadius: Float = 1f,
    val tickColor: Long? = null,
    val labelColor: Long? = null,
    /** 目盛り数字の大きさ (1.0 = 標準) */
    val labelSize: Float = 1f,

    // ---- リング・弧 ----
    val ring: RingStyle = RingStyle.NONE,
    val ringColor: Long? = null,
    /** リングの太さ (1.0 = 標準) */
    val ringThickness: Float = 1f,
    /** リングの立体感 (0 = 平ら、1 = 強い陰影)。メタル・太線で使う */
    val ringDepth: Float = 0.6f,
    /** メタルの内側の段 (凹んだ部分) の幅。リング全体に対する比率 (0 = 段なし) */
    val ringInner: Float = 0.4f,
    /** 目盛りに沿った下地の弧 */
    val showTrack: Boolean = true,
    /** 現在値まで伸びる色付きの弧 */
    val showValueArc: Boolean = true,
    /** 弧の太さ (1.0 = 標準) */
    val arcWidth: Float = 1f,

    // ---- レッドゾーン ----
    val showRedZone: Boolean = true,
    /** null なら警告値 (上限〜最大、または最小〜下限) を使う */
    val redZoneFrom: Double? = null,
    val redZoneTo: Double? = null,
    val redZoneColor: Long? = null,

    // ---- 針 ----
    val showNeedle: Boolean = true,
    val needleColor: Long? = null,
    /** 針の長さ (1.0 = 目盛りまで) */
    val needleLength: Float = 1f,
    /** 針の太さ (1.0 = 標準) */
    val needleWidth: Float = 1f,
    /** 中心から反対側に出る尾の長さ (針の長さに対する比率) */
    val needleTail: Float = 0.12f,
    /** 針の根元の位置 (中心からの距離。目盛りまで = 1、0 = 中心から)。0 より大きいと中心を空けて外側だけに針を描く (尾は無し) */
    val needleStart: Float = 0f,
    /** 針をメーター本体と同じ重なり順に描く (false = 既定。針はほかのメーターより手前に描く) */
    val needleSameZ: Boolean = false,
    /** 針の画像 (画像の中心を針の軸にして回す)。null = 線の針 */
    val needleImage: String? = null,
    /** 針の画像の大きさ (メーターの直径 = 1。縦横比はそのまま) */
    val needleImageScale: Float = 1f,
    /** 針の画像で、針が向いている方向 (12 時 = 0°、時計回り)。画像の針が真上を向いていれば 0 */
    val needleImageAngle: Float = 0f,
    /** 針の画像の中での回転軸の位置 (左端 0〜右端 1 / 上端 0〜下端 1。既定は画像の中心) */
    val needleImagePivotX: Float = 0.5f,
    val needleImagePivotY: Float = 0.5f,
    /** 中心のノブの色。null = 針と同じ色 */
    val knobColor: Long? = null,
    /** ノブの大きさ (1.0 = 標準、0 = なし) */
    val knobSize: Float = 1f,
    /**
     * 針の回転の中心の位置 (メーターの中心からのずれ。メーターの直径に対する比率、右・下が +)。
     * 目盛り・弧も一緒にここを中心に描く (文字盤・リング・名前・数値はメーターの中心のまま)
     */
    val pivotX: Float = 0f,
    val pivotY: Float = 0f,
    /** アナログ: 目盛りの縦横比 (縦の半径 / 横の半径。1 = 真円、小さいほど横長の楕円) */
    val scaleRoundness: Float = 1f,
    /** アナログ: 背景からのくぼみの強さ (0 = なし〜1)。縁から内側に影を落とし、下の縁を明るくする */
    val recessDepth: Float = 0f,
    /** バー・デジタル・地図のくぼみの角の丸み (短い辺に対する割合、0 = 角ばった四角) */
    val recessCorner: Float = 0.08f,
    /** アナログ: ガラスの反射の強さ (0 = なし〜1) */
    val glassStrength: Float = 0f,
    /** アナログ: ガラスに映る光の来る向き (12 時 = 0°、時計回り) */
    val glassAngle: Float = -40f,
    /** アナログ: ガラスの大きさ (メーターの外周 = 1)。null = 外周リングの内側 (1 にするとリングの上まで覆う) */
    val glassSize: Float? = null,

    // ---- ピーク値 ----
    /** これまでの最大値の位置に印を付ける (メーターを長押しでリセット) */
    val showPeak: Boolean = false,
    /** ピーク値 (最大値) を、ページを切り替えても覚えておく (アプリを終了すると消える) */
    val peakKeep: Boolean = false,
    /** 最大値の位置に印を描く */
    val peakMarkShow: Boolean = true,
    /** アナログ: 最大値の位置に針を残す */
    val peakNeedle: Boolean = false,
    /** 最大値の針の色 (null = 印の色を半透明に) */
    val peakNeedleColor: Long? = null,
    /** 最大値の針の長さ・太さ (針の設定に対する倍率) */
    val peakNeedleLength: Float = 1f,
    val peakNeedleWidth: Float = 1f,
    /** 最大値の印・針を描く時間 (秒、0 = ずっと)。描いている間に最大値を超えたら、そこから数え直す */
    val peakHoldSec: Float = 0f,
    /** エンジンが止まっている間 (回転数 400 rpm 未満) は最大値を記録しない */
    val peakEngineRunningOnly: Boolean = false,
    val peakColor: Long? = null,
    /** バー: 最大値の印の太さ・長さ (1 = 標準) */
    val peakMarkWidth: Float = 1f,
    val peakMarkLength: Float = 1f,
    /** 最大値を数字でも表示する */
    val showPeakValue: Boolean = false,
    /** 最大値の文字の色 (null = 印の色と同じ) */
    val peakTextColor: Long? = null,
    /** 最大値の文字の大きさ (1 = 標準) */
    val peakTextSize: Float = 1f,
    /** 最大値の文字の位置のずれ (メーターの幅・高さに対する割合。右・下が +) */
    val peakTextX: Float = 0f,
    val peakTextY: Float = 0f,
    /**
     * 最大値を更新したら、落ち着いてから (更新が止まってから) しばらく大きく出す:
     * "OFF" / "CARD" (メーターいっぱい) / "SCREEN" (画面いっぱい)
     */
    val peakPop: String = "OFF",
    /** 大きく出す時間 (秒) */
    val peakPopSec: Float = 3f,
    /** 上がっている間も出す (下がって更新が止まってから [peakPopSec] で消す) */
    val peakPopLive: Boolean = false,
    /** 大きく出す最大値の文字の色 (null = 最大値の文字の色) */
    val peakPopColor: Long? = null,
    /** 大きく出すときの背景の色 (null = 黒) と濃さ (0 = 透明) */
    val peakPopBgColor: Long? = null,
    val peakPopBgAlpha: Float = 0.6f,
    /** アナログ: タップしたら今の値と最大値をメーターいっぱいに大きく出す */
    val tapPop: Boolean = false,
    /** タップで出すときの文字の色 (null = 数値の色)・背景の色 (null = 黒)・背景の濃さ・出す時間 (秒) */
    val tapPopColor: Long? = null,
    val tapPopBgColor: Long? = null,
    val tapPopBgAlpha: Float = 0.6f,
    val tapPopSec: Float = 3f,
    /** タップに加えて、ページを切り替えて表示したとき・最初に表示したときにも出す */
    val tapPopOnShow: Boolean = false,
    /** 大きく出す最大値の最低値 (最大値がこの値以上のときだけ出す。null = 指定なし) */
    val peakPopMin: Double? = null,

    // ---- 数値・名前 ----
    val showValue: Boolean = true,
    val valueColor: Long? = null,
    /** 数値の縦位置 (中心からの距離、半径に対する比率。下が正) */
    val valuePosition: Float = 0.42f,
    /** 数値の横位置 (中心からの距離、半径に対する比率。右が正) */
    val valueOffsetX: Float = 0f,
    val valueSize: Float = 1f,
    val showName: Boolean = true,
    val showUnit: Boolean = true,

    // ---- フォント (取り込んだフォントの id。null = 既定) ----
    /** 数値 (現在値・最大値) のフォント。既定は等幅 */
    val valueFont: String? = null,
    /** 文字 (目盛りの数字・名前・単位) のフォント */
    val labelFont: String? = null,

    // ---- 背景 ----
    /** アプリ内に保存した背景画像のファイル名。null = 画像なし */
    val backgroundImage: String? = null,
    /** 背景画像の大きさ (1.0 = メーター枠いっぱい) */
    val imageScale: Float = 1f,
    /** 画像オブジェクト: 回転 (度、時計回り)・左右反転・上下反転・縦横比を保つ (OFF = 枠いっぱいに伸ばす) */
    val imageRotation: Float = 0f,
    val imageFlipH: Boolean = false,
    val imageFlipV: Boolean = false,
    val imageKeepAspect: Boolean = true,
    /** 画像オブジェクトの影 ([objectShadow] で付ける): 落とす距離・ぼかし (オブジェクトの短い辺に対する比率) */
    val imageShadowDistance: Float = 0.04f,
    val imageShadowBlur: Float = 0.03f,
    /** 画像オブジェクト: 埋め込むように見せる (画像の内側の縁に、左上から影・右下にうっすら明かり) */
    val imageInset: Boolean = false,
    // --- 地図 ([GaugeStyle.MAP]) ---
    /** ズーム (Google マップのズーム。大きいほど拡大) */
    val mapZoom: Float = 16f,
    /** 傾き (度。0 = 真上から) */
    val mapTilt: Float = 0f,
    /** 暗い配色 (夜・ダッシュボード向け) */
    val mapDark: Boolean = true,
    /** 左右の端をフェードアウト */
    val mapFadeH: Boolean = false,
    /** 上下の端をフェードアウト */
    val mapFadeV: Boolean = false,
    /** フェードの片側の幅 (地図の幅・高さに対する比率。0.5 = 中央まで) */
    val mapFadeWidth: Float = 0.2f,
    /** フェードの色 (ページの背景に合わせる)。null = 黒 */
    val mapFadeColor: Long? = null,
    /** 現在地の矢印の色。null = 既定 (青) */
    val mapArrowColor: Long? = null,
    /** 現在地の矢印の大きさ */
    val mapArrowSize: Float = 1f,
    /** 速度に合わせてズーム・傾きを自動で変える (false = [mapZoom]・[mapTilt] のまま) */
    val mapAuto: Boolean = true,
    /** 自動: 遅いとき (この速度 km/h 以下) のズーム・傾き */
    val mapSlowSpeed: Float = 30f,
    val mapSlowZoom: Float = 17f,
    val mapSlowTilt: Float = 0f,
    /** 自動: 速いとき (この速度 km/h 以上) のズーム・傾き。間はなめらかにつなぐ */
    val mapFastSpeed: Float = 80f,
    val mapFastZoom: Float = 14.5f,
    val mapFastTilt: Float = 45f,
    /** 地図のタップで出すボタン・2 本指の操作で変えたズーム・傾きを、さわらなくなってから元 (自動・設定の値) に戻すまでの秒数 (0 = 戻さない) */
    val mapOverrideSec: Float = 10f,
    /** 地図をタップしたらズーム・傾きのボタンを出す */
    val mapControls: Boolean = true,
    /** 渋滞情報 (交通状況) を重ねる */
    val mapTraffic: Boolean = false,
    /** 地図の種類 (PLAIN = 地図 (地名なし) / NORMAL = 地図 + 地名 / SATELLITE / HYBRID / TERRAIN) */
    val mapType: String = "NORMAL",
    /** 建物を立体で表示 */
    val mapBuildings: Boolean = true,
    /** 背景画像の明るさ (0 = そのまま、-1 = 真っ黒〜+1 = 真っ白) */
    val imageBrightness: Float = 0f,
    /** 背景画像のコントラスト (1 = そのまま、0 = 灰色一色〜2 = 2 倍) */
    val imageContrast: Float = 1f,
    /** 画像の着色: 明るさだけを残してこの色に染める (null = 着色しない)・その強さ (0〜1) */
    val imageTint: Long? = null,
    val imageTintStrength: Float = 1f,
    /** 画像の発光: 強さ (0 = なし〜1)・色 (null = 着色の色、着色しなければ白)・広がり (メーターの短い辺に対する割合) */
    val imageGlow: Float = 0f,
    val imageGlowColor: Long? = null,
    val imageGlowSize: Float = 0.05f,
    /** 名前・単位の位置のずれ (メーターの大きさに対する比率。右・下が正) と色 (null = 文字の色と同じ) */
    val nameOffsetX: Float = 0f,
    val nameOffsetY: Float = 0f,
    val nameColor: Long? = null,
    val unitOffsetX: Float = 0f,
    val unitOffsetY: Float = 0f,
    val unitColor: Long? = null,
    /** メーターの背景色 (文字盤の色)。背景画像を使わないときだけ塗る。null = 塗らない */
    val faceColor: Long? = null,
    /** 背景色を塗る大きさ (倍率)。透過した背景画像の内側に合わせる */
    val faceScale: Float = 1f,
    /** アナログ: 背景色の中心に空ける穴の大きさ (背景色の半径に対する比率、0 = 穴なし) */
    val faceHole: Float = 0f,
    /** アナログ: 数値の後ろの背景 (デジタルメーターのような表示窓)。項目が多すぎると JVM の引数の上限を超えるのでまとめる */
    val valueBg: ValueBgDesign = ValueBgDesign(),
    /** 折れ線メーターの角 (始点から順に)。null = 「BMW 風 (左)」 */
    val polyPoints: List<PolyPoint>? = null,
    /** 折れ線メーター: 角の丸め (メーターの短い方の辺に対する比率) */
    val polyRound: Float = 0.12f,
    /** 折れ線メーター: 内側へ光る帯の幅 (メーターの短い方の辺に対する比率。0 = 帯なし) */
    val polyBand: Float = 0.16f,
    /** 折れ線メーター: 帯の明るさ */
    val polyBandStrength: Float = 0.8f,
    /** 折れ線メーター: 外枠の線の太さ (0 = 線なし) */
    val polyLine: Float = 1f,
    /** 折れ線メーター: 針を目盛り (折れ線) に直角に向ける (false = 針・目盛りの向きの中心へ向ける) */
    val polyNeedlePerpendicular: Boolean = false,
    /** 背景色 (メーターの背景・値テーブルの値の部分) の立体感: なし / 埋め込み / 浮き出し */
    val panelStyle: PanelStyle = PanelStyle.FLAT,
    /** 立体感の強さ (0〜1) */
    val panelDepth: Float = 0.6f,
    /** ガラスのような映り込み (上半分をうっすら明るく) */
    val panelGloss: Boolean = false,
    /** アナログの針 (とノブ) に影を付ける */
    val needleShadow: Boolean = false,
    /** メーター自体に影を付ける (カード・文字盤・背景色の形に合わせる) */
    val objectShadow: Boolean = false,
    /** 影の濃さ (0〜1.5) */
    val shadowStrength: Float = 1f,
    /** バー表示: バーの角度 (度、時計回り。0 = 横) */
    val barAngle: Float = 0f,
    /** バー表示: 破線のマスの数 (0 = 実線) と、マスの間のすき間 (マスの幅に対する比率) */
    val barSegments: Int = 0,
    val barSegmentGap: Float = 0.25f,
    /** バー表示: 弧の形にする (開始・終了角度はアナログと共通) */
    val barArc: Boolean = false,
    /** バー表示: 先細り (0 = 一定の太さ、1 = 始まりが細く終わりに向かって太くなる) */
    val barTaper: Float = 0f,
    /** バー表示: 消えているマス・背景の色 (null = 自動) */
    val barOffColor: Long? = null,
    /** バー表示: マスの色を範囲で塗り分ける (通常 → 中間 → レッドゾーン) */
    val barZoneColors: Boolean = false,
    val barMidColor: Long? = null,
    /** 中間の色にする値 (null = 中間の色なし) */
    val barMidFrom: Double? = null,
    /** アナログ: 目盛りの線を表示する */
    val showTicks: Boolean = true,
    /** バー: 色分けの変わり目 (中間の色・レッドゾーンが始まる値) に数値を出す */
    val barZoneLabels: Boolean = false,
    /** アナログ: 現在値の弧の発光 (0 = なし)。破線・色分けはバー表示と同じ設定 ([barSegments]・[barZoneColors] など) を使う */
    val arcGlow: Float = 0f,
    /** アナログ: 弧の端を丸くする */
    val arcRoundCap: Boolean = false,
    /** アナログ: 背景の弧の色 (null = 既定の灰色) */
    val trackColor: Long? = null,
    /** アナログ: 現在値の弧の先に丸い点を付ける */
    val arcTipDot: Boolean = false,
    val arcTipColor: Long? = null,
    /** 値・針の動きのなめらかさ (0 = 即座に追従、1 = とてもなめらか)。0.5 が従来の動き */
    val smoothing: Float = 0.5f,
    /** 発光 (にじみ) の強さ (0〜1) */
    val glow: Float = 0f,
    /** アナログ: 目盛り・目盛りの数字・名前・単位の発光の強さ (0 = なし〜1) */
    val scaleGlow: Float = 0f,
    /** アナログ: 針の発光の強さ (0 = なし〜1) */
    val needleGlow: Float = 0f,
    /** アナログ: 時計にする (目盛りは 1〜12、項目「現在時刻」の値で時・分・秒の針を動かす) */
    val clockMode: Boolean = false,
    val clockHour: ClockHand = ClockHand(length = 0.55f, width = 1.6f),
    val clockMinute: ClockHand = ClockHand(length = 0.85f, width = 1.1f),
    val clockSecond: ClockHand = ClockHand(color = 0xFFE53935, length = 0.95f, width = 0.45f),
    /** 秒針をなめらかに動かす (OFF = 1 秒ごとに進む) */
    val clockSecondSmooth: Boolean = false,
    /** 数値の後ろに消えている 7 セグ (8) をうっすら出す */
    val ghostDigits: Boolean = false,
    val ghostAlpha: Float = 0.15f,
    /** 背景画像の位置のずれ (メーターの大きさに対する比率。右・下が正) */
    val imageOffsetX: Float = 0f,
    val imageOffsetY: Float = 0f,
    /** 四角いカードの背景と枠を表示する。丸い画像を使うときは OFF がきれい */
    val showCard: Boolean = true,
    // --- 2 値ランプ ---
    /** 点灯条件 (値を x と書く。例: x >= 100)。空欄 = 警告値を超えたら点灯 */
    val lampCondition: String = "",
    /** ランプ: 数値を玉の中に出す (null = 項目で決める。失火履歴は中) */
    val lampValueInside: Boolean? = null,
    /** ボタン: 押したときの動作 */
    val buttonAction: ButtonAction = ButtonAction.RESET_PEAKS,
    /** 発光の ON / OFF ボタン: 発光 ON のときにページのメーターに使う前景色 (null = 各メーターの色のまま) */
    val glowOnColor: Long? = null,
    /** 発光の ON / OFF ボタン: 発光 OFF のときの前景色 (null = 各メーターの色のまま) */
    val glowOffColor: Long? = null,
    /** 発光の ON / OFF ボタン: 前景色を変える部分 */
    val colorParts: List<ColorPart> = listOf(ColorPart.TICKS, ColorPart.LABELS, ColorPart.NAME, ColorPart.UNIT) + ColorPart.VALUES,
    /** 数値の代わりに出す文字 (上から順に見て、最初に条件に合ったもの。例: ギアが 0 のとき N) */
    val valueTexts: List<ValueText> = emptyList(),
    /** 点灯時・消灯時の色 (null = 既定: 赤 / 暗い灰色) */
    val lampOnColor: Long? = null,
    val lampOffColor: Long? = null,
    // --- 値テーブル ---
    /** 1 段に並べる最大の行数 (超えたら右に段を増やす) */
    val tableMaxRows: Int = 5,
    /** 失火履歴: タップで出す件数 (新しい順) */
    val misfireLogCount: Int = 5,
    /** 失火履歴: 検知したら画面の下にトーストで出す (その時に検知した分だけ) */
    val misfireToast: Boolean = true,
    /** トーストを出す時間 (秒) */
    val misfireToastSec: Float = 5f,
    /** 値の部分の背景色・背景画像 (null = なし) */
    val tableValueBg: Long? = null,
    val tableValueImage: String? = null,
    /** 1 行の中の項目名・単位の幅 (行の幅に対する比率。残りが値) */
    val tableNameRatio: Float = 0.4f,
    val tableUnitRatio: Float = 0.2f,
    /** 値テーブルで、単位を別の欄にせず値のすぐ後ろに付ける */
    val tableUnitInline: Boolean = false,
    /** 値テーブルで、項目名を別の欄にせず値の枠の左上に表示する */
    val tableNameInline: Boolean = false,
    /**
     * 値の枠に入れた項目名の位置: "TOP_START" (左上) / "TOP" / "TOP_END" / "START" (左) / "END" / "BOTTOM_START" / "BOTTOM" / "BOTTOM_END"、
     * 弧のゲージのときは "GAUGE_BELOW" (ゲージの中・値の下) / "GAUGE_ABOVE" (ゲージの中・値の上) も
     */
    val tableNamePos: String = "TOP_START",
    /** 名前・単位の文字の大きさ (倍率)。すべての表示形式で使う (名前は値テーブルの項目名にも使う) */
    val tableNameSize: Float = 1f,
    val tableUnitSize: Float = 1f,
    /** 値テーブルの各行の下・各段の右の余白 (行の高さ・段の幅に対する比率) */
    val tableMarginBottom: Float = 0f,
    val tableMarginRight: Float = 0f,
    /** 値テーブル: 上下に並んだ値と値の間 (dp。最後の行の下には付けない) */
    val tableRowGap: Float = 0f,
    /** 値テーブル: 左右に並んだ段と段の間 (dp。最後の段の右には付けない) */
    val tableColGap: Float = 0f,
    /** 値テーブル: 各行に小さなゲージを付ける "NONE" / "BAR" (バー) / "ARC" (半円) */
    val tableGauge: String = "NONE",
    /** バーの置き場所 "BELOW" (値の下) / "ABOVE" (値の上)。半円は値をぐるっと囲む */
    val tableGaugePos: String = "BELOW",
    /** ゲージの太さ (1 = 標準) */
    val tableGaugeWidth: Float = 1f,
    // --- 折れ線グラフ ---
    /** 1 画面に表示する期間 (秒)。左右のスクロールで記録の全期間を見られる */
    val chartSpanSec: Int = 3600,
    /** (旧設定・未使用) */
    val historyDays: Int = 1,
    /** 記録を残す期間 (か月) */
    val historyMonths: Int = 3,
    /** 記録を残す期間 (時間)。0 より大きければ [historyMonths] の代わりにこちらを使う (1 時間・1 日・1 週間) */
    val historyHours: Int = 0,
    /** 記録する間隔 (秒、1〜600)。接続した直後に 1 回記録し、その後この間隔で記録する */
    val recordIntervalSec: Float = 60f,
    /**
     * 折れ線グラフ: 記録する間隔を使わず、項目の取得周期で値を見て、前回記録した値から変わったときだけ記録する
     * (変わらない間は、最後に見た時刻の行を 1 つだけ持って更新する。[com.obdmeter.data.ChangeRecorder])
     */
    val recordOnChange: Boolean = false,
    /** 折れ線グラフで、どの項目にも記録が無い時間を詰めて表示する */
    val chartSkipGaps: Boolean = true,
    /** 変動監視: 最初に表示する期間 (ミリ秒。[com.obdmeter.data.Monitor.WINDOWS] のどれか) */
    val monitorWindowMs: Long = 86_400_000L,
    /** 変動監視: 値が増えたときだけ記録する (生涯失火数など、減らないはずの値で、一時的に古い値が読めても数えない) */
    val monitorIncreaseOnly: Boolean = false,
    /** 変動監視: 並べ順。false = 変動回数の多い順、true = 最後に変わった時刻の新しい順 (ダッシュボードで切り替えると覚える) */
    val monitorSortByTime: Boolean = false,
    /**
     * 変動監視: 変動を検知したときに前後の値をファイルに残す項目 (空 = 残さない)。
     * 設定すると、監視の読み出しのたびにこれらの項目も読み、検知の前後 [com.obdmeter.data.MonitorCapture.COUNT] 回分を書き出す
     */
    val monitorCaptureKeys: List<String> = emptyList(),
    /** 折れ線グラフの凡例の位置 */
    val legendPosition: LegendPosition = LegendPosition.TOP,
    /** 折れ線グラフの凡例の寄せ方 (上・下に置くとき) */
    val legendAlign: LegendAlign = LegendAlign.START,
    /** 折れ線グラフの凡例の大きさ (文字と色の丸。1 = 標準) */
    val legendScale: Float = 1f,
    /** 折れ線グラフの凡例をグラフ内に置くときの背景の濃さ (0 = 透明) */
    val legendBgAlpha: Float = 0.5f,
    /** 折れ線グラフ: そのページを表示している間だけ記録する (false = ほかのページを表示中も記録する) */
    val recordOnlyWhenShown: Boolean = false,
    /** 項目ごとの線の色 (並びは「表示する項目」→ 追加した項目の順。null = 自動) */
    val chartColors: List<Long?> = emptyList(),
)

/** 折れ線グラフの凡例 (項目名と現在値) の位置 */
enum class LegendPosition(val label: String) {
    TOP("上"),
    BOTTOM("下"),
    INSIDE_TOP_LEFT("グラフ内 左上"),
    INSIDE_TOP_RIGHT("グラフ内 右上"),
    INSIDE_BOTTOM_LEFT("グラフ内 左下"),
    INSIDE_BOTTOM_RIGHT("グラフ内 右下"),
    HIDDEN("出さない"),
    ;
    val inside: Boolean get() = name.startsWith("INSIDE")
}

/** 凡例を上・下に置くときの横の寄せ方 */
enum class LegendAlign(val label: String) { START("左寄せ"), CENTER("中央"), END("右寄せ") }

/** 背景色の立体感 */
enum class PanelStyle(val label: String) {
    FLAT("なし (平ら)"),
    INSET("埋め込み (へこみ)"),
    RAISED("浮き出し"),
}

/** メーター外周のリング */
enum class RingStyle(val label: String) {
    NONE("なし"),
    LINE("細線"),
    BOLD("太線"),
    METAL("メタル"),
    /** 太い艶消しのベゼル (外縁が少し明るく、文字盤に向かって落ち込む) */
    BEZEL("ベゼル"),
}

/**
 * ダッシュボード上のメーター 1 個。
 * 位置と大きさは [Layout.COLS] × [Layout.ROWS] のマス目単位で持つので、画面サイズや向きが変わっても崩れない。
 */
/** 値テーブルの項目ごとの設定。null = 項目の既定のまま (色はメーター全体の「ゲージの色」) */
@Serializable
data class ItemOverride(
    val min: Double? = null,
    val max: Double? = null,
    val useDefaultWarn: Boolean = true,
    val warnAbove: Double? = null,
    val warnBelow: Double? = null,
    val decimals: Int? = null,
    val color: Long? = null,
) {
    /** 範囲・警告値・桁数をこの設定で上書きした定義 */
    fun applyTo(base: PidDef): PidDef {
        val mn = min ?: base.min
        val mx = (max ?: base.max).let { if (it > mn) it else base.max.coerceAtLeast(mn + 1) }
        return base.copy(
            min = mn, max = mx,
            decimals = decimals ?: base.decimals,
            warnAbove = if (useDefaultWarn) base.warnAbove else warnAbove,
            warnBelow = if (useDefaultWarn) base.warnBelow else warnBelow,
        )
    }
}

/** アナログ: 数値の後ろの背景 (デジタルメーターのような表示窓) */
@Serializable
data class ValueBgDesign(
    /** アナログ: 数値の後ろの背景 (デジタルメーターのような表示窓) の色。null = なし */
    val color: Long? = null,
    /** 数値の背景の幅・高さ (メーターの直径に対する比率) */
    val w: Float = 0.5f,
    val h: Float = 0.2f,
    /** 数値の背景の位置のずれ (メーターの直径に対する比率。0 = 数値の真ん中) */
    val x: Float = 0f,
    val y: Float = 0f,
    /** 数値の背景の角の丸み (短い辺に対する比率) */
    val corner: Float = 0.16f,
    /** 数値の背景の立体感 (デジタルの背景色と同じ) */
    val panelStyle: PanelStyle = PanelStyle.FLAT,
    val panelDepth: Float = 0.6f,
    val gloss: Boolean = false,
    /** 数値の背景のくぼみ (デジタルのくぼみと同じ。0 = なし) */
    val recess: Float = 0f,
)

@Serializable
data class GaugeConfig(
    val pidKey: String,
    val style: GaugeStyle = GaugeStyle.ANALOG,
    val id: Long = 0,
    val x: Int = 0,
    val y: Int = 0,
    val w: Int = 0,
    val h: Int = 0,
    val design: GaugeDesign = GaugeDesign(),
    /**
     * ページの発光を OFF にしているときに使う色 (アナログ・バー・デジタル) と画像 (画像オブジェクト)。
     * 使うのは [GaugeDesign.withGlowOffFrom] の設定だけで、それ以外は [design] と共通。null = 発光の ON / OFF で同じ
     */
    val glowOffDesign: GaugeDesign? = null,
    /**
     * 代替項目のキー。メイン項目が読めないとき (イグニッション OFF で標準 PID が拒否されるときなど)
     * に、代わりにこの項目の値を表示する。カスタム PID を指定することを想定。
     */
    val fallbackKey: String? = null,
    /**
     * フロート表示のグループ (1〜[FLOAT_GROUPS])。同じページで同じグループのメーターは、
     * フロート表示で 1 つのウィンドウにまとめて、ダッシュボードと同じ並びで表示する。null = 単独
     */
    val floatGroup: Int? = null,
    /**
     * 配置のグループ (同じ値のメーターをまとめて移動・大きさ変更・コピーする)。null = グループなし。
     * 2 つ以上のメーターが同じ値のときだけグループとして扱う
     */
    val layoutGroup: Long? = null,
    /** フロート表示に出すか (false = ダッシュボードだけに表示) */
    val floatShow: Boolean = true,
    /** 折れ線グラフで、[pidKey] に加えて表示する項目のキー */
    val chartKeys: List<String> = emptyList(),
    /** 値テーブル・折れ線グラフの追加項目の表示名 (項目キー → 名前)。先頭の項目は design.label を使う */
    val itemLabels: Map<String, String> = emptyMap(),
    /** 折れ線グラフの各項目が右の縦軸に属するか (項目キー → true = 右)。無ければ奇数番目が右、偶数番目が左 */
    val chartAxis: Map<String, Boolean> = emptyMap(),
    /**
     * 折れ線グラフの項目ごとの縦軸の番号 (1 始まり)。奇数 = 右、偶数 = 左で、番号が大きいほど外側
     * (1 = 右の内側、2 = 左の内側、3 = 右の 2 本目、4 = 左の 2 本目 …)。無ければ [chartAxis] (右 = 1、左 = 2)
     */
    val chartAxisNo: Map<String, Int> = emptyMap(),
    /**
     * 値テーブルの項目ごとの設定 (項目キー → 範囲・警告値・桁数・ゲージの色)。
     * 先頭の項目の範囲・警告値・桁数は design を使い、ここでは色だけ使う
     */
    val itemOverrides: Map<String, ItemOverride> = emptyMap(),
) {
    /** 折れ線グラフの [index] 番目 (0 始まり) の項目が右の縦軸か */
    fun isRightAxis(index: Int, key: String): Boolean = axisNo(index, key) % 2 == 1

    /** 折れ線グラフの [index] 番目の項目の縦軸の番号 (1 始まり、奇数 = 右・偶数 = 左) */
    fun axisNo(index: Int, key: String): Int =
        chartAxisNo[key]?.coerceAtLeast(1) ?: chartAxis[key]?.let { if (it) 1 else 2 } ?: (if (index % 2 == 0) 1 else 2)

    /** 折れ線グラフに出す項目すべて (先頭が [pidKey]) */
    val chartAllKeys: List<String> get() = listOf(pidKey) + chartKeys

    companion object {
        /** 折れ線グラフに追加できる項目の数 (実質上限なし) */
        const val MAX_CHART_EXTRA = 999
        /** 値テーブルに追加できる項目の数 */
        const val MAX_TABLE_EXTRA = 29
        const val FLOAT_GROUPS = 6
        fun groupLabel(group: Int): String = ('A' + (group - 1)).toString()
    }
}

/** フロート表示したメーター 1 つの位置 (画面左上からの px) と幅 (dp)。高さはメーターの形で決まる */
@Serializable
data class FloatPlacement(val x: Int, val y: Int, val widthDp: Int)

/** メーターが使っている画像ファイル名 (背景画像・値テーブルの値の背景) */
/** 記録を残す期間 (ミリ秒) */
val GaugeDesign.historyRetentionMs: Long
    get() = if (historyHours > 0) historyHours * 3_600_000L else historyMonths.coerceIn(1, 24) * 2_629_746_000L

/** 今の表示形式で背景画像を描くか */
val GaugeStyle.drawsBackgroundImage: Boolean
    get() = this == GaugeStyle.ANALOG || this == GaugeStyle.BAR || this == GaugeStyle.DIGITAL || this == GaugeStyle.LAMP ||
        this == GaugeStyle.BUTTON || this == GaugeStyle.IMAGE || this == GaugeStyle.POLY

/** 発光の ON / OFF で別の色 (画像オブジェクトは画像、値テーブルは色と値の背景画像) を持てる表示形式 */
val GaugeStyle.hasGlowOffDesign: Boolean
    get() = this == GaugeStyle.ANALOG || this == GaugeStyle.BAR || this == GaugeStyle.DIGITAL || this == GaugeStyle.IMAGE ||
        this == GaugeStyle.TABLE || this == GaugeStyle.POLY || this == GaugeStyle.MAP

/** このメーターのデザインすべて (発光 OFF 用は色だけを使うので、画像・フォントは [design] のもの) */
val GaugeConfig.designs: List<GaugeDesign> get() =
    if ((style == GaugeStyle.IMAGE || style == GaugeStyle.TABLE) && glowOffDesign != null) listOf(design, design.withGlowOffFrom(glowOffDesign, style))
    else listOf(design)

/** デザインすべて (発光 OFF 用も) に [f] をかける */
fun GaugeConfig.mapDesigns(f: (GaugeDesign) -> GaugeDesign): GaugeConfig =
    copy(design = f(design), glowOffDesign = glowOffDesign?.let(f))

/** 発光を止めているかどうかで使うデザインにしたもの (発光 OFF 用の色が無ければそのまま。色以外は発光 ON と共通) */
fun GaugeConfig.forGlow(glowOff: Boolean): GaugeConfig =
    if (glowOff && glowOffDesign != null && style.hasGlowOffDesign) copy(design = design.withGlowOffFrom(glowOffDesign, style)) else this

/**
 * 発光 ON / OFF で分けられる設定だけを [o] のものにしたもの。分けられるのは色の設定と画像の明るさ・コントラスト、
 * 画像オブジェクト ([style] = IMAGE) では画像も (大きさ・位置・角度などは共通)、
 * 値テーブル ([style] = TABLE) では値の部分の背景画像も
 */
fun GaugeDesign.withGlowOffFrom(o: GaugeDesign, style: GaugeStyle): GaugeDesign =
    withColorsFrom(o).copy(imageBrightness = o.imageBrightness, imageContrast = o.imageContrast,
        imageTint = o.imageTint, imageTintStrength = o.imageTintStrength,
        imageGlow = o.imageGlow, imageGlowColor = o.imageGlowColor, imageGlowSize = o.imageGlowSize).let {
    when (style) {
        GaugeStyle.IMAGE -> it.copy(backgroundImage = o.backgroundImage)
        GaugeStyle.TABLE -> it.copy(tableValueImage = o.tableValueImage)
        // 地図: 配色 (暗い / 明るい)・地図の種類・フェードの色・矢印の色 (ライト連動で昼と夜の地図を切り替える)
        GaugeStyle.MAP -> it.copy(mapDark = o.mapDark, mapType = o.mapType, mapFadeColor = o.mapFadeColor, mapArrowColor = o.mapArrowColor)
        else -> it
    }
}

/** このデザインの色の設定だけを [o] のものにしたもの */
fun GaugeDesign.withColorsFrom(o: GaugeDesign): GaugeDesign = copy(
    color = o.color, tickColor = o.tickColor, labelColor = o.labelColor, ringColor = o.ringColor,
    redZoneColor = o.redZoneColor, needleColor = o.needleColor, knobColor = o.knobColor,
    peakNeedleColor = o.peakNeedleColor, peakColor = o.peakColor, peakTextColor = o.peakTextColor,
    peakPopColor = o.peakPopColor, peakPopBgColor = o.peakPopBgColor,
    tapPopColor = o.tapPopColor, tapPopBgColor = o.tapPopBgColor,
    valueColor = o.valueColor, nameColor = o.nameColor, unitColor = o.unitColor, faceColor = o.faceColor,
    valueBg = valueBg.copy(color = o.valueBg.color),
    barOffColor = o.barOffColor, barZoneColors = o.barZoneColors, barMidColor = o.barMidColor,
    trackColor = o.trackColor, arcTipColor = o.arcTipColor,
    clockHour = clockHour.copy(color = o.clockHour.color), clockMinute = clockMinute.copy(color = o.clockMinute.color),
    clockSecond = clockSecond.copy(color = o.clockSecond.color),
    glowOnColor = o.glowOnColor, glowOffColor = o.glowOffColor, colorParts = o.colorParts,
    lampOnColor = o.lampOnColor, lampOffColor = o.lampOffColor, chartColors = o.chartColors, tableValueBg = o.tableValueBg,
)

/** メーターが今の表示形式で実際に表示している画像の名前 (ほかの形式用に残っている設定は含めない) */
fun GaugeConfig.imageNames(): List<String> = designs.flatMap { d ->
    listOfNotNull(
        d.backgroundImage.takeIf { style.drawsBackgroundImage },
        d.tableValueImage.takeIf { style == GaugeStyle.TABLE },
        d.needleImage.takeIf { style == GaugeStyle.ANALOG },
    )
}.distinct()

/** 今の表示形式で使わない画像の設定 (と、使わない発光 OFF 用のデザイン) を外したもの */
fun GaugeConfig.withoutUnusedImages(): GaugeConfig {
    // 発光 OFF 用は色だけを使うので、色以外は発光 ON のものにそろえておく (使わない画像の名前を残さない)
    val g = if (glowOffDesign != null && !style.hasGlowOffDesign) copy(glowOffDesign = null)
    else if (glowOffDesign != null) copy(glowOffDesign = design.withGlowOffFrom(glowOffDesign, style)).let { if (it == this) this else it }
    else this
    return g.mapDesigns { d ->
        val bg = d.backgroundImage.takeIf { style.drawsBackgroundImage }
        val tv = d.tableValueImage.takeIf { style == GaugeStyle.TABLE }
        val nd = d.needleImage.takeIf { style == GaugeStyle.ANALOG }
        if (bg == d.backgroundImage && tv == d.tableValueImage && nd == d.needleImage) d
        else d.copy(backgroundImage = bg, tableValueImage = tv, needleImage = nd)
    }.let { if (it == this) this else it }
}

/** ページとメーターが使っている画像の名前 */
fun Dashboard.imageNames(): List<String> = gauges.flatMap { it.imageNames() } + listOfNotNull(background.image)

/** 表示に使っていない画像の設定を外したページ */
fun Dashboard.withoutUnusedImages(): Dashboard {
    val g = gauges.map { it.withoutUnusedImages() }
    return if (g.indices.all { g[it] === gauges[it] }) this else copy(gauges = g)
}

/** ページの背景の柄 */
enum class BgPattern(val label: String) {
    NONE("なし"),
    GRID("格子"),
    CHECK("チェック"),
    STRIPE("ストライプ"),
    DOT("ドット"),
    WOOD("木目"),
    CARBON("カーボン"),
    HONEYCOMB("ハニカム"),
}

/**
 * ページ (ダッシュボード) の背景。下から 色 → 柄 → 画像 の順に重ね、メーターは必ずその上に描く
 */
@Serializable
data class PageBackground(
    /** 背景色 (null = アプリの既定の色) */
    val color: Long? = null,
    val pattern: BgPattern = BgPattern.NONE,
    /** 柄の色 (null = 背景色に合わせて自動) */
    val patternColor: Long? = null,
    /** 柄の大きさ (1 = 標準) */
    val patternScale: Float = 1f,
    /** 柄の濃さ (0〜1) */
    val patternAlpha: Float = 0.35f,
    /** 背景画像 (null = なし) */
    val image: String? = null,
    /** 画像の中心の位置 (ページの幅・高さに対する割合。0.5 = 中央) */
    val imageX: Float = 0.5f,
    val imageY: Float = 0.5f,
    /** 画像の幅・高さ (ページの幅・高さに対する割合) */
    val imageWidth: Float = 1f,
    val imageHeight: Float = 1f,
    /** 画像の縦横比を保つ (true なら高さは幅から決める) */
    val keepAspect: Boolean = true,
    /** 画像の不透明度 */
    val imageAlpha: Float = 1f,
    /** 画像の明るさ (-1〜1、0 = そのまま)・コントラスト (1 = そのまま) */
    val imageBrightness: Float = 0f,
    val imageContrast: Float = 1f,
    /** 画像の着色: 明るさだけを残してこの色に染める (null = 着色しない)・その強さ (0〜1) */
    val imageTint: Long? = null,
    val imageTintStrength: Float = 1f,
    /** 画像をページ全体に繰り返して敷き詰める ([tileScale] = 画像 1 枚の大きさ。1 = 画像の元の大きさ) */
    val imageTile: Boolean = false,
    val tileScale: Float = 1f,
)

@Serializable
data class Dashboard(
    val id: Long,
    val name: String,
    /** 旧形式 (列数で自動配置) からの移行用。新しい配置は各メーターの x/y/w/h で決まる */
    val columns: Int = 2,
    val gauges: List<GaugeConfig> = emptyList(),
    /** ページの背景 (色・柄・画像) */
    val background: PageBackground = PageBackground(),
    /**
     * メーターの位置・大きさの単位 (旧来の 1 マスを何分割した単位か)。
     * 以前の版 (1 = 24 × 12 マス) の保存データは、読み込み時に [Layout.SCALE] 倍して細かい単位に直す
     */
    val unitScale: Int = 1,
    /** ページを隠す (ふだんのページ切り替えには出さず、レイアウト編集中だけ出す) */
    val hidden: Boolean = false,
    /** このページのメーターの発光を止めている (ボタンで切り替える。各メーターの発光の設定値はそのまま) */
    val glowOff: Boolean = false,
)

/** 切り替えで出すページ。編集中はすべて、ふだんは隠していないページ (全部隠したときはすべて) */
fun List<Dashboard>.shownPages(editing: Boolean): List<Dashboard> =
    if (editing) this else filterNot { it.hidden }.ifEmpty { this }

object Layout {
    /** 旧来の 1 マス (横 24 × 縦 12 分割) を、さらに何分割して位置・大きさを持つか (1/16 マスまで微調整できる) */
    const val SCALE = 16
    /** 以前の版の単位 (1/4 マス)。設定の吸着の間隔をこの単位で保存していた */
    const val OLD_SCALE = 4
    /** ページの横・縦の単位数 (384 × 192) */
    const val COLS = 24 * SCALE
    const val ROWS = 12 * SCALE
    /** メーターの最小の大きさ (単位。1/2 マス。ランプ・ボタンなどを小さく置けるように) */
    const val MIN_SIZE = SCALE / 2
    /** 移動・大きさ変更の吸着の間隔の選択肢 (単位)。4 = 旧来の 1 マス */
    val GRID_STEPS = listOf(SCALE / 16 to "1/16 マス", SCALE / 4 to "1/4 マス", SCALE / 2 to "1/2 マス", SCALE to "1 マス", SCALE * 2 to "2 マス")

    /** [v] を [step] の倍数に丸める */
    fun snap(v: Int, step: Int): Int = if (step <= 1) v else kotlin.math.floor(v.toDouble() / step + 0.5).toInt() * step

    /** 幅の範囲 (ページの 3 倍まで。はみ出して大きく表示できる) */
    val widthRange: IntRange get() = MIN_SIZE..COLS * 3
    val heightRange: IntRange get() = MIN_SIZE..ROWS * 3
    /** 幅 [w] のメーターを置ける横の位置 (ページの外にはみ出してよいが、つかめるよう 1 マスはページ内に残す) */
    // (1 マスより小さいメーターは、全体がページ内に入る範囲)
    fun xRange(w: Int): IntRange = minOf(0, SCALE - w)..(COLS - minOf(SCALE, w))
    fun yRange(h: Int): IntRange = minOf(0, SCALE - h)..(ROWS - minOf(SCALE, h))

    /** 位置・大きさを置ける範囲に収める。戻り値は (x, y, w, h) */
    fun clampPlacement(x: Int, y: Int, w: Int, h: Int): IntArray {
        val cw = w.coerceIn(widthRange)
        val ch = h.coerceIn(heightRange)
        return intArrayOf(x.coerceIn(xRange(cw)), y.coerceIn(yRange(ch)), cw, ch)
    }

    /** 位置が未設定のメーターに id と配置を与える (旧データの移行・初期データ用) */
    fun normalize(d: Dashboard): Dashboard {
        var nextId = (d.gauges.maxOfOrNull { it.id } ?: 0L) + 1
        val withIds = d.gauges.map { if (it.id == 0L) it.copy(id = nextId++) else it }
        // 以前の版の単位 (24 × 12 マス) なら細かい単位に直す。
        // ただし、以前の単位ではページに収まらない位置・大きさなら、すでに細かい単位になっている
        // (単位の記録が抜けていた版で作ったページ) ので、そのままにする
        val f0 = SCALE / d.unitScale.coerceAtLeast(1)
        val alreadyFine = withIds.any { g -> g.x + g.w > COLS / f0 || g.y + g.h > ROWS / f0 }
        val scaled = if (d.unitScale < SCALE && !alreadyFine) {
            val f = f0
            withIds.map { g -> if (g.w > 0 && g.h > 0) g.copy(x = g.x * f, y = g.y * f, w = g.w * f, h = g.h * f) else g }
        } else withIds
        val placed = if (scaled.all { it.w > 0 && it.h > 0 }) scaled else arrangeInGrid(scaled, d.columns)
        return d.copy(gauges = placed, unitScale = SCALE)
    }

    /** [columns] 列で均等に並べ直す */
    fun arrangeInGrid(gauges: List<GaugeConfig>, columns: Int): List<GaugeConfig> {
        val cols = columns.coerceIn(1, 6)
        val rows = maxOf(1, (gauges.size + cols - 1) / cols)
        return gauges.mapIndexed { i, g ->
            val c = i % cols
            val r = i / cols
            val x0 = c * COLS / cols
            val x1 = (c + 1) * COLS / cols
            val y0 = r * ROWS / rows
            val y1 = (r + 1) * ROWS / rows
            g.copy(x = x0, y = y0, w = maxOf(1, x1 - x0), h = maxOf(1, y1 - y0))
        }
    }

    /** 配置のグループ (2 つ以上のメーターがあるものだけ)。グループ id → メーター */
    fun groups(gauges: List<GaugeConfig>): Map<Long, List<GaugeConfig>> =
        gauges.filter { it.layoutGroup != null }.groupBy { it.layoutGroup!! }.filterValues { it.size >= 2 }

    /**
     * 重なりの順番で、同じグループのメーターがひと続きになるように並べ直す
     * (グループの中に別のグループや単体のメーターが挟まらないように)。
     * グループは、いちばん手前のメンバーの位置にまとめる (グループの中の順番はそのまま)
     */
    fun compactGroups(gauges: List<GaugeConfig>): List<GaugeConfig> {
        val groups = groups(gauges)
        if (groups.isEmpty()) return gauges
        val lastIndex = groups.mapValues { (_, m) -> gauges.indexOf(m.last()) }
        val out = ArrayList<GaugeConfig>(gauges.size)
        gauges.forEachIndexed { i, g ->
            val members = g.layoutGroup?.let { groups[it] }
            when {
                members == null -> out += g
                lastIndex[g.layoutGroup] == i -> out += members
            }
        }
        return out
    }

    /** 重なりの順番のかたまり (グループはひとまとめ、単体は 1 個ずつ)。[compactGroups] した並びで使う */
    private fun blocks(gauges: List<GaugeConfig>): MutableList<List<GaugeConfig>> {
        val groups = groups(gauges)
        val out = ArrayList<List<GaugeConfig>>()
        for (g in gauges) {
            val gid = g.layoutGroup?.takeIf { it in groups }
            if (gid != null && out.lastOrNull()?.first()?.layoutGroup == gid) out[out.lastIndex] = out.last() + g
            else out += listOf(g)
        }
        return out
    }

    /**
     * 重なりの順番を変える ([delta] = +1 で 1 つ手前、-1 で 1 つ奥、Int.MAX_VALUE で最前面、Int.MIN_VALUE で最背面)。
     * グループのメンバーは、グループの中で入れ替え、グループの端からさらに動かすとグループごと動く。
     * 単体のメーターはグループを 1 つのかたまりとして飛び越える
     */
    fun moveZ(gauges: List<GaugeConfig>, id: Long, delta: Int): List<GaugeConfig> {
        val bl = blocks(compactGroups(gauges))
        val bi = bl.indexOfFirst { b -> b.any { it.id == id } }
        if (bi < 0) return gauges
        val block = bl[bi]
        val mi = block.indexOfFirst { it.id == id }
        // グループの中で 1 つ動かせるなら、グループの中で入れ替える
        if (block.size > 1 && (delta == 1 && mi < block.lastIndex || delta == -1 && mi > 0)) {
            val m = block.toMutableList()
            val t = m[mi]; m[mi] = m[mi + delta]; m[mi + delta] = t
            bl[bi] = m
            return bl.flatten()
        }
        bl.removeAt(bi)
        val to = when (delta) {
            Int.MAX_VALUE -> bl.size
            Int.MIN_VALUE -> 0
            else -> (bi + delta).coerceIn(0, bl.size)
        }
        bl.add(to, block)
        return bl.flatten()
    }

    /** メーターをまとめて囲む範囲 (x, y, w, h) */
    fun bounds(gauges: List<GaugeConfig>): IntArray {
        val x0 = gauges.minOf { it.x }
        val y0 = gauges.minOf { it.y }
        val x1 = gauges.maxOf { it.x + it.w }
        val y1 = gauges.maxOf { it.y + it.h }
        return intArrayOf(x0, y0, x1 - x0, y1 - y0)
    }

    /**
     * 微調整: メーター [id] を (dx, dy) 単位だけ動かす ([resize] なら幅・高さを変える) ときの配置 (id → x, y, w, h)。
     * グループのメーターを動かすときはグループごと動かす (大きさ変更はそのメーターだけ)
     */
    fun nudge(gauges: List<GaugeConfig>, id: Long, dx: Int, dy: Int, resize: Boolean): Map<Long, IntArray> {
        val g = gauges.firstOrNull { it.id == id } ?: return emptyMap()
        if (resize) {
            val w = (g.w + dx).coerceIn(widthRange)
            val h = (g.h + dy).coerceIn(heightRange)
            return mapOf(g.id to intArrayOf(g.x.coerceIn(xRange(w)), g.y.coerceIn(yRange(h)), w, h))
        }
        val members = g.layoutGroup?.let { groups(gauges)[it] }
        if (members != null) return moveGroup(members, dx, dy)
        return mapOf(g.id to intArrayOf((g.x + dx).coerceIn(xRange(g.w)), (g.y + dy).coerceIn(yRange(g.h)), g.w, g.h))
    }

    /** グループを (dx, dy) マス動かした配置。グループ全体がページの外へ出きらないように動きを抑える */
    fun moveGroup(gauges: List<GaugeConfig>, dx: Int, dy: Int): Map<Long, IntArray> {
        val b = bounds(gauges)
        val nx = (b[0] + dx).coerceIn(SCALE - b[2], COLS - SCALE)
        val ny = (b[1] + dy).coerceIn(SCALE - b[3], ROWS - SCALE)
        return gauges.associate { it.id to intArrayOf(it.x + nx - b[0], it.y + ny - b[1], it.w, it.h) }
    }

    /**
     * グループの囲む範囲を幅 [w]・高さ [h] にしたときの各メーターの配置 (左上は動かさず、相対位置を保って拡大縮小)。
     * どのメーターも [MIN_SIZE] より小さくならない大きさまでしか縮めない
     */
    fun resizeGroup(gauges: List<GaugeConfig>, w: Int, h: Int): Map<Long, IntArray> {
        val b = bounds(gauges)
        val minW = kotlin.math.ceil(b[2] * MIN_SIZE.toDouble() / gauges.minOf { it.w }).toInt()
        val minH = kotlin.math.ceil(b[3] * MIN_SIZE.toDouble() / gauges.minOf { it.h }).toInt()
        val nw = w.coerceIn(minOf(minW, b[2]), maxOf(widthRange.last, b[2]))
        val nh = h.coerceIn(minOf(minH, b[3]), maxOf(heightRange.last, b[3]))
        val sx = nw.toDouble() / b[2]
        val sy = nh.toDouble() / b[3]
        fun sc(v: Int, s: Double) = kotlin.math.round(v * s).toInt()
        return gauges.associate { g ->
            val l = sc(g.x - b[0], sx)
            val t = sc(g.y - b[1], sy)
            val r = sc(g.x + g.w - b[0], sx)
            val bt = sc(g.y + g.h - b[1], sy)
            g.id to intArrayOf(b[0] + l, b[1] + t, maxOf(MIN_SIZE, r - l), maxOf(MIN_SIZE, bt - t))
        }
    }

    /**
     * コピーしたメーター [src] (1 つ以上) を [existing] のページに貼り付ける位置のずらし量 (dx, dy)。
     * 元と同じ位置が空いていればそこ、空いていなければ空いている場所、どこも空いていなければ 1 マスずらす
     */
    fun pasteOffset(existing: List<GaugeConfig>, src: List<GaugeConfig>): Pair<Int, Int> {
        val b = bounds(src)
        fun free(x: Int, y: Int) = existing.none { g ->
            x < g.x + g.w && g.x < x + b[2] && y < g.y + g.h && g.y < y + b[3]
        }
        fun fits(x: Int, y: Int) = x >= 0 && y >= 0 && x + b[2] <= COLS && y + b[3] <= ROWS
        if (free(b[0], b[1])) return 0 to 0
        val spot = findFreeSpot(existing, b[2], b[3])
        if (free(spot.first, spot.second) && fits(spot.first, spot.second)) return spot.first - b[0] to spot.second - b[1]
        val x = (b[0] + SCALE).coerceAtMost(COLS - b[2]).coerceAtLeast(0)
        val y = (b[1] + SCALE).coerceAtMost(ROWS - b[3]).coerceAtLeast(0)
        return x - b[0] to y - b[1]
    }

    /** 新しいメーターを置く空き場所を探す。見つからなければ左上に重ねる */
    fun findFreeSpot(existing: List<GaugeConfig>, w: Int, h: Int): Pair<Int, Int> {
        // 1/4 マスごとに探す (細かい単位すべては探さない)
        val st = maxOf(1, SCALE / 4)
        for (y in 0..ROWS - h step st) for (x in 0..COLS - w step st) {
            val overlaps = existing.any { g ->
                x < g.x + g.w && g.x < x + w && y < g.y + g.h && g.y < y + h
            }
            if (!overlaps) return x to y
        }
        return 0 to 0
    }

    /** 見た目の選択肢 (メーターの色) */
    val COLORS: List<Pair<String, Long>> = listOf(
        "水色" to 0xFF4FC3F7,
        "緑" to 0xFF66BB6A,
        "黄" to 0xFFFFCA28,
        "オレンジ" to 0xFFFF9800,
        "赤" to 0xFFFF1A1A,
        "濃い赤" to 0xFFC62828,
        "淡い赤" to 0xFFEF5350,
        "紫" to 0xFFAB47BC,
        "ピンク" to 0xFFEC407A,
        "白" to 0xFFE8EAED,
    )
}

/**
 * ユーザーが登録するカスタム PID (OBD Fusion の「カスタム PID」相当)。
 * 応答データの 1 バイト目を A、2 バイト目を B … として [formula] で物理値に換算する。
 */
@Serializable
data class CustomPid(
    val id: Long,
    val name: String,
    val shortName: String = "",
    val unit: String = "",
    /** サービス (16 進)。01 = 標準、22 = メーカー独自 DID 読み出し など */
    val mode: String = "22",
    /** PID / DID (16 進、例 "0C" "4205") */
    val pid: String = "",
    /** ELM327: ATSH の値 (例 "7E0")。K+DCAN: 送信先 ECU アドレス (例 "12")。空 = 既定 */
    val header: String = "",
    /** ELM327 の CAN 拡張アドレス (ATCEA)。BMW 6F1 系で使う。空 = 使わない */
    val canExtAddress: String = "",
    val formula: String = "A",
    val min: Double = 0.0,
    val max: Double = 100.0,
    val decimals: Int = 0,
    val warnAbove: Double? = null,
    val warnBelow: Double? = null,
    /** 変化の遅い値 (温度など) は読む頻度を下げて、他のメーターの更新を速くする */
    val slow: Boolean = false,
) {
    val key: String get() = KEY_PREFIX + id

    /** 表示・読み出しに使う定義に変換する。式や PID が不正なら例外 (メッセージは日本語)。 */
    fun toDef(): PidDef = Pids.custom(
        key, name, shortName, unit, mode, pid, header, canExtAddress,
        formula, min, max, decimals, warnAbove, warnBelow, slow,
    )

    /** 不正な場合のエラーメッセージ。正しければ null */
    fun validate(): String? = runCatching { toDef() }.exceptionOrNull()?.message

    companion object {
        const val KEY_PREFIX = "CUSTOM_"
    }
}

object Defaults {
    val dashboards: List<Dashboard> = listOf(
        Dashboard(
            id = 1, name = "メイン", columns = 2,
            // 回転数を大きく左に、右側に車速・水温・バッテリー
            gauges = listOf(
                GaugeConfig("RPM", GaugeStyle.ANALOG, id = 1, x = 0, y = 0, w = 12, h = 12),
                GaugeConfig("SPEED", GaugeStyle.ANALOG, id = 2, x = 12, y = 0, w = 12, h = 8),
                GaugeConfig("COOLANT", GaugeStyle.BAR, id = 3, x = 12, y = 8, w = 6, h = 4),
                GaugeConfig("BATTERY", GaugeStyle.DIGITAL, id = 4, x = 18, y = 8, w = 6, h = 4),
            ),
        ),
        Dashboard(
            id = 2, name = "エンジン", columns = 3,
            gauges = listOf(
                GaugeConfig("LOAD", GaugeStyle.ANALOG),
                GaugeConfig("THROTTLE", GaugeStyle.ANALOG),
                GaugeConfig("TIMING", GaugeStyle.ANALOG),
                GaugeConfig("MAF", GaugeStyle.DIGITAL),
                GaugeConfig("MAP", GaugeStyle.DIGITAL),
                GaugeConfig("IAT", GaugeStyle.DIGITAL),
            ),
        ),
        Dashboard(
            id = 3, name = "燃調・燃費", columns = 2,
            gauges = listOf(
                GaugeConfig("STFT1", GaugeStyle.BAR),
                GaugeConfig("STFT2", GaugeStyle.BAR),
                GaugeConfig("LTFT1", GaugeStyle.BAR),
                GaugeConfig("LTFT2", GaugeStyle.BAR),
                GaugeConfig("FUEL_RATE", GaugeStyle.DIGITAL),
                GaugeConfig("ECONOMY", GaugeStyle.DIGITAL),
            ),
        ),
    ).map(Layout::normalize)
}


/**
 * iDrive での地図の操作。入力の名前は Android のキー名 (KEYCODE_…) か、ダイヤル・ホイールの回転 (SCROLL+ / SCROLL-)
 */
enum class MapKeyAction(val label: String, val defaults: List<String>) {
    TOGGLE("地図操作モードに入る・抜ける", listOf("KEYCODE_DPAD_CENTER", "KEYCODE_ENTER", "KEYCODE_NUMPAD_ENTER", "KEYCODE_BUTTON_A")),
    // iDrive: ダイヤルを回すと DPAD_UP / DPAD_DOWN、上下に倒すとキーコード 691 / 692 が届く
    ZOOM_IN("拡大", listOf("KEYCODE_DPAD_UP")),
    ZOOM_OUT("縮小", listOf("KEYCODE_DPAD_DOWN")),
    UP("上へ移動", listOf("691")),
    DOWN("下へ移動", listOf("692")),
    LEFT("左へ移動", listOf("KEYCODE_DPAD_LEFT", "KEYCODE_SYSTEM_NAVIGATION_LEFT")),
    RIGHT("右へ移動", listOf("KEYCODE_DPAD_RIGHT", "KEYCODE_SYSTEM_NAVIGATION_RIGHT")),
    EXIT("地図操作モードを抜ける (戻る)", listOf("KEYCODE_BACK")),
}

/** この操作に割り当てた入力 (設定が無ければ既定) */
fun AppSettings.mapKeysFor(a: MapKeyAction): List<String> = mapKeys[a.name] ?: a.defaults
