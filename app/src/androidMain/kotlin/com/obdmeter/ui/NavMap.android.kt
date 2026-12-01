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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
    control: com.obdmeter.ui.gauges.MapControl, modifier: Modifier) {
    val dark = options.dark
    val context = LocalContext.current
    val cameraFor by androidx.compose.runtime.rememberUpdatedState(camera)
    val apiKey = remember { mapsApiKey(context) }
    remember { com.obdmeter.nav.NavService.init(context) }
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
    val location by rememberLocation(context, granted)
    // 進行方向: 動いているとき (約 5 km/h 以上) の GPS の向き。止まったら最後の向きのまま
    var bearing by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(location) {
        location?.let {
            if (it.hasBearing() && it.speed > 1.4f) bearing = it.bearing
            // ナビゲーション: 現在地から次に曲がる所・残りを計算
            com.obdmeter.nav.Navigator.onLocation(com.obdmeter.nav.GeoPoint(it.latitude, it.longitude), if (it.hasSpeed()) it.speed * 3.6f else null)
        }
    }

    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val mapView = remember {
        // タッチは受け取らない (地図の上・下のメーターのタップ、2 本指の操作はダッシュボード側で扱う)
        object : MapView(context, GoogleMapOptions().compassEnabled(false).mapToolbarEnabled(false).zoomControlsEnabled(false)) {
            override fun dispatchTouchEvent(ev: android.view.MotionEvent?): Boolean = false
        }.apply { onCreate(null) }
    }
    var map by remember { mutableStateOf<GoogleMap?>(null) }
    var routeLine by remember { mutableStateOf<com.google.android.gms.maps.model.Polyline?>(null) }
    var destMarker by remember { mutableStateOf<com.google.android.gms.maps.model.Marker?>(null) }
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
        m.setMapStyle(if (styles.isEmpty()) null else MapStyleOptions("[" + styles.joinToString(",") { it.trim().removePrefix("[").removeSuffix("]") } + "]"))
        m.isTrafficEnabled = options.traffic
        m.isBuildingsEnabled = options.buildings
    }
    // 現在地の青い点 (地図を動かしたときに現在地がわかるように)
    LaunchedEffect(map, granted) {
        val m = map ?: return@LaunchedEffect
        runCatching { m.isMyLocationEnabled = granted }
    }
    // ナビゲーション中の経路と目的地
    val guidance by com.obdmeter.nav.Navigator.guidance.collectAsState()
    val route = guidance?.route
    val destination = guidance?.destination
    LaunchedEffect(map, route, destination) {
        val m = map ?: return@LaunchedEffect
        routeLine?.remove(); routeLine = null
        destMarker?.remove(); destMarker = null
        if (route != null && route.points.size >= 2) {
            routeLine = m.addPolyline(
                com.google.android.gms.maps.model.PolylineOptions()
                    .addAll(route.points.map { LatLng(it.lat, it.lng) })
                    .color(0xE02F9BFF.toInt()).width(14f).geodesic(false)
                    .jointType(com.google.android.gms.maps.model.JointType.ROUND)
                    .startCap(com.google.android.gms.maps.model.RoundCap()).endCap(com.google.android.gms.maps.model.RoundCap())
            )
        }
        if (destination != null) {
            destMarker = m.addMarker(com.google.android.gms.maps.model.MarkerOptions().position(LatLng(destination.point.lat, destination.point.lng)).title(destination.name))
        }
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

/** 現在地 (GPS と、あればネットワークの位置。0.5 秒ごと) */
@SuppressLint("MissingPermission")
@Composable
private fun rememberLocation(context: Context, granted: Boolean) = produceState<Location?>(null, granted) {
    if (!granted) return@produceState
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return@produceState
    val listener = LocationListener { l ->
        // GPS の位置を優先 (ネットワークの位置は GPS が古いときだけ)
        val cur = value
        if (cur == null || l.provider == LocationManager.GPS_PROVIDER || cur.provider != LocationManager.GPS_PROVIDER ||
            l.time - cur.time > 5_000L) value = l
    }
    runCatching {
        (lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER))?.let { value = it }
        if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER))
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0f, listener, Looper.getMainLooper())
        if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
            lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000L, 0f, listener, Looper.getMainLooper())
    }
    awaitDispose { lm.removeUpdates(listener) }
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
