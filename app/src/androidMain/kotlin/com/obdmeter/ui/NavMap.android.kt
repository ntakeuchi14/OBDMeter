package com.obdmeter.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapStyleOptions

/** Google マップ (現在地を中心に、進行方向が上)。操作はできない (ダッシュボードの表示用) */
@Composable
actual fun NavMap(options: MapOptions, camera: (speedKmh: Float?) -> Pair<Float, Float>, cameraKey: Any,
    control: com.obdmeter.ui.gauges.MapControl, modifier: Modifier, key: String?) {
    val dark = options.dark
    val context = LocalContext.current
    val cameraFor by androidx.compose.runtime.rememberUpdatedState(camera)
    val apiKey = remember { mapsApiKey(context) }
    if (apiKey.isBlank()) {
        Notice(modifier, dark, "Google マップの API キーが設定されていません")
        return
    }
    var granted by remember { mutableStateOf(hasLocationPermission(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        granted = r.values.any { it } || hasLocationPermission(context)
    }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    // 現在地・進行方向はアプリで 1 つ (ページを切り替えても取り直さない。止まっていても最後の向きのまま)
    DisposableEffect(granted) {
        if (granted) LocationTracker.acquire(context)
        onDispose { if (granted) LocationTracker.release() }
    }
    val location by LocationTracker.location.collectAsState()
    val bearing by LocationTracker.bearing.collectAsState()

    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    // 地図の View は毎回作るが、メーターごとに最後の場所・ズーム・傾き・向きから始める (ページを戻しても同じ見え方)
    val mapView = remember(key) { newMapView(context, key?.let { LastCamera.of(it) }, colorScheme(options)) }
    var map by remember { mutableStateOf<GoogleMap?>(null) }
    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> {}
            }
        }
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStart()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onResume()
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            runCatching { mapView.onPause(); mapView.onStop(); mapView.onDestroy() }
        }
    }
    LaunchedEffect(mapView) {
        mapView.getMapAsync { m ->
            m.uiSettings.setAllGesturesEnabled(false)
            m.uiSettings.isMyLocationButtonEnabled = false
            m.uiSettings.isCompassEnabled = false
            m.uiSettings.isMapToolbarEnabled = false
            m.isBuildingsEnabled = true
            // 最後の見え方を覚えておく (次にこのメーターの地図を作るとき、そこから始める)
            if (key != null) m.setOnCameraIdleListener { LastCamera.set(key, m.cameraPosition) }
            map = m
        }
    }
    // 配色・レイヤ
    LaunchedEffect(map, options) {
        val m = map ?: return@LaunchedEffect
        m.mapType = when (options.type) {
            "SATELLITE" -> GoogleMap.MAP_TYPE_SATELLITE
            "HYBRID" -> GoogleMap.MAP_TYPE_HYBRID
            "TERRAIN" -> GoogleMap.MAP_TYPE_TERRAIN
            else -> GoogleMap.MAP_TYPE_NORMAL
        }
        // 地図 (地名なし) は文字を消す。暗い配色は地図のときだけ
        val plain = options.type == "PLAIN"
        val styles = listOfNotNull(
            DARK_STYLE.takeIf { dark && (options.type == "NORMAL" || plain) },
            NO_LABELS_STYLE.takeIf { plain },
        )
        // 配色は毎回はっきり指定する (指定しないと、地図が端末のナイトモードに合わせて勝手に暗くなる)
        m.setMapColorScheme(colorScheme(options))
        m.setMapStyle(if (styles.isEmpty()) null else MapStyleOptions("[" + styles.joinToString(",") { it.trim().removePrefix("[").removeSuffix("]") } + "]"))
        m.isTrafficEnabled = options.traffic
        m.isBuildingsEnabled = options.buildings
        // 地図の配色は「暗い配色」の設定だけで決める。指定しないと、端末 (車載器) が夜になったとき
        // Google の地図が勝手に夜の配色 (濃い青) になる
        m.mapColorScheme = com.google.android.gms.maps.model.MapColorScheme.LIGHT
    }
    // 現在地の青い点 (地図を動かしたときに現在地がわかるように)
    LaunchedEffect(map, granted) {
        val m = map ?: return@LaunchedEffect
        runCatching { m.isMyLocationEnabled = granted }
    }
    // 指・iDrive で地図を動かす
    LaunchedEffect(map, control) {
        val m = map ?: return@LaunchedEffect
        control.pans.collect { p ->
            val u = CameraUpdateFactory.scrollBy(p.d.x, p.d.y)
            // iDrive などは、すっと動かす (指はそのまま付いてくる)
            if (p.animate) m.animateCamera(u, 400, null) else m.moveCamera(u)
        }
    }
    val follow = control.follow
    LaunchedEffect(map, location, bearing, cameraKey, follow) {
        val m = map ?: return@LaunchedEffect
        val l = location ?: return@LaunchedEffect
        val speed = if (l.hasSpeed()) l.speed * 3.6f else null
        val (zoom, tilt) = cameraFor(speed)
        // 動かしている間は、その場所・向きのまま (ズーム・傾きだけ変える)
        val cur = m.cameraPosition
        val pos = if (follow) CameraPosition(LatLng(l.latitude, l.longitude), zoom, tilt, bearing)
            else CameraPosition(cur.target, zoom, tilt, cur.bearing)
        m.animateCamera(CameraUpdateFactory.newCameraPosition(pos), if (follow) 600 else 250, null)
    }
    Box(modifier) {
        AndroidView({ mapView }, Modifier.fillMaxSize())
        when {
            !granted -> Notice(Modifier.fillMaxSize(), dark, "位置情報の許可がありません (設定 → アプリ → 位置情報)")
            location == null -> Text(
                "現在地を探しています…", color = Color(0xFFB0BAC4), fontSize = 11.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(6.dp),
            )
        }
    }
}

