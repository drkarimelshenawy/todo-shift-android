package com.exmore.app.v11.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.exmore.app.v11.V11AppTheme
import com.exmore.app.v11.V11Experience
import com.exmore.app.v11.V11PremiumBrightness

@Composable
fun V11AppThemeProvider(
    theme: V11AppTheme,
    experience: V11Experience = V11Experience.PREMIUM,
    premiumBrightness: V11PremiumBrightness = V11PremiumBrightness.SYSTEM,
    applySystemBars: Boolean = true,
    content: @Composable () -> Unit,
) {
    val p = LocalNeoAppearance.current
    val systemDark = isSystemInDarkTheme()
    val colors = androidx.compose.runtime.remember(p, systemDark) { neoColorScheme(p, systemDark) }
    val activity = LocalActivity.current
    if (applySystemBars && !LocalExMoreOpeningActive.current) DisposableEffect(activity, colors.primaryContainer, colors.surface) {
        val window = activity?.window
        val legacyBars = window != null && android.os.Build.VERSION.SDK_INT < 35
        val oldStatusColor = window?.statusBarColor
        val oldNavColor = window?.navigationBarColor
        if (legacyBars) {
            window?.statusBarColor = colors.primaryContainer.toArgb()
            window?.navigationBarColor = colors.surface.toArgb()
        }
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, it.decorView) }
        val oldStatus = controller?.isAppearanceLightStatusBars
        val oldNavigation = controller?.isAppearanceLightNavigationBars
        // The compact header draws primaryContainer behind the status bar.
        controller?.isAppearanceLightStatusBars = colors.primaryContainer.luminance() > .17913f
        controller?.isAppearanceLightNavigationBars = colors.surface.luminance() > .5f
        onDispose {
            if (legacyBars && oldStatusColor != null && oldNavColor != null) {
                window?.statusBarColor = oldStatusColor
                window?.navigationBarColor = oldNavColor
            }
            if (oldStatus != null) controller?.isAppearanceLightStatusBars = oldStatus
            if (oldNavigation != null) controller?.isAppearanceLightNavigationBars = oldNavigation
        }
    }
    MaterialTheme(
        colorScheme = colors,
        typography = neoTypography(p),
        shapes =
            androidx.compose.material3.Shapes(
                small =
                    androidx.compose.foundation.shape.RoundedCornerShape(
                        (p.cornerRadius / 2).dp
                    ),
                medium =
                    androidx.compose.foundation.shape.RoundedCornerShape(p.cornerRadius.dp),
                large = androidx.compose.foundation.shape.RoundedCornerShape(p.cornerRadius.dp),
                extraLarge =
                    androidx.compose.foundation.shape.RoundedCornerShape(
                        (p.cornerRadius + 4).dp
                    ),
            ),
        content = {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides colors.onSurface
            ) {
                content()
            }
        },
    )
}
