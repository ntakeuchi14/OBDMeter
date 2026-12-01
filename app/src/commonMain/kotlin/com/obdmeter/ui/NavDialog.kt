package com.obdmeter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.obdmeter.nav.NavPlace
import com.obdmeter.nav.NavRoute
import com.obdmeter.nav.NavService
import com.obdmeter.nav.Navigator
import com.obdmeter.nav.RouteOptions
import com.obdmeter.ui.gauges.GaugeColors
import kotlinx.coroutines.launch

/**
 * 地図の長押しで出すナビゲーションの画面。
 * 案内していなければ 目的地の検索 → 経路の選択 → 案内開始、案内中なら 残りの表示と案内の中止
 */
@Composable
fun NavDialog(onClose: () -> Unit) {
    val guidance by Navigator.guidance.collectAsState()
    val g = guidance
    if (g != null) {
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text("ナビゲーション中") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(g.destination.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    if (g.destination.address.isNotEmpty()) Text(g.destination.address, fontSize = 12.sp, color = GaugeColors.SubText)
                    Text(
                        if (g.arrived) "目的地に到着しました"
                        else "残り ${Navigator.formatDistance(g.remainingM)}・約 ${Navigator.formatDuration(g.remainingS)}",
                        fontSize = 15.sp,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        var voice by remember { mutableStateOf(Navigator.voice) }
                        Checkbox(voice, { voice = it; Navigator.voice = it })
                        Text("音声で案内", fontSize = 14.sp)
                    }
                }
            },
            confirmButton = { Button(onClick = { Navigator.stop(); onClose() }) { Text("ナビゲーション中止") } },
            dismissButton = { TextButton(onClick = onClose) { Text("閉じる") } },
        )
        return
    }

    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var places by remember { mutableStateOf<List<NavPlace>?>(null) }
    var dest by remember { mutableStateOf<NavPlace?>(null) }
    var routes by remember { mutableStateOf<List<NavRoute>?>(null) }
    var selected by remember { mutableStateOf(0) }
    var options by remember { mutableStateOf(RouteOptions()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val reason = remember { NavService.unavailableReason() }

    fun search() {
        if (query.isBlank()) return
        busy = true; error = null
        scope.launch {
            runCatching { NavService.searchPlaces(query.trim(), Navigator.location.value) }
                .onSuccess { places = it; if (it.isEmpty()) error = "見つかりませんでした" }
                .onFailure { error = "検索できませんでした: ${it.message}" }
            busy = false
        }
    }
    // 目的地・探し方が決まったら経路を探す
    LaunchedEffect(dest, options) {
        val d = dest ?: return@LaunchedEffect
        val from = Navigator.location.value
        if (from == null) { error = "現在地がわかりません (地図に現在地が出てから使ってください)"; return@LaunchedEffect }
        busy = true; error = null; routes = null; selected = 0
        runCatching { NavService.computeRoutes(from, d.point, options) }
            .onSuccess { routes = it; if (it.isEmpty()) error = "経路が見つかりませんでした" }
            .onFailure { error = "経路を探せませんでした: ${it.message}" }
        busy = false
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (dest == null) "目的地を探す" else "経路を選ぶ") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (reason != null) {
                    Text(reason, color = GaugeColors.Warn, fontSize = 13.sp)
                    return@Column
                }
                val d = dest
                if (d == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it }, singleLine = true,
                            label = { Text("目的地 (施設名・住所など)") },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { search() }),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { search() }, enabled = !busy && query.isNotBlank()) { Text("検索") }
                    }
                    places?.forEach { p ->
                        Column(
                            Modifier.fillMaxWidth().background(Color(0x14FFFFFF), RoundedCornerShape(6.dp)).clickable { dest = p }.padding(8.dp)
                        ) {
                            Text(p.name, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            if (p.address.isNotEmpty()) Text(p.address, fontSize = 12.sp, color = GaugeColors.SubText)
                        }
                    }
                } else {
                    Text(d.name, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    if (d.address.isNotEmpty()) Text(d.address, fontSize = 12.sp, color = GaugeColors.SubText)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(options.avoidTolls, { options = options.copy(avoidTolls = it) })
                        Text("有料道路を避ける", fontSize = 13.sp)
                        Checkbox(options.avoidHighways, { options = options.copy(avoidHighways = it) })
                        Text("高速道路を避ける", fontSize = 13.sp)
                    }
                    routes?.forEachIndexed { i, r ->
                        Row(
                            Modifier.fillMaxWidth().background(Color(0x14FFFFFF), RoundedCornerShape(6.dp)).clickable { selected = i }.padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected == i, { selected = i })
                            Column(Modifier.weight(1f)) {
                                Text("${Navigator.formatDuration(r.durationS)}・${Navigator.formatDistance(r.distanceM)}" + if (r.hasTolls) "・有料" else "",
                                    fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Text(if (r.description.isNotEmpty()) "${r.description} 経由" else "経路 ${i + 1}", fontSize = 12.sp, color = GaugeColors.SubText)
                            }
                        }
                    }
                    OutlinedButton(onClick = { dest = null; routes = null }) { Text("目的地を選び直す") }
                }
                if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp)); Text("探しています…", fontSize = 13.sp)
                }
                error?.let { Text(it, color = GaugeColors.Warn, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            val d = dest; val r = routes?.getOrNull(selected)
            Button(onClick = { if (d != null && r != null) { Navigator.start(d, r, options); onClose() } }, enabled = d != null && r != null && !busy) {
                Text("案内開始")
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("閉じる") } },
    )
}