@Composable
private fun Notice(modifier: Modifier, dark: Boolean, text: String) {
    Box(modifier.background(if (dark) Color(0xFF1B2128) else Color(0xFFDDE3E8)), contentAlignment = Alignment.Center) {
        Text(text, color = if (dark) Color(0xFF8A96A3) else Color(0xFF4A5560), fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(8.dp))
    }
}

private fun mapsApiKey(context: Context): String = runCatching {
    @Suppress("DEPRECATION")
    context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
        .metaData?.getString("com.google.android.geo.API_KEY").orEmpty()
}.getOrDefault("")

private fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** 地図の View (タッチは受け取らない: 地図の上・下のメーターのタップ、2 本指の操作はダッシュボード側で扱う) */
private fun newMapView(context: Context, camera: CameraPosition?, scheme: Int): MapView =
    object : MapView(context, GoogleMapOptions().compassEnabled(false).mapToolbarEnabled(false).zoomControlsEnabled(false)
        .mapColorScheme(scheme)
        .also { o -> camera?.let { o.camera(it) } }) {
        override fun dispatchTouchEvent(ev: android.view.MotionEvent?): Boolean = false
    }.apply { onCreate(null) }

/**
 * 地図の配色 (端末のナイトモードには合わせず、アプリの「暗い配色」の設定どおり)。
 * 地図 (地名あり・なし) は明るい配色に暗いスタイルを重ねて暗くする (見た目を今までと同じに)、地形は暗い配色そのもの
 */
private fun colorScheme(o: MapOptions): Int =
    if (o.dark && o.type == "TERRAIN") com.google.android.gms.maps.model.MapColorScheme.DARK
    else com.google.android.gms.maps.model.MapColorScheme.LIGHT

/** メーターごとの最後の見え方 (場所・ズーム・傾き・向き) */
private object LastCamera {
    private val positions = HashMap<String, CameraPosition>()
    fun of(key: String): CameraPosition? = positions[key]
    fun set(key: String, p: CameraPosition) { positions[key] = p }
}

