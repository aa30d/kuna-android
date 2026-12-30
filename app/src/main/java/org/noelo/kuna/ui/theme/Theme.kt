package org.noelo.kuna.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Palette taken from the wasm build at decompile.run: near-black editor ground, a single
 * red-orange accent for keywords and the wordmark, and the muted syntax set the web
 * decompiler uses for the C pane.
 */
@Immutable
data class KunaColors(
    val ground: Color = Color(0xFF0A0B0D),
    val panel: Color = Color(0xFF101318),
    val panelAlt: Color = Color(0xFF151A20),
    val raised: Color = Color(0xFF1B212A),
    val border: Color = Color(0xFF252C36),
    val borderStrong: Color = Color(0xFF323B47),
    val text: Color = Color(0xFFE7EAF0),
    val textDim: Color = Color(0xFF8C95A5),
    val textFaint: Color = Color(0xFF5A6372),
    val accent: Color = Color(0xFFF2555A),
    val accentDim: Color = Color(0xFF7A2A2E),
    val keyword: Color = Color(0xFFF2555A),
    val type: Color = Color(0xFF7FDBCA),
    val function: Color = Color(0xFF82AAFF),
    val string: Color = Color(0xFFC3E88D),
    val number: Color = Color(0xFFF78C6C),
    val comment: Color = Color(0xFF5C6773),
    val label: Color = Color(0xFFBB80B3),
    val ok: Color = Color(0xFF7FD88F),
    val warn: Color = Color(0xFFE6C07B),
    val lineHighlight: Color = Color(0xFF1A212B),
    val selection: Color = Color(0xFF24313F),
)

val LocalKunaColors = staticCompositionLocalOf { KunaColors() }

private val KunaTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        letterSpacing = (-0.5).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 10.5.sp,
        letterSpacing = 0.6.sp,
    ),
)

val MonoStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 12.5.sp,
    lineHeight = 19.sp,
)

@Composable
fun KunaTheme(content: @Composable () -> Unit) {
    // The workbench is dark-only on purpose: it mirrors the web decompiler's editor.
    val colors = KunaColors()
    val scheme = darkColorScheme(
        primary = colors.accent,
        onPrimary = Color(0xFF1A0507),
        secondary = colors.function,
        background = colors.ground,
        onBackground = colors.text,
        surface = colors.panel,
        onSurface = colors.text,
        surfaceVariant = colors.panelAlt,
        onSurfaceVariant = colors.textDim,
        outline = colors.border,
        error = colors.accent,
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalKunaColors provides colors) {
        MaterialTheme(colorScheme = scheme, typography = KunaTypography, content = content)
    }
}
