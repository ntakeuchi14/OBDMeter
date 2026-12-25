package com.obdmeter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.obdmeter.core.PidCatalog
import com.obdmeter.core.PidDef
import com.obdmeter.data.GaugeConfig
import com.obdmeter.data.GaugeStyle
import com.obdmeter.data.Layout
import com.obdmeter.ui.gauges.GaugeColors

internal fun fmt(v: Double): String = if (v == kotlin.math.floor(v)) v.toLong().toString() else v.toString()


/** 数値入力。空欄は null。入力途中 ("-" や "1.") の間は値を確定しない */
@Composable
fun NumberField(
    label: String,
    value: Double?,
    placeholder: Double?,
    resetKey: Any,
    modifier: Modifier = Modifier,
    onChange: (Double?) -> Unit,
) {
    var text by remember(resetKey) { mutableStateOf(value?.let(::fmt).orEmpty()) }
    val invalid = text.isNotBlank() && text.toDoubleOrNull() == null
    OutlinedTextField(
        value = text,
        onValueChange = { t ->
            text = t.filter { it.isDigit() || it == '.' || it == '-' }
            when {
                text.isBlank() -> onChange(null)
                text.toDoubleOrNull() != null -> onChange(text.toDouble())
            }
        },
        label = { Text(label) },
        placeholder = { if (placeholder != null) Text(fmt(placeholder)) },
        isError = invalid,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}

@Composable
internal fun ColorDot(color: Color, selected: Boolean, name: String, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(end = 6.dp)
            .size(28.dp)
            .clip(CircleShape)
            .background(color)
            .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else GaugeColors.CardBorder, CircleShape)
            .clickable(onClickLabel = name, onClick = onClick),
    )
}

/** 項目選びの絞り込みのキーワード (アプリを閉じるまで覚えておく。同じ種類の項目を続けて追加しやすく) */
private object ItemPickerMemory {
    var query: String = ""
}

/**
 * 表示する項目を選ぶ。カスタム PID と標準項目を同じ一覧から選べる。
 */
@Composable
fun ItemPickerDialog(
    catalog: PidCatalog,
    supported: Set<Int>?,
    onPick: (PidDef) -> Unit,
    onCreateCustom: () -> Unit,
    onDismiss: () -> Unit,
    title: String = "表示する項目",
    /** 複数選ぶとき: 選んである項目 (印を付ける。選んでも閉じない) */
    selected: Set<String>? = null,
    /** 項目ごとに車からの読み方 (まとめ読み・個別読み) を出す */
    showReadKind: Boolean = false,
) {
    // 前に入れた絞り込みのキーワードから始める
    var query by remember { mutableStateOf(ItemPickerMemory.query) }
    @Composable
    fun Pick(d: PidDef, unsupported: Boolean) =
        PickerRow(d, unsupported, selected?.contains(d.key), if (showReadKind) com.obdmeter.core.Pids.readKind(d, catalog::get).label else null) { onPick(d) }
    fun matches(d: PidDef) = query.isBlank() ||
        d.name.contains(query, ignoreCase = true) || d.shortName.contains(query, ignoreCase = true) ||
        d.unit.contains(query, ignoreCase = true)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; ItemPickerMemory.query = it },
                    placeholder = { Text("絞り込み (例: 温度)") },
                    singleLine = true,
                    trailingIcon = if (query.isNotEmpty()) {
                        { TextButton(onClick = { query = ""; ItemPickerMemory.query = "" }) { Text("消す") } }
                    } else null,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 440.dp)) {
                    item { SectionHeader("カスタム PID") }
                    items(catalog.custom.filter(::matches), key = { it.key }) { d ->
                        Pick(d, unsupported = false)
                    }
                    item {
                        TextButton(onClick = onCreateCustom) {
                            Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("カスタム PID を作成")
                        }
                        HorizontalDivider()
                    }
                    val (device, car) = com.obdmeter.core.Pids.ALL.filter(::matches).partition(com.obdmeter.core.DeviceItems::isDevice)
                    val (bmw, std) = car.partition(com.obdmeter.core.Pids::isBmwSpecific)
                    if (bmw.isNotEmpty()) {
                        item { SectionHeader("BMW 固有の項目") }
                        items(bmw, key = { it.key }) { d -> Pick(d, isUnsupported(d, supported)) }
                    }
                    item { SectionHeader("標準の項目") }
                    items(std, key = { it.key }) { d ->
                        Pick(d, isUnsupported(d, supported))
                    }
                    if (device.isNotEmpty()) {
                        item { SectionHeader("端末のセンサー (車につながなくても動く・反応の確認用)") }
                        items(device, key = { it.key }) { d -> Pick(d, false) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("閉じる") } },
    )
}

@Composable
private fun SectionHeader(text: String) {
    Text(text, color = GaugeColors.Accent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
}

@Composable
private fun PickerRow(d: PidDef, unsupported: Boolean, checked: Boolean? = null, readKind: String? = null, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp)) {
        Text(
            (if (checked == true) "✓ " else "") + d.name,
            color = if (checked == true) GaugeColors.Accent else if (unsupported) GaugeColors.SubText else GaugeColors.Text,
            fontWeight = if (checked == true) FontWeight.Bold else null,
        )
        Text(
            (readKind?.let { "[$it]  " } ?: "") +
                "${d.sourceLabel()}  ${d.unit}" + if (unsupported) "  ・この車両は非対応" else "",
            color = GaugeColors.SubText, fontSize = 12.sp,
        )
    }
}
