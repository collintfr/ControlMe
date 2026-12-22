package app.controlme.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlin.math.abs

/** Every color ControlMe draws with. */
data class Colors(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val line: Color,
    val text: Color,
    val muted: Color,
    val dim: Color,
    val accent: Color,
    val accentDark: Color,
    val onAccent: Color,
    /** The glow behind block screens. */
    val glow: Color,
) {
    companion object {
        /** The colors from docs/mockups. Phones before Android 12 use them. */
        val Mockups = Colors(
            bg = Color(0xFF0E1014), surface = Color(0xFF171A20), surface2 = Color(0xFF20242C), line = Color(0xFF2A2F38),
            text = Color(0xFFECEEF1), muted = Color(0xFF9BA1AA), dim = Color(0xFF5E646D),
            accent = Color(0xFF8EA2FF), accentDark = Color(0xFF2B3366), onAccent = Color(0xFF10142B), glow = Color(0xFF1D2350),
        )

        fun from(s: ColorScheme) = Colors(
            bg = s.surfaceContainerLowest, surface = s.surfaceContainerLow, surface2 = s.surfaceContainerHigh, line = s.outlineVariant,
            text = s.onSurface, muted = s.onSurfaceVariant, dim = s.outline,
            accent = s.primary, accentDark = s.primaryContainer, onAccent = s.onPrimary,
            glow = lerp(s.surfaceContainerLowest, s.primaryContainer, 0.6f),
        )
    }
}

/** The colors in use. On Android 12 and newer, they come from your phone's color settings (Material You). */
object Palette {
    private var c by mutableStateOf(Colors.Mockups)

    fun use(colors: Colors) { c = colors }

    /** Reads your phone's colors again. */
    fun load(context: Context) {
        use(if (Build.VERSION.SDK_INT >= 31) Colors.from(dynamicDarkColorScheme(context)) else Colors.Mockups)
    }

    val Bg get() = c.bg
    val Surface get() = c.surface
    val Surface2 get() = c.surface2
    val Line get() = c.line
    val Text get() = c.text
    val Muted get() = c.muted
    val Dim get() = c.dim
    val Accent get() = c.accent
    val AccentDark get() = c.accentDark
    val OnAccent get() = c.onAccent
    val Glow get() = c.glow

    // These carry a meaning, so they stay the same with any system color.
    val Warn = Color(0xFFF5B562)
    val WarnBg = Color(0xFF2A2416)
    val Bad = Color(0xFFF2857B)
    val Ok = Color(0xFF7FD3A0)

    // One color for each kind of rule. If your system color is close to one, that kind turns blue, so you can tell them apart.
    val Controlled get() = if (near(Accent, Bad)) SpareBlue else Accent
    val Essential get() = if (near(Accent, Ok)) SpareBlue else Ok
    val NotCounted get() = if (near(Accent, Teal)) SpareBlue else Teal
    private val Teal = Color(0xFF63CBDD)
    private val SpareBlue = Color(0xFF8EA2FF)

    private fun near(a: Color, b: Color): Boolean {
        val x = FloatArray(3).also { android.graphics.Color.colorToHSV(a.toArgb(), it) }
        val y = FloatArray(3).also { android.graphics.Color.colorToHSV(b.toArgb(), it) }
        val gap = abs(x[0] - y[0]).let { minOf(it, 360f - it) }
        return x[1] > 0.1f && gap < 35f
    }
}

private fun scheme() = darkColorScheme(
    primary = Palette.Accent,
    onPrimary = Palette.OnAccent,
    primaryContainer = Palette.AccentDark,
    onPrimaryContainer = Palette.Text,
    secondaryContainer = Palette.AccentDark,
    onSecondaryContainer = Palette.Text,
    background = Palette.Bg,
    onBackground = Palette.Text,
    surface = Palette.Bg,
    onSurface = Palette.Text,
    surfaceVariant = Palette.Surface2,
    onSurfaceVariant = Palette.Muted,
    surfaceContainer = Palette.Surface,
    surfaceContainerHigh = Palette.Surface2,
    surfaceContainerHighest = Palette.Surface2,
    surfaceContainerLow = Palette.Surface,
    outline = Palette.Line,
    outlineVariant = Palette.Line,
    error = Palette.Bad,
)

private val type = Typography(
    headlineLarge = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
)

@Composable
fun ControlMeTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme(), typography = type) {
    // Text outside a Surface uses this color. Without it, text falls back to black.
    CompositionLocalProvider(LocalContentColor provides Palette.Text, content = content)
}
