package dev.saberahmilab.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * アプリごとの色調。共通の意味色（危険・注意・正常）は形と文字でも区別できるよう、
 * コンポーネント側でアイコンとラベルを必ず併記する（色だけに頼らない）。
 */
@Immutable
data class AppPalette(
    val background: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val outline: Color,
    val text: Color,
    val textDim: Color,
    val accent: Color,
    val accentText: Color,
    val ok: Color = Color(0xFF5BD69A),
    val warn: Color = Color(0xFFF2C14E),
    val danger: Color = Color(0xFFFF5C5C),
    val info: Color = Color(0xFF6FB7FF),
)

object Palettes {
    /** 既定（ニュートラルなダーク）。各アプリは copy で独自色を定義する。 */
    val Neutral = AppPalette(
        background = Color(0xFF0E1013),
        surface = Color(0xFF171A1F),
        surfaceHigh = Color(0xFF20252C),
        outline = Color(0xFF2E343D),
        text = Color(0xFFE9EDF2),
        textDim = Color(0xFF9AA4B2),
        accent = Color(0xFF4FD1C5),
        accentText = Color(0xFF041513),
    )
}

val LocalPalette = staticCompositionLocalOf { Palettes.Neutral }

/** 数値表示は等幅で桁がずれないようにする。 */
val MonoNumeric = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)

@Composable
fun SaberaTheme(palette: AppPalette = Palettes.Neutral, content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = palette.accent,
        onPrimary = palette.accentText,
        background = palette.background,
        onBackground = palette.text,
        surface = palette.surface,
        onSurface = palette.text,
        surfaceVariant = palette.surfaceHigh,
        onSurfaceVariant = palette.textDim,
        outline = palette.outline,
        error = palette.danger,
    )
    val base = Typography()
    val typography = base.copy(
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = base.labelSmall.copy(letterSpacing = 1.2.sp, fontWeight = FontWeight.SemiBold),
    )
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