/**
 * 現在地 (GPS と、あればネットワークの位置。0.5 秒ごと) と進行方向。アプリで 1 つ。
 * 地図が出ている間は位置を取り、地図が消えてもしばらく (ページの切り替えの間) は取り続ける。
 * 最後の位置・向きは残しておく (ページを戻したときにすぐ・同じ向きで出す)
 */
private object LocationTracker {
    val location = kotlinx.coroutines.flow.MutableStateFlow<Location?>(null)
    /** 進行方向: 動いているとき (約 5 km/h 以上) の GPS の向き。止まったら最後の向きのまま */
    val bearing = kotlinx.coroutines.flow.MutableStateFlow(0f)
    private var users = 0
    private var lm: LocationManager? = null
    private val handler = android.os.Handler(Looper.getMainLooper())
    private val stopper = Runnable { stop() }
    /** 地図が消えてから位置を取るのをやめるまで */
    private const val LINGER_MS = 5 * 60_000L

    private val listener = LocationListener { l ->
        // GPS の位置を優先 (ネットワークの位置は GPS が古いときだけ)
        val cur = location.value
        if (cur == null || l.provider == LocationManager.GPS_PROVIDER || cur.provider != LocationManager.GPS_PROVIDER ||
            l.time - cur.time > 5_000L) {
            location.value = l
            if (l.hasBearing() && l.speed > 1.4f) bearing.value = l.bearing
        }
    }

    @SuppressLint("MissingPermission")
    fun acquire(context: Context) {
        users++
        handler.removeCallbacks(stopper)
        if (lm != null) return
        val m = context.applicationContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return
        runCatching {
            if (location.value == null)
                (m.getLastKnownLocation(LocationManager.GPS_PROVIDER) ?: m.getLastKnownLocation(LocationManager.NETWORK_PROVIDER))?.let { location.value = it }
            if (m.isProviderEnabled(LocationManager.GPS_PROVIDER))
                m.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, listener, Looper.getMainLooper())
            if (m.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
                m.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000L, 0f, listener, Looper.getMainLooper())
            lm = m
        }
    }

    fun release() {
        users = (users - 1).coerceAtLeast(0)
        if (users == 0) { handler.removeCallbacks(stopper); handler.postDelayed(stopper, LINGER_MS) }
    }

    private fun stop() {
        if (users > 0) return
        lm?.let { m -> runCatching { m.removeUpdates(listener) } }
        lm = null
    }
}

/** 暗い配色 (夜・ダッシュボード向け) */
private const val DARK_STYLE = """[
{"elementType":"geometry","stylers":[{"color":"#1d2329"}]},
{"elementType":"labels.text.fill","stylers":[{"color":"#8a96a3"}]},
{"elementType":"labels.text.stroke","stylers":[{"color":"#1d2329"}]},
{"featureType":"poi","stylers":[{"visibility":"off"}]},
{"featureType":"transit","stylers":[{"visibility":"off"}]},
{"featureType":"road","elementType":"geometry","stylers":[{"color":"#38414a"}]},
{"featureType":"road","elementType":"geometry.stroke","stylers":[{"color":"#212a33"}]},
{"featureType":"road.highway","elementType":"geometry","stylers":[{"color":"#5a4a3a"}]},
{"featureType":"road.highway","elementType":"geometry.stroke","stylers":[{"color":"#2a2420"}]},
{"featureType":"water","elementType":"geometry","stylers":[{"color":"#0e1a26"}]},
{"featureType":"landscape.man_made","elementType":"geometry","stylers":[{"color":"#232a31"}]}
]"""

/** 地名・道路名などの文字を消す */
private const val NO_LABELS_STYLE = """[{"elementType":"labels","stylers":[{"visibility":"off"}]}]"""
