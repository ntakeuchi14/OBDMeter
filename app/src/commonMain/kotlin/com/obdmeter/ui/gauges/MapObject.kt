package com.obdmeter.ui.gauges

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import com.obdmeter.ui.NavMap

/**
 * 地図オブジェクト: 現在地を中心にした地図 (カーナビのように進行方向が上)。
 * 中心に現在地の矢印を描き、設定に応じて左右・上下の端をフェードアウトさせる
 */
@Composable
internal fun MapObject(look: GaugeLook, modifier: Modifier) {
    Box(modifier) {
        NavMap(look.mapZoom, look.mapTilt, look.mapDark, Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            // フェード: 端の色から透明へ (地図の端をページの背景になじませる)
            val fc = look.mapFadeColor
            clipRect {
                if (look.mapFadeH) {
                    val fw = w * look.mapFadeWidth
                    drawRect(Brush.horizontalGradient(listOf(fc, fc.copy(alpha = 0f)), 0f, fw), Offset.Zero, Size(fw, h))
                    drawRect(Brush.horizontalGradient(listOf(fc.copy(alpha = 0f), fc), w - fw, w), Offset(w - fw, 0f), Size(fw, h))
                }
                if (look.mapFadeV) {
                    val fh = h * look.mapFadeWidth
                    drawRect(Brush.verticalGradient(listOf(fc, fc.copy(alpha = 0f)), 0f, fh), Offset.Zero, Size(w, fh))
                    drawRect(Brush.verticalGradient(listOf(fc.copy(alpha = 0f), fc), h - fh, h), Offset(0f, h - fh), Size(w, fh))
                }
            }
            // 現在地の矢印 (進行方向が上なので、いつも上向き)
            val r = minOf(w, h) * 0.05f * look.mapArrowSize
            val c = Offset(w / 2f, h / 2f)
            val arrow = Path().apply {
                moveTo(c.x, c.y - r)
                lineTo(c.x + r * 0.75f, c.y + r * 0.8f)
                lineTo(c.x, c.y + r * 0.35f)
                lineTo(c.x - r * 0.75f, c.y + r * 0.8f)
                close()
            }
            drawCircle(look.mapArrowColor.copy(alpha = 0.18f), r * 1.8f, c)
            drawPath(arrow, look.mapArrowColor)
            drawPath(arrow, Color.White, style = Stroke(r * 0.12f))
        }
    }
}
