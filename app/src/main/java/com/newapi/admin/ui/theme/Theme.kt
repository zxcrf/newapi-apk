package com.newapi.admin.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = Color(0xFF1D4ED8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBE4FF),
    onPrimaryContainer = Color(0xFF001A43),
    secondary = Color(0xFF0F766E),
    secondaryContainer = Color(0xFFCCF3EE),
    tertiary = Color(0xFF7C3AED),
    background = Color(0xFFF8F9FC),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE6E9F2),
    error = Color(0xFFB3261E),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9DB6FF),
    onPrimary = Color(0xFF00296B),
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Color(0xFFDBE4FF),
    secondary = Color(0xFF6EE7DC),
    secondaryContainer = Color(0xFF115E59),
    tertiary = Color(0xFFC4B5FD),
    background = Color(0xFF101418),
    surface = Color(0xFF161B22),
    surfaceVariant = Color(0xFF2A303A),
    error = Color(0xFFF2B8B5),
)

/** Semantic colours used by status chips (kept outside the scheme so they are stable in both themes). */
object StatusColors {
    val ok = Color(0xFF16A34A)
    val okContainer = Color(0x2216A34A)
    val warn = Color(0xFFD97706)
    val warnContainer = Color(0x22D97706)
    val bad = Color(0xFFDC2626)
    val badContainer = Color(0x22DC2626)
    val info = Color(0xFF2563EB)
    val infoContainer = Color(0x222563EB)
    val neutral = Color(0xFF6B7280)
    val neutralContainer = Color(0x226B7280)
}

@Composable
fun NewApiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
