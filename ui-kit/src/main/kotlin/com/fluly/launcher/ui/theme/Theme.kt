package com.fluly.launcher.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.fluly.launcher.ui.common.FlulyScreenShape
import com.fluly.launcher.ui.common.LocalFlulyScreenShapeOverride
import com.fluly.launcher.ui.style.FlulyOverlayHost

// Internal component render modes, not user-selectable launcher themes.
enum class UiStyle {
    APPLE_WATCH,
    MATERIAL_3,
    MIUIX
}

/** 全应用统一使用 MIUIX（HyperOS 视觉语言）；旧持久化值也迁移到 MIUIX。 */
val DEFAULT_UI_STYLE: UiStyle = UiStyle.MIUIX

@Suppress("UNUSED_PARAMETER")
fun uiStyleFromPreference(raw: String?): UiStyle = DEFAULT_UI_STYLE

/** 由风格令牌派生 Material 颜色方案，让原生 Material 组件也跟随当前风格。 */
internal fun flulyColorScheme(style: LauncherStyle, dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = style.accentColor,
        onPrimary = Color.White,
        secondary = style.accentColor,
        onSecondary = Color.White,
        tertiary = style.accentColor,
        background = style.screenBackground,
        onBackground = style.titleColor,
        surface = style.screenBackground,
        onSurface = style.titleColor,
        surfaceVariant = style.cardColor,
        onSurfaceVariant = style.secondaryTextColor,
        outline = style.outlineColor,
        outlineVariant = style.outlineColor,
        secondaryContainer = style.selectedCardColor,
        onSecondaryContainer = style.titleColor,
        surfaceContainer = style.cardColor,
        surfaceContainerLow = style.cardColor,
        surfaceContainerHigh = style.pressedCardColor,
        surfaceContainerHighest = style.pressedCardColor,
    )
}

/** Keeps raw Material text inputs visually aligned with Fluly's larger row corners. */
internal fun flulyMaterialShapes(style: LauncherStyle): Shapes {
    val rowShape = style.rowShape as CornerBasedShape
    val cardShape = style.cardShape as CornerBasedShape
    val panelShape = style.panelShape as CornerBasedShape
    return Shapes(
        extraSmall = rowShape,
        small = rowShape,
        medium = cardShape,
        large = panelShape,
        extraLarge = panelShape,
    )
}

// 主题模式
enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT
}

val LocalGlobalUiScale = compositionLocalOf { 1f }

@Composable
fun WatchLauncherTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    uiStyle: UiStyle = DEFAULT_UI_STYLE,
    screenShape: FlulyScreenShape = FlulyScreenShape.AUTO,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    WatchColors.setDarkMode(isDark)
    val seedColor = FlulyThemeSeed.color
    val style = remember(isDark, uiStyle, seedColor) { launcherStyleFor(uiStyle, isDark, seedColor) }
    val shapes = remember(style) { flulyMaterialShapes(style) }
    MaterialTheme(
        colorScheme = remember(style, isDark) { flulyColorScheme(style, isDark) },
        shapes = shapes,
    ) {
        CompositionLocalProvider(LocalFlulyScreenShapeOverride provides screenShape) {
            ProvideLauncherStyle(
                style = style,
                content = { FlulyOverlayHost(content = content) },
            )
        }
    }
}

@Composable
fun ProvideGlobalUiScale(    scalePercent: Int,
    content: @Composable () -> Unit
) {
    val baseDensity = LocalDensity.current
    val scale = scalePercent.coerceIn(50, 150) / 100f
    val scaledDensity = remember(baseDensity, scale) {
        Density(
            density = baseDensity.density * scale,
            fontScale = baseDensity.fontScale
        )
    }
    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalGlobalUiScale provides scale,
        content = content
    )
}

/**
 * 在 [androidx.compose.ui.window.Dialog] 内重新挂上全局 UI 缩放。
 *
 * Dialog 是**独立 Window**，Compose 在它的根节点按该 Window 自己的
 * DisplayMetrics 重新提供 [LocalDensity]，外层 [ProvideGlobalUiScale] 那份
 * 已缩放的 density 到不了弹窗里 —— 所以弹窗一直按系统原始 density 排版，
 * 设置里的「全局 UI 大小」对它毫无作用（老师实机反馈）。
 *
 * [LocalGlobalUiScale] 走的是普通 CompositionLocal，**能**穿过 Dialog 边界，
 * 所以这里直接读它拿到当前倍率，不需要调用方再传一次百分比。
 */
@Composable
fun ProvideDialogUiScale(
    scaleOverride: Float? = null,
    content: @Composable () -> Unit
) {
    val scale = scaleOverride ?: LocalGlobalUiScale.current
    val dialogDensity = LocalDensity.current
    val scaledDensity = remember(dialogDensity, scale) {
        Density(
            density = dialogDensity.density * scale,
            fontScale = dialogDensity.fontScale
        )
    }
    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        content = content
    )
}
