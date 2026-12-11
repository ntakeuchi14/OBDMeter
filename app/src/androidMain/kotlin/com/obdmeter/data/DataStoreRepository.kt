package com.obdmeter.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "obd_meter")

/** 設定とダッシュボード構成を端末内 (DataStore) に保存する。 */
class DataStoreRepository(private val context: Context) : Repository {

    private object Keys {
        val CONNECTION = stringPreferencesKey("connection_type")
        val USB_ADAPTER = stringPreferencesKey("usb_adapter")
        val ELM_BAUD = intPreferencesKey("elm_baud")
        val ELM_PROTOCOL = stringPreferencesKey("elm_protocol")
        val ELM_HINT = booleanPreferencesKey("elm_hint")
        val DCAN_TARGET = intPreferencesKey("dcan_target")
        val WIFI_HOST = stringPreferencesKey("wifi_host")
        val WIFI_PORT = intPreferencesKey("wifi_port")
        val DCAN_ECHO = booleanPreferencesKey("dcan_echo")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val AUTO_CONNECT = booleanPreferencesKey("auto_connect")
        val ALWAYS_TOOLBAR = booleanPreferencesKey("always_show_toolbar")
        val SWEEP_ON_CONNECT = booleanPreferencesKey("sweep_on_connect")
        val SWEEP_CLUSTER = booleanPreferencesKey("sweep_cluster")
        val WAIT_FOR_VEHICLE = booleanPreferencesKey("wait_for_vehicle")
        val WAIT_TIMEOUT = intPreferencesKey("wait_timeout_min")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val FLOAT_PAGE = longPreferencesKey("float_page")
        val FLOAT_PLACEMENTS = stringPreferencesKey("float_placements_json")
        val POLL_INTERVALS = stringPreferencesKey("poll_intervals_json")
        val FLOAT_OPACITY = floatPreferencesKey("float_opacity")
        val FLOAT_BG = floatPreferencesKey("float_background_v2")
        val FLOAT_ON_LEAVE = booleanPreferencesKey("float_on_leave")
        val START_IN_FLOAT = booleanPreferencesKey("start_in_float")
        val LAST_PAGE = longPreferencesKey("last_page")
        val KEY_PAGE_NAV = booleanPreferencesKey("key_page_nav")
        val MAP_KEYS = stringPreferencesKey("map_keys_json")
        val MAP_MODE_TIMEOUT = floatPreferencesKey("map_mode_timeout")
        val MAP_MODE_RECENTER = booleanPreferencesKey("map_mode_recenter")
        val MAP_PAN_X = floatPreferencesKey("map_pan_x")
        val MAP_PAN_Y = floatPreferencesKey("map_pan_y")
        /** 以前の版の吸着の間隔 (1/4 マス単位) */
        val GRID_STEP = intPreferencesKey("grid_step")
        /** 吸着の間隔 ([Layout.SCALE] 単位) */
        val GRID_STEP_UNITS = intPreferencesKey("grid_step_units")
        val SCREEN_SIZE = stringPreferencesKey("screen_size")
        val GLOW_LINK = stringPreferencesKey("glow_link")
        val GLOW_LINK_BRIGHTNESS = intPreferencesKey("glow_link_brightness")
        val GLOW_LINK_INVERT = booleanPreferencesKey("glow_link_invert")
        val GLOW_LINK_KEY = stringPreferencesKey("glow_link_key")
        val GLOW_LINK_VALUE = stringPreferencesKey("glow_link_value")
        val GLOW_LINK_ON_TIME = stringPreferencesKey("glow_link_on_time")
        val GLOW_LINK_OFF_TIME = stringPreferencesKey("glow_link_off_time")
        val GLOW_LINK_CAR_INTERVAL = intPreferencesKey("glow_link_car_interval")
        val DASHBOARDS = stringPreferencesKey("dashboards_json")
        val CUSTOM_PIDS = stringPreferencesKey("custom_pids_json")
        val FONTS = stringPreferencesKey("fonts_json")
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    override val settings: Flow<AppSettings> = context.dataStore.data.map { p -> p.toSettings() }

