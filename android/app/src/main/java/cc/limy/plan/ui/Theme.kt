package cc.limy.plan.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import cc.limy.plan.data.COLOR_THEMES
import cc.limy.plan.data.ColorTheme
import cc.limy.plan.data.ThemeMode

fun colorFromHex(hex: String): Color = runCatching {
    Color(android.graphics.Color.parseColor(hex))
}.getOrDefault(Color(0xFF94A3B8))

fun ColorThemeOption(id: String): ColorTheme = COLOR_THEMES.firstOrNull { it.id == id } ?: COLOR_THEMES.first()

private val LightBg = Color(0xFFF2F4F9)
private val LightSurface = Color(0xFFFFFFFF)
private val LightSurfaceVariant = Color(0xFFEEF1F7)
private val LightInk = Color(0xFF1B2130)
private val LightMuted = Color(0xFF5D6678)
private val LightBorder = Color(0xFFE2E7F0)

private val DarkBg = Color(0xFF0B0D12)
private val DarkSurface = Color(0xFF161A23)
private val DarkSurfaceVariant = Color(0xFF1C212C)
private val DarkInk = Color(0xFFE9ECF4)
private val DarkMuted = Color(0xFFA3ABBD)
private val DarkBorder = Color(0xFF2A3140)

@Composable
fun ShiguangTheme(
    themeMode: ThemeMode,
    colorTheme: ColorTheme,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val primary = Color(if (dark) colorTheme.accentDark else colorTheme.accent)
    val secondary = Color(if (dark) colorTheme.accent2Dark else colorTheme.accent2)
    val accentText = Color(if (dark) colorTheme.accentTextDark else colorTheme.accentTextLight)

    val scheme = if (dark) {
        darkColorScheme(
            primary = primary,
            onPrimary = Color(0xFF2A1608),
            primaryContainer = primary.copy(alpha = 0.18f),
            onPrimaryContainer = accentText,
            secondary = secondary,
            onSecondary = Color(0xFF2A1608),
            background = DarkBg,
            onBackground = DarkInk,
            surface = DarkSurface,
            onSurface = DarkInk,
            surfaceVariant = DarkSurfaceVariant,
            onSurfaceVariant = DarkMuted,
            outline = DarkBorder,
            outlineVariant = DarkBorder,
            error = Color(0xFFF87171),
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = primary.copy(alpha = 0.12f),
            onPrimaryContainer = accentText,
            secondary = secondary,
            onSecondary = Color.White,
            background = LightBg,
            onBackground = LightInk,
            surface = LightSurface,
            onSurface = LightInk,
            surfaceVariant = LightSurfaceVariant,
            onSurfaceVariant = LightMuted,
            outline = LightBorder,
            outlineVariant = LightBorder,
            error = Color(0xFFDC2626),
        )
    }

    val typography = Typography(
        headlineLarge = Typography().headlineLarge.copy(fontWeight = FontWeight.Bold),
        headlineMedium = Typography().headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = Typography().headlineSmall.copy(fontWeight = FontWeight.Bold),
        titleLarge = Typography().titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = Typography().titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = Typography().titleSmall.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = Typography().bodyLarge.copy(fontSize = 15.sp, lineHeight = 23.sp),
        bodyMedium = Typography().bodyMedium.copy(fontSize = 14.sp, lineHeight = 21.sp),
        bodySmall = Typography().bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
        labelLarge = Typography().labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )

    val shapes = Shapes(
        extraSmall = RoundedCornerShape(10.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(20.dp),
        extraLarge = RoundedCornerShape(26.dp),
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes, content = content)
}
