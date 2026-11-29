package com.obdmeter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp

/** Web 版では地図を出さない (Android 版で Google マップを表示する) */
@Composable
actual fun NavMap(options: MapOptions, camera: (speedKmh: Float?) -> Pair<Float, Float>, cameraKey: Any, modifier: Modifier) {
    val dark = options.dark
    Box(modifier.background(if (dark) Color(0xFF1B2128) else Color(0xFFDDE3E8)), contentAlignment = Alignment.Center) {
        Text("地図 (Android 版で表示します)", color = if (dark) Color(0xFF8A96A3) else Color(0xFF4A5560), fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}
