package com.fluly.launcher.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.score.Score

/**
 * MIUIX（HyperOS 视觉语言）基础色板。
 *
 * 这里是**原始色**，不直接给页面用；页面一律读 [MiuixColors] 里的语义角色，
 * 由 [miuixColors] 按深浅色把语义角色映射到这里的色板。
 */
object MiuixPalette {
    // 品牌蓝（HyperOS 强调色）
    val Blue50 = Color(0xFFEAF2FF)
    val Blue100 = Color(0xFFD9E8FF)
    val Blue200 = Color(0xFFB3D1FF)
    val Blue300 = Color(0xFF8CBAFF)
    val Blue400 = Color(0xFF66A3FF)
    val Blue500 = Color(0xFF3482FF)
    val Blue600 = Color(0xFF1F6FE5)
    val Blue700 = Color(0xFF1657B8)
    val Blue800 = Color(0xFF103F86)
    val Blue900 = Color(0xFF0A2957)

    // 中性色阶
    val White = Color(0xFFFFFFFF)
    val Neutral50 = Color(0xFFF7F7F7)
    val Neutral75 = Color(0xFFECECEC)
    val Neutral100 = Color(0xFFEDEDED)
    val Neutral200 = Color(0xFFE5E5E5)
    val Neutral300 = Color(0xFFD9D9D9)
    val Neutral400 = Color(0xFFA6A6A6)
    val Neutral500 = Color(0xFF808080)
    val Neutral600 = Color(0xFF4D4D4D)
    val Neutral700 = Color(0xFF333333)
    val Neutral800 = Color(0xFF2C2C2C)
    val Neutral900 = Color(0xFF1F1F1F)
    val Neutral950 = Color(0xFF121212)
    val Black = Color(0xFF000000)

    // 语义色
    val Success = Color(0xFF34C759)
    val Warning = Color(0xFFFF9500)
    val Error = Color(0xFFFF3B30)
    val Info = Color(0xFF3482FF)
    val Purple = Color(0xFFAF52DE)
    val Yellow = Color(0xFFFFCC00)
    val Cyan = Color(0xFF32ADE6)
}

/**
 * MIUIX 语义颜色令牌。
 *
 * 这一层回答「这个颜色是干什么用的」，而不是「它长什么样」：
 * 背景 / 卡片 / 按压态 / 选中态 / 文字层级 / 分隔线 / 强调色 / 状态遮罩 /
 * 应用列表配色 / 语义色。取值保持与上游 `miuixLauncherStyle` 一致：
 * 浅色底 `#F7F7F7`、深色底纯黑；卡片白 / `#1F1F1F`；主文字 90%、次要文字 50%；
 * 强调色与语义色同源，只由 [miuixColors] 组装。
 */
@Immutable
data class MiuixColors(
    val isDark: Boolean,
    val accent: Color,
    val onAccent: Color,
    val background: Color,
    val surface: Color,
    val surfacePressed: Color,
    val surfaceChip: Color,
    val surfaceSelected: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    /** 第三级/禁用辅助文字（比次要文字更淡）。 */
    val textTertiary: Color,
    val divider: Color,
    /** 弹窗/浮层背后的压暗遮罩色。 */
    val scrim: Color,
    val appListFade: Color,
    val appListPressedOverlay: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val info: Color,
)

private const val TEXT_PRIMARY_ALPHA = 0.90f
private const val TEXT_SECONDARY_ALPHA = 0.50f
private const val TEXT_TERTIARY_ALPHA = 0.38f
private const val SELECTED_DARK_ALPHA = 0.20f
private const val SELECTED_LIGHT_ALPHA = 0.10f
private const val APP_LIST_FADE_DARK_ALPHA = 0.86f
private const val APP_LIST_FADE_LIGHT_ALPHA = 0.92f
private const val SCRIM_DARK_ALPHA = 0.18f
private const val SCRIM_LIGHT_ALPHA = 0.04f

