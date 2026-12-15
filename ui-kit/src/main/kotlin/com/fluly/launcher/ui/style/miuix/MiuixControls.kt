package com.fluly.launcher.ui.style.miuix

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fluly.launcher.ui.theme.LauncherTheme
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults

/**
 * MIUIX（HyperOS）档滑竿：用 miuix 库的真组件，HyperOS 的动效曲线、拖动手势、
 * 无障碍语义与库自带触觉全部白拿；触觉不再叠一层 [FlulyHaptics]，避免一次操作震两下。
 */
/** HyperOS 的滑块是 24dp 高的粗胶囊、无可见拇指：填充即值。 */
private val MIUIX_TRACK_HEIGHT: Dp = 24.dp

@Composable
internal fun MiuixStyleSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val style = LauncherTheme.style
    Slider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        // 库这个参数是非空 `() -> Unit`，没有回调时给个空实现。
        onValueChangeFinished = { onValueChangeFinished?.invoke() },
        height = MIUIX_TRACK_HEIGHT,
        colors = SliderDefaults.sliderColors(
            foregroundColor = style.accentColor,
            backgroundColor = style.pressedCardColor,
        ),
        // 有刻度逐格给、无刻度只在端点给 —— 库自己的预设，不用我们再算。
        hapticEffect = if (steps > 0) {
            SliderDefaults.SliderHapticEffect.Step
        } else {
            SliderDefaults.SliderHapticEffect.Edge
        },
    )
}
