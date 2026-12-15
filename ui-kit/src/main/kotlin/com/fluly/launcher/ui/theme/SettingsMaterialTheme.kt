package com.fluly.launcher.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import com.fluly.launcher.ui.common.FlulyScreenShape
import com.fluly.launcher.ui.common.LocalFlulyScreenShapeOverride
import com.fluly.launcher.ui.style.FlulyOverlayHost

/**
 * 设置页跟随全应用统一的 MIUIX 风格，不再使用独立的 Material You 动态取色。
 * Material 颜色方案由 MIUIX 令牌派生，原生 Material 控件也不会脱离主题。
 */
@Composable
fun SettingsMaterialTheme(
    themeMode: ThemeMode,
    screenShape: FlulyScreenShape,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val seedColor = FlulyThemeSeed.color
    val style = remember(dark, seedColor) { launcherStyleFor(UiStyle.MIUIX, dark, seedColor) }
    MaterialTheme(
        colorScheme = remember(style, dark) { flulyColorScheme(style, dark) },
        typography = Typography(),
        shapes = remember(style) { flulyMaterialShapes(style) },
    ) {
        CompositionLocalProvider(LocalFlulyScreenShapeOverride provides screenShape) {
            ProvideLauncherStyle(style) {
                FlulyOverlayHost(content = content)
            }
        }
    }
}