    override val dashboards: Flow<List<Dashboard>> = context.dataStore.data.map { p ->
        p[Keys.DASHBOARDS]
            ?.let { runCatching { json.decodeFromString<List<Dashboard>>(it) }.getOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?.map(Layout::normalize) // 旧形式 (列数のみ) の保存データを自由配置に移行
            ?: Defaults.dashboards
    }

    override val customPids: Flow<List<CustomPid>> = context.dataStore.data.map { p ->
        p[Keys.CUSTOM_PIDS]
            ?.let { runCatching { json.decodeFromString<List<CustomPid>>(it) }.getOrNull() }
            .orEmpty()
    }

    /** 取り込んだフォントの一覧 */
    override val fonts: Flow<List<FontEntry>> = context.dataStore.data.map { p ->
        p[Keys.FONTS]
            ?.let { runCatching { json.decodeFromString<List<FontEntry>>(it) }.getOrNull() }
            .orEmpty()
    }

    override suspend fun saveFonts(list: List<FontEntry>) {
        context.dataStore.edit { it[Keys.FONTS] = json.encodeToString(list) }
    }

    override suspend fun saveCustomPids(list: List<CustomPid>) {
        context.dataStore.edit { it[Keys.CUSTOM_PIDS] = json.encodeToString(list) }
    }

    override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val s = transform(p.toSettings())
            p[Keys.CONNECTION] = s.connectionType.name
            p[Keys.USB_ADAPTER] = s.usbAdapter.name
            p[Keys.ELM_BAUD] = s.elmBaudRate
            p[Keys.ELM_PROTOCOL] = s.elmProtocol
            p[Keys.ELM_HINT] = s.elmSingleResponseHint
            p[Keys.DCAN_TARGET] = s.dcanTargetAddress
            p[Keys.WIFI_HOST] = s.wifiHost
            p[Keys.WIFI_PORT] = s.wifiPort
            p[Keys.DCAN_ECHO] = s.dcanEcho
            p[Keys.AUTO_RECONNECT] = s.autoReconnect
            p[Keys.AUTO_CONNECT] = s.autoConnect
            p[Keys.ALWAYS_TOOLBAR] = s.alwaysShowToolbar
            p[Keys.SWEEP_ON_CONNECT] = s.sweepOnConnect
            p[Keys.SWEEP_CLUSTER] = s.sweepCluster
            p[Keys.WAIT_FOR_VEHICLE] = s.waitForVehicle
            p[Keys.WAIT_TIMEOUT] = s.waitTimeoutMin
            p[Keys.KEEP_SCREEN_ON] = s.keepScreenOn
            s.floatPageId?.let { p[Keys.FLOAT_PAGE] = it } ?: p.remove(Keys.FLOAT_PAGE)
            p[Keys.FLOAT_PLACEMENTS] = json.encodeToString(s.floatPlacements)
            p[Keys.FLOAT_OPACITY] = s.floatOpacity
            p[Keys.FLOAT_BG] = s.floatBackground
            p[Keys.FLOAT_ON_LEAVE] = s.floatOnLeave
            p[Keys.START_IN_FLOAT] = s.startInFloat
            s.lastPageId?.let { p[Keys.LAST_PAGE] = it } ?: p.remove(Keys.LAST_PAGE)
            p[Keys.KEY_PAGE_NAV] = s.keyPageNav
            p[Keys.MAP_KEYS] = json.encodeToString(s.mapKeys)
            p[Keys.MAP_MODE_TIMEOUT] = s.mapModeTimeoutSec
            p[Keys.MAP_MODE_RECENTER] = s.mapModeRecenterOnExit
            p[Keys.MAP_PAN_X] = s.mapPanStepX
            p[Keys.MAP_PAN_Y] = s.mapPanStepY
            p[Keys.GRID_STEP_UNITS] = s.gridStep
            p[Keys.SCREEN_SIZE] = s.screenSize
            p[Keys.GLOW_LINK] = s.glowLink.name
            p[Keys.GLOW_LINK_BRIGHTNESS] = s.glowLinkBrightness
            p[Keys.GLOW_LINK_INVERT] = s.glowLinkInvert
            p[Keys.GLOW_LINK_KEY] = s.glowLinkKey
            p[Keys.GLOW_LINK_VALUE] = s.glowLinkValue
            p[Keys.GLOW_LINK_ON_TIME] = s.glowLinkOnTime
            p[Keys.GLOW_LINK_OFF_TIME] = s.glowLinkOffTime
            p[Keys.GLOW_LINK_CAR_INTERVAL] = s.glowLinkCarIntervalSec
            p[Keys.POLL_INTERVALS] = json.encodeToString(s.pollIntervalsMs)
        }
    }

