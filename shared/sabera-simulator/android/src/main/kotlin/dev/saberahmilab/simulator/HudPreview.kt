package dev.saberahmilab.simulator

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.saberahmilab.core.hud.CanvasLimits
import dev.saberahmilab.core.hud.GlassFontProfile
import dev.saberahmilab.core.hud.HudImage
import dev.saberahmilab.core.hud.HudTextLayout
import dev.saberahmilab.design.LocalPalette

/** 3bit（8階調）に量子化した表示用ビットマップ。SDK は `pixel >> 5` で量子化する（公式資料）。 */
fun HudImage.toQuantizedBitmap(): Bitmap {
    val px = IntArray(width * height) { i ->
        val v = pixels[i].toInt() and 0xFF
        val q = (v shr 5) * 255 / 7
        (0xFF shl 24) or (q shl 16) or (q shl 8) or q
    }
    return Bitmap.createBitmap(px, width, height, Bitmap.Config.ARGB_8888)
}

/**
 * 576×360 のグラス表示プレビュー。
 * - 文字はプロファイル（既定は推定値）で折り返し、矩形外を表示しない。
 * - はみ出しを赤枠で示し、件数を下に出す（G4「HUD のクリッピングなし」の確認用）。
 * - 表示色は実機の発色を再現しない（未確認）。明度だけを扱う。
 */
@Composable
fun HudPreview(
    canvas: SimCanvas,
    modifier: Modifier = Modifier,
    profile: GlassFontProfile = GlassFontProfile.ASSUMED,
    showSafeArea: Boolean = true,
    showBounds: Boolean = false,
    caption: String? = null,
) {
    val p = LocalPalette.current
    val measurer = rememberTextMeasurer()
    val bitmaps = remember(canvas.images) { canvas.images.mapValues { it.value.toQuantizedBitmap().asImageBitmap() } }
    val overflows = remember(canvas.texts, profile) {
        canvas.texts.values.filter { HudTextLayout.layout(it.text, it.width, it.height, profile).overflow }.map { it.id }.toSet()
    }
    val ink = Color(0xFFEAF2EC)
    val describe = buildString {
        append("グラス表示プレビュー。")
        if (!canvas.open) append("キャンバスは閉じています。")
        canvas.texts.values.sortedBy { it.y * 1000 + it.x }.forEach { append(it.text.replace('\n', ' ')).append("。") }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .aspectRatio(CanvasLimits.WIDTH / CanvasLimits.HEIGHT.toFloat())
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black)
                .border(1.dp, p.outline, RoundedCornerShape(10.dp))
                .semantics { contentDescription = describe },
        ) {
            val s = size.width / CanvasLimits.WIDTH
            if (showSafeArea) {
                val m = CanvasLimits.SAFE_MARGIN * s
                drawRect(Color(0x33FFFFFF), Offset(m, m), Size(size.width - 2 * m, size.height - 2 * m), style = Stroke(1f))
            }
            canvas.images.values.sortedBy { it.id }.forEach { img ->
                val bmp: ImageBitmap = bitmaps[img.id] ?: return@forEach
                drawImage(
                    bmp,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(img.width, img.height),
                    dstOffset = IntOffset((img.x * s).toInt(), (img.y * s).toInt()),
                    dstSize = IntSize((img.width * s).toInt(), (img.height * s).toInt()),
                )
            }
            // 文字は画像の手前（公式資料）。
            canvas.texts.values.sortedBy { it.id }.forEach { t ->
                val layout = HudTextLayout.layout(t.text, t.width, t.height, profile)
                val left = t.x * s
                val top = t.y * s
                clipRect(left, top, left + t.width * s, top + t.height * s) {
                    val style = TextStyle(
                        color = ink,
                        fontSize = (profile.lineHeightPx * 0.74f * s).toSp(),
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Medium,
                    )
                    layout.lines.forEachIndexed { i, line ->
                        var x = left
                        val y = top + i * profile.lineHeightPx * s
                        var k = 0
                        while (k < line.length) {
                            val cp = line.codePointAt(k)
                            val ch = String(Character.toChars(cp))
                            drawText(measurer, ch, topLeft = Offset(x, y), style = style)
                            x += profile.advanceOf(cp) * s
                            k += Character.charCount(cp)
                        }
                    }
                }
                if (showBounds || t.id in overflows) {
                    drawRect(
                        if (t.id in overflows) Color(0xFFFF4D4D) else Color(0x5566CCFF),
                        Offset(left, top), Size(t.width * s, t.height * s), style = Stroke(if (t.id in overflows) 2.5f else 1f),
                    )
                }
            }
            if (!canvas.open) {
                drawRect(Color(0x55000000))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val note = buildString {
                append("576×360 · 文字 ${profile.name}")
                if (!profile.isMeasured) append(" · 実機の文字サイズは未確認")
                if (overflows.isNotEmpty()) append(" · はみ出し ${overflows.size} 件")
                caption?.let { append(" · ").append(it) }
            }
            Text(
                note,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = if (overflows.isNotEmpty()) p.danger else p.textDim,
            )
        }
    }
}