/**
 * 生成 MIUIX 语义颜色令牌。默认使用 HyperOS 品牌蓝 [MiuixPalette.Blue500]，
 * 也可以传入其它强调色（例如跟随表盘主色时），选中态与 [onAccent] 会一起派生。
 */
fun miuixColors(
    darkMode: Boolean,
    accent: Color = MiuixPalette.Blue500,
): MiuixColors {
    val textBase = if (darkMode) MiuixPalette.White else MiuixPalette.Black
    val background = if (darkMode) MiuixPalette.Black else MiuixPalette.Neutral50
    return MiuixColors(
        isDark = darkMode,
        accent = accent,
        onAccent = MiuixPalette.White,
        background = background,
        surface = if (darkMode) MiuixPalette.Neutral900 else MiuixPalette.White,
        // 按下态只比卡片深/浅一档，HyperOS 的按压反馈很克制。
        surfacePressed = if (darkMode) MiuixPalette.Neutral800 else MiuixPalette.Neutral100,
        surfaceChip = if (darkMode) MiuixPalette.Neutral800 else MiuixPalette.Neutral75,
        surfaceSelected = accent.copy(alpha = if (darkMode) SELECTED_DARK_ALPHA else SELECTED_LIGHT_ALPHA),
        textPrimary = textBase.copy(alpha = TEXT_PRIMARY_ALPHA),
        textSecondary = textBase.copy(alpha = TEXT_SECONDARY_ALPHA),
        textTertiary = textBase.copy(alpha = TEXT_TERTIARY_ALPHA),
        divider = if (darkMode) Color(0x14FFFFFF) else Color(0x0F000000),
        scrim = Color.Black.copy(alpha = if (darkMode) SCRIM_DARK_ALPHA else SCRIM_LIGHT_ALPHA),
        appListFade = background.copy(alpha = if (darkMode) APP_LIST_FADE_DARK_ALPHA else APP_LIST_FADE_LIGHT_ALPHA),
        appListPressedOverlay = if (darkMode) Color(0x14FFFFFF) else Color(0x0D000000),
        success = MiuixPalette.Success,
        warning = MiuixPalette.Warning,
        error = MiuixPalette.Error,
        info = MiuixPalette.Info,
    )
}


/** 取色时最多量化的颜色数，与 NeriPlayer 的封面取色保持一致。 */
private const val MIUIX_SEED_MAX_COLORS = 128

/**
 * 从一张位图的像素里挑主色，作为 MIUIX 取色的种子。
 *
 * 与 NeriPlayer 的封面取色同一套算法：先用 Celebi 量化，再按色相面积占比与
 * 饱和度打分，而不是 `Palette.Vibrant`（一小块高饱和点缀会压过大面积主体色）。
 * 占比不足 1% 的颜色会被过滤；黑白灰图片没有可信色相时返回 null。
 */
fun extractMiuixSeedColor(pixels: IntArray): Color? {
    if (pixels.isEmpty()) return null
    val quantized = QuantizerCelebi.quantize(pixels, MIUIX_SEED_MAX_COLORS)
    val selected = Score.score(quantized, 1, null, true).firstOrNull() ?: return null
    return Color(selected)
}

private const val SEED_BRAND_HUE = 218f
private const val SEED_DARK_LIGHTNESS = 0.28f
private const val SEED_DARK_FLOOR = 0.06f
private const val SEED_GREY_CHROMA = 0.12f

/**
 * 近黑或灰的种子没有可信色相，直接拿它生成调色板会得到发灰发紫的强调色。
 * 按「有多暗 / 有多灰」的比例把种子往 HyperOS 蓝（色相 218°）拽，彩色种子原样保留。
 *
 * 逻辑移植自 NeriPlayer 的 `biasCoverSeedTowardBlue`。
 */