    override suspend fun saveDashboards(list: List<Dashboard>) {
        context.dataStore.edit { it[Keys.DASHBOARDS] = json.encodeToString(list) }
    }

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            connectionType = this[Keys.CONNECTION]
                ?.let { runCatching { ConnectionType.valueOf(it) }.getOrNull() } ?: d.connectionType,
            usbAdapter = this[Keys.USB_ADAPTER]
                ?.let { runCatching { UsbAdapter.valueOf(it) }.getOrNull() } ?: d.usbAdapter,
            elmBaudRate = this[Keys.ELM_BAUD] ?: d.elmBaudRate,
            elmProtocol = this[Keys.ELM_PROTOCOL] ?: d.elmProtocol,
            elmSingleResponseHint = this[Keys.ELM_HINT] ?: d.elmSingleResponseHint,
            dcanTargetAddress = this[Keys.DCAN_TARGET] ?: d.dcanTargetAddress,
            wifiHost = this[Keys.WIFI_HOST] ?: d.wifiHost,
            wifiPort = this[Keys.WIFI_PORT] ?: d.wifiPort,
            dcanEcho = this[Keys.DCAN_ECHO] ?: d.dcanEcho,
            autoReconnect = this[Keys.AUTO_RECONNECT] ?: d.autoReconnect,
            autoConnect = this[Keys.AUTO_CONNECT] ?: d.autoConnect,
            alwaysShowToolbar = this[Keys.ALWAYS_TOOLBAR] ?: d.alwaysShowToolbar,
            sweepOnConnect = this[Keys.SWEEP_ON_CONNECT] ?: d.sweepOnConnect,
            sweepCluster = this[Keys.SWEEP_CLUSTER] ?: d.sweepCluster,
            waitForVehicle = this[Keys.WAIT_FOR_VEHICLE] ?: d.waitForVehicle,
            waitTimeoutMin = this[Keys.WAIT_TIMEOUT] ?: d.waitTimeoutMin,
            keepScreenOn = this[Keys.KEEP_SCREEN_ON] ?: d.keepScreenOn,
            floatPageId = this[Keys.FLOAT_PAGE],
            floatPlacements = this[Keys.FLOAT_PLACEMENTS]
                ?.let { runCatching { json.decodeFromString<Map<Long, FloatPlacement>>(it) }.getOrNull() }
                ?: d.floatPlacements,
            floatOpacity = this[Keys.FLOAT_OPACITY] ?: d.floatOpacity,
            floatBackground = this[Keys.FLOAT_BG] ?: d.floatBackground,
            floatOnLeave = this[Keys.FLOAT_ON_LEAVE] ?: d.floatOnLeave,
            startInFloat = this[Keys.START_IN_FLOAT] ?: d.startInFloat,
            lastPageId = this[Keys.LAST_PAGE],
            keyPageNav = this[Keys.KEY_PAGE_NAV] ?: d.keyPageNav,
            mapKeys = this[Keys.MAP_KEYS]?.let { runCatching { json.decodeFromString<Map<String, List<String>>>(it) }.getOrNull() } ?: d.mapKeys,
            mapModeTimeoutSec = this[Keys.MAP_MODE_TIMEOUT] ?: d.mapModeTimeoutSec,
            mapModeRecenterOnExit = this[Keys.MAP_MODE_RECENTER] ?: d.mapModeRecenterOnExit,
            mapPanStepX = this[Keys.MAP_PAN_X] ?: d.mapPanStepX,
            mapPanStepY = this[Keys.MAP_PAN_Y] ?: d.mapPanStepY,
            gridStep = this[Keys.GRID_STEP_UNITS] ?: this[Keys.GRID_STEP]?.let { it * (Layout.SCALE / Layout.OLD_SCALE) } ?: d.gridStep,
            screenSize = this[Keys.SCREEN_SIZE] ?: d.screenSize,
            glowLink = this[Keys.GLOW_LINK]?.let { n -> com.obdmeter.data.GlowLink.entries.firstOrNull { it.name == n } } ?: d.glowLink,
            glowLinkBrightness = this[Keys.GLOW_LINK_BRIGHTNESS] ?: d.glowLinkBrightness,
            glowLinkInvert = this[Keys.GLOW_LINK_INVERT] ?: d.glowLinkInvert,
            glowLinkKey = this[Keys.GLOW_LINK_KEY] ?: d.glowLinkKey,
            glowLinkValue = this[Keys.GLOW_LINK_VALUE] ?: d.glowLinkValue,
            glowLinkOnTime = this[Keys.GLOW_LINK_ON_TIME] ?: d.glowLinkOnTime,
            glowLinkOffTime = this[Keys.GLOW_LINK_OFF_TIME] ?: d.glowLinkOffTime,
            glowLinkCarIntervalSec = this[Keys.GLOW_LINK_CAR_INTERVAL] ?: d.glowLinkCarIntervalSec,
            pollIntervalsMs = this[Keys.POLL_INTERVALS]
                ?.let { runCatching { json.decodeFromString<Map<String, Int>>(it) }.getOrNull() }
                ?: d.pollIntervalsMs,
        )
    }
}
