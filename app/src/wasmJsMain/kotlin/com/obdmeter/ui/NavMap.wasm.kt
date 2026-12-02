package com.obdmeter.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private fun jsMapPlace(id: String, x: Double, y: Double, w: Double, h: Double): Unit = js("window.obdMap.place(id, x, y, w, h)")
private fun jsMapOptions(id: String, dark: Boolean, traffic: Boolean, type: String, buildings: Boolean): Unit =
    js("window.obdMap.options(id, dark, traffic, type, buildings)")
private fun jsMapCamera(id: String, zoom: Double, tilt: Double): Unit = js("window.obdMap.camera(id, zoom, tilt)")
private fun jsMapRemove(id: String): Unit = js("window.obdMap.remove(id)")
private fun jsMapHide(id: String): Unit = js("window.obdMap.hide(id)")
private fun jsMapShow(id: String): Unit = js("window.obdMap.show(id)")
private fun jsMapPan(id: String, dx: Double, dy: Double): Unit = js("window.obdMap.pan(id, dx, dy)")
private fun jsMapFollow(id: String, on: Boolean): Unit = js("window.obdMap.follow(id, on)")
private fun jsMapState(id: String): String = js("window.obdMap ? window.obdMap.state(id) : 'nokey'")
private fun jsMapSpeed(): Double = js("window.obdMap ? window.obdMap.speedKmh() : -1")
private fun jsMapHasKey(): Boolean = js("!!(window.obdMap && window.obdMap.hasKey())")

private var nextMapId = 0

/**
 * Web 版の地図: Google マップ (JavaScript API) をこの画面の後ろに置き、地図の場所だけ画面を透明に抜いて見せる
 * (上に重ねたメーターは今までどおり手前に見える)。現在地はブラウザーの位置情報
 */
@Composable
actual fun NavMap(options: MapOptions, camera: (speedKmh: Float?) -> Pair<Float, Float>, cameraKey: Any,
    control: com.obdmeter.ui.gauges.MapControl, modifier: Modifier, key: String?) {
    val hasKey = remember { jsMapHasKey() }
    if (!hasKey) {
        Notice(modifier, options.dark, "地図: Google マップ (JavaScript) の API キーが設定されていません")
        return
    }
    // メーターごとの地図はページを切り替えても取っておく (隠すだけ)
    val id = remember(key) { if (key != null) "gauge$key" else "map${nextMapId++}" }
    val cameraFor by rememberUpdatedState(camera)
    val density = LocalDensity.current.density
    var state by remember { mutableStateOf("waiting") }
    DisposableEffect(id) { onDispose { if (key != null) jsMapHide(id) else jsMapRemove(id) } }
    LaunchedEffect(id, options) { jsMapOptions(id, options.dark, options.traffic, options.type, options.buildings) }
    // 指・iDrive で地図を動かす (画面の px → CSS の px)
    LaunchedEffect(id, control) { control.pans.collect { p -> jsMapPan(id, (p.d.x / density).toDouble(), (p.d.y / density).toDouble()) } }
    val follow = control.follow
    LaunchedEffect(id, follow) { jsMapFollow(id, follow) }
    // 速度に合わせたズーム・傾き (上書き中はその値) を 0.5 秒ごとに
    LaunchedEffect(id, cameraKey) {
        while (true) {
            val s = jsMapSpeed().takeIf { it >= 0.0 }?.toFloat()
            val (z, t) = cameraFor(s)
            jsMapCamera(id, z.toDouble(), t.toDouble())
            // 隠したあと同じ場所で出し直したとき (置き直しが来ないことがある) も見えるように
            jsMapShow(id)
            state = jsMapState(id)
            delay(500)
        }
    }
    Box(
        modifier.onGloballyPositioned { c ->
            val r = c.boundsInWindow()
            jsMapPlace(id, (r.left / density).toDouble(), (r.top / density).toDouble(), (r.width / density).toDouble(), (r.height / density).toDouble())
        }
    ) {
        // 地図の場所だけ画面を透明に抜く (後ろの地図が見える)
        Canvas(Modifier.fillMaxSize()) { drawRect(Color.Black, blendMode = BlendMode.Clear) }
        val msg = when (state) {
            "loadfail" -> "Google マップを読み込めませんでした (API キーの設定を確認してください)"
            "authfail" -> "Google マップの API キーが使えません (Maps JavaScript API の有効化・キーの制限を確認してください)"
            "denied" -> "位置情報の許可がありません (ブラウザーのサイトの設定)"
            "unsupported" -> "このブラウザーでは位置情報を使えません"
            "waiting" -> "現在地を探しています…"
            else -> null
        }
        if (msg != null) Text(msg, color = Color(0xFFB0BAC4), fontSize = 11.sp, textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.BottomCenter).background(Color(0x99000000)).padding(6.dp))
    }
}

@Composable
private fun Notice(modifier: Modifier, dark: Boolean, text: String) {
    Box(modifier.background(if (dark) Color(0xFF1B2128) else Color(0xFFDDE3E8)), contentAlignment = Alignment.Center) {
        Text(text, color = if (dark) Color(0xFF8A96A3) else Color(0xFF4A5560), fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(8.dp))
    }
}