fun biasMiuixSeedTowardBrandHue(seed: Color): Color {
    val opaque = seed.copy(alpha = 1f)
    val r = opaque.red
    val g = opaque.green
    val b = opaque.blue
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val chroma = max - min
    val lightness = (max + min) / 2f
    val hue = when {
        chroma == 0f -> SEED_BRAND_HUE
        max == r -> 60f * (((g - b) / chroma) % 6f)
        max == g -> 60f * ((b - r) / chroma + 2f)
        else -> 60f * ((r - g) / chroma + 4f)
    }.let { (it + 360f) % 360f }
    val saturation = if (chroma == 0f) 0f else chroma / (1f - kotlin.math.abs(2f * lightness - 1f))
    val darkWeight = ((SEED_DARK_LIGHTNESS - lightness) /
        (SEED_DARK_LIGHTNESS - SEED_DARK_FLOOR)).coerceIn(0f, 1f)
    val greyWeight = ((SEED_GREY_CHROMA - chroma) / SEED_GREY_CHROMA).coerceIn(0f, 1f)
    val weight = maxOf(darkWeight, greyWeight)
    if (weight <= 0f) return opaque
    val hueDelta = ((SEED_BRAND_HUE - hue) % 360f + 540f) % 360f - 180f
    val biased = Color.hsl(
        hue = (hue + hueDelta * weight + 360f) % 360f,
        saturation = (saturation + (0.62f - saturation) * weight).coerceIn(0f, 1f),
        lightness = (lightness + (0.52f - lightness) * weight).coerceIn(0f, 1f),
    )
    return biased.copy(alpha = 1f)
}

private const val NEUTRAL_TINT_DARK = 0.016f
private const val NEUTRAL_TINT_LIGHT = 0.010f

/**
 * 由种子色生成 MIUIX 语义颜色。
 *
 * 参考 NeriPlayer 的动态取色流程：
 * 1. [biasMiuixSeedTowardBrandHue] 先把灰 / 暗种子往 HyperOS 蓝校正；
 * 2. 用 material-color-utilities 的 TonalSpot 方案按深浅色取 `primary/onPrimary`；
 * 3. 中性面保留 MIUIX 的黑 / 白 / `#1F1F1F` 身份，只掺入极少量种子色
 *    （同 NeriPlayer 的 neutral surfaces：浅 1%、深 1.6%），避免变成彩色卡片。
 */
fun miuixColorsFromSeed(darkMode: Boolean, seed: Color): MiuixColors {
    val base = miuixColors(darkMode)
    val effectiveSeed = biasMiuixSeedTowardBrandHue(seed)
    val scheme = SchemeTonalSpot(Hct.fromInt(effectiveSeed.toArgb()), darkMode, 0.0)
    val accent = Color(scheme.primary)
    val onAccent = Color(scheme.onPrimary)
    val tintAmount = if (darkMode) NEUTRAL_TINT_DARK else NEUTRAL_TINT_LIGHT
    fun neutral(color: Color): Color = lerp(color, accent, tintAmount)
    val background = neutral(base.background)
    return base.copy(
        accent = accent,
        onAccent = onAccent,
        background = background,
        surface = neutral(base.surface),
        surfacePressed = neutral(base.surfacePressed),
        surfaceChip = neutral(base.surfaceChip),
        surfaceSelected = accent.copy(alpha = if (darkMode) SELECTED_DARK_ALPHA else SELECTED_LIGHT_ALPHA),
        appListFade = background.copy(
            alpha = if (darkMode) APP_LIST_FADE_DARK_ALPHA else APP_LIST_FADE_LIGHT_ALPHA,
        ),
        info = accent,
    )
}

/**
 * 当前表盘主色，作为全应用 MIUIX 取色的种子。
 *
 * 由 HOME 在每个表盘切换 / 表盘选项变化时写入（见 `LauncherActivity`），
 * 其它页面通过 [WatchLauncherTheme] / [SettingsMaterialTheme] 自动跟随。
 * `null` 或透明值表示还没有可用种子，此时主题回落到默认 HyperOS 品牌蓝。
 */
object FlulyThemeSeed {
    var color: Color? by mutableStateOf(null)
        private set

    fun update(color: Color?) {
        this.color = color?.takeIf { it.alpha > 0.01f }?.copy(alpha = 1f)
    }

    fun reset() {
        color = null
    }
}
