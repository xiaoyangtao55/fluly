package com.fluly.launcher.ui.style

import androidx.compose.runtime.Composable
import androidx.compose.foundation.Canvas
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.fluly.launcher.ui.style.miuix.MiuixStyleLoadingIndicator
import com.fluly.launcher.ui.style.miuix.MiuixStyleRefreshIndicator
import com.fluly.launcher.ui.theme.LauncherTheme
import com.fluly.launcher.ui.theme.UiStyle

/** The business surface that owns a loading indicator. */
enum class FlulyLoadingIndicatorUsage {
    DEFAULT,
    WATCH_FACE_LOADING,
    WATCH_STORE,
}

// MIUIX uses the official InfiniteProgressIndicator, whose size is already
// the visual diameter and does not need a compensating scale factor.
internal const val FLULY_MIUIX_LOADING_VISUAL_SCALE = 1.0f
internal const val FLULY_MIUIX_STORE_LOADING_VISUAL_SCALE = 1.0f
internal const val FLULY_MIUIX_WATCH_FACE_LOADING_VISUAL_SCALE = 1.0f

@Suppress("UNUSED_PARAMETER")
internal fun flulyLoadingIndicatorVisualSize(
    size: Dp,
    uiStyle: UiStyle,
    usage: FlulyLoadingIndicatorUsage = FlulyLoadingIndicatorUsage.DEFAULT,
): Dp = size

/**
 * 加载指示器的风格分发。
 *
 * ## 为什么要拆
 *
 * Each style owns its loading component so a Miuix indicator is not replaced
 * by a hand-drawn fallback or by another style's component.
 *
 * 当前只保留 MIUIX 档：使用 miuix 库的真组件。
 *
 * @param size 名义边长。三套官方组件的固有留白不同，由这里换算成各自的视觉边长。
 */
@Composable
fun FlulyLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    uiStyle: UiStyle = LauncherTheme.style.uiStyle,
    usage: FlulyLoadingIndicatorUsage = FlulyLoadingIndicatorUsage.DEFAULT,
) {
    val visualSize = flulyLoadingIndicatorVisualSize(size, uiStyle, usage)
    // 加载是中性状态，不使用可操作项的强调色；统一走主题的官方次要灰。
    val color = LauncherTheme.style.secondaryTextColor
    MiuixStyleLoadingIndicator(modifier, visualSize, color)
}

/**
 * Determinate progress with the same style boundary as the indeterminate
 * loading indicator. This keeps editor conversion progress from leaking a
 * raw Material component into MIUIX and Apple surfaces.
 */
@Composable
fun FlulyDeterminateProgressIndicator(
    progress: Float,
    modifier: Modifier = Modifier,
    uiStyle: UiStyle = LauncherTheme.style.uiStyle,
    usage: FlulyLoadingIndicatorUsage = FlulyLoadingIndicatorUsage.DEFAULT,
) {
    val style = LauncherTheme.style
    val safeProgress = progress.takeIf(Float::isFinite)?.coerceIn(0f, 1f) ?: 0f
    val height = style.progressBarHeight
    val track = style.secondaryTextColor.copy(alpha = style.progressTrackAlpha)
    val fill = if (style.progressFillUsesAccent) style.accentColor else style.secondaryTextColor
    Canvas(modifier = modifier) {
        drawFlulyProgressTrack(track, fill, safeProgress, height.toPx())
    }
}

private fun DrawScope.drawFlulyProgressTrack(
    track: Color,
    fill: Color,
    progress: Float,
    heightPx: Float,
) {
    val barHeight = heightPx.coerceAtMost(size.height).coerceAtLeast(1f)
    val top = (size.height - barHeight) / 2f
    val radius = barHeight / 2f
    val barSize = Size(size.width, barHeight)
    drawRoundRect(track, Offset(0f, top), barSize, CornerRadius(radius, radius))
    if (progress > 0f) {
        val width = (size.width * progress).coerceAtLeast(barHeight)
            .coerceAtMost(size.width)
        drawRoundRect(fill, Offset(0f, top), Size(width, barHeight), CornerRadius(radius, radius))
    }
}

/**
 * 下拉刷新指示器的风格分发。
 *
 * **手势与位移账本不在这里**：`FlulyPullToRefreshState` 已经把「拉了多远、够不够触发、
 * 松手回弹」算完了，分工本来就正确，A4 只换外观。所以这里只吃两个读数 ——
 * 进度与是否正在刷新。
 *
 * @param progress 0..1 的下拉进度（`FlulyPullToRefreshState.progress`）。
 * @param refreshing 是否正在刷新。
 */
@Composable
fun FlulyRefreshIndicator(
    progress: Float,
    refreshing: Boolean,
    modifier: Modifier = Modifier,
    uiStyle: UiStyle = LauncherTheme.style.uiStyle,
) {
    MiuixStyleRefreshIndicator(progress, refreshing, modifier)
}
