package app.controlme.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Colors from the mockups in docs/mockups. */
object Palette {
    val Bg = Color(0xFF0E1014)
    val Surface = Color(0xFF171A20)
    val Surface2 = Color(0xFF20242C)
    val Line = Color(0xFF2A2F38)
    val Text = Color(0xFFECEEF1)
    val Muted = Color(0xFF9BA1AA)
    val Dim = Color(0xFF5E646D)
    val Accent = Color(0xFF8EA2FF)
    val AccentDark = Color(0xFF2B3366)
    val OnAccent = Color(0xFF10142B)
    val Warn = Color(0xFFF5B562)
    val WarnBg = Color(0xFF2A2416)
    val Bad = Color(0xFFF2857B)
    val Ok = Color(0xFF7FD3A0)
    val Info = Color(0xFF63CBDD)
}

private val scheme = darkColorScheme(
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
fun ControlMeTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, typography = type) {
    // Text outside a Surface uses this color. Without it, text falls back to black.
    CompositionLocalProvider(LocalContentColor provides Palette.Text, content = content)
}
