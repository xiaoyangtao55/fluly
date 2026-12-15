package com.fluly.launcher.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class MiuixColorSystemTest {
    @Test
    fun `dark roles match hyperOS values`() {
        val colors = miuixColors(darkMode = true)
        assertEquals(MiuixPalette.Blue500, colors.accent)
        assertEquals(MiuixPalette.White, colors.onAccent)
        assertEquals(Color(0xFF000000), colors.background)
        assertEquals(Color(0xFF1F1F1F), colors.surface)
        assertEquals(Color(0xFF2C2C2C), colors.surfacePressed)
        assertEquals(Color(0xFF2C2C2C), colors.surfaceChip)
        assertEquals(Color(0xE6FFFFFF), colors.textPrimary)
        assertEquals(Color(0x80FFFFFF), colors.textSecondary)
        assertEquals(Color(0x14FFFFFF), colors.divider)
        assertEquals(Color.Black.copy(alpha = 0.18f), colors.scrim)
        assertEquals(Color.Black.copy(alpha = 0.86f), colors.appListFade)
        assertEquals(Color(0x14FFFFFF), colors.appListPressedOverlay)
        assertEquals(MiuixPalette.Blue500.copy(alpha = 0.20f), colors.surfaceSelected)
    }

    @Test
    fun `light roles match hyperOS values`() {
        val colors = miuixColors(darkMode = false)
        assertEquals(Color(0xFFF7F7F7), colors.background)
        assertEquals(Color.White, colors.surface)
        assertEquals(Color(0xFFEDEDED), colors.surfacePressed)
        assertEquals(Color(0xFFECECEC), colors.surfaceChip)
        assertEquals(Color(0xE6000000), colors.textPrimary)
        assertEquals(Color(0x80000000), colors.textSecondary)
        assertEquals(Color(0x0F000000), colors.divider)
        assertEquals(Color.Black.copy(alpha = 0.04f), colors.scrim)
        assertEquals(Color(0xFFF7F7F7).copy(alpha = 0.92f), colors.appListFade)
        assertEquals(Color(0x0D000000), colors.appListPressedOverlay)
        assertEquals(MiuixPalette.Blue500.copy(alpha = 0.10f), colors.surfaceSelected)
        assertEquals(MiuixPalette.Success, colors.success)
        assertEquals(MiuixPalette.Warning, colors.warning)
        assertEquals(MiuixPalette.Error, colors.error)
    }

    @Test
    fun `custom accent propagates through style roles`() {
        val custom = Color(0xFFFF8800)
        val colors = miuixColors(darkMode = true, accent = custom)
        assertEquals(custom, colors.accent)
        assertEquals(custom.copy(alpha = 0.20f), colors.surfaceSelected)

        val style = miuixLauncherStyle(darkMode = true, accent = custom)
        assertEquals(custom, style.accentColor)
        assertEquals(custom, style.positiveColor)
        assertEquals(custom.copy(alpha = 0.20f), style.selectedCardColor)
        // 未传强调色时继续走 HyperOS 品牌蓝。
        assertEquals(MiuixPalette.Blue500, miuixLauncherStyle(true).accentColor)
    }
}

class MiuixSeedColorTest {
    @Test
    fun `colorful seeds keep their own hue`() {
        val seed = Color(0xFFFF3300)
        assertEquals(seed, biasMiuixSeedTowardBrandHue(seed))
    }

    @Test
    fun `grey seeds are steered toward hyperOS blue`() {
        val biased = biasMiuixSeedTowardBrandHue(Color(0xFF808080))
        org.junit.Assert.assertTrue("蓝色通道应盖过红色", biased.blue > biased.red)
        org.junit.Assert.assertTrue(biased.green > biased.red)
        // 蓝 218° 在红绿之间偏绿一侧，绿色通道不应大于蓝色。
        org.junit.Assert.assertTrue(biased.blue >= biased.green)
    }

    @Test
    fun `seed extraction skips empty pixels and picks the dominant color`() {
        org.junit.Assert.assertNull(extractMiuixSeedColor(IntArray(0)))
        val red = 0xFFE53935.toInt()
        val green = 0xFF43A047.toInt()
        val pixels = IntArray(200) { if (it < 190) red else green }
        val picked = extractMiuixSeedColor(pixels)
        org.junit.Assert.assertNotNull(picked)
        org.junit.Assert.assertTrue(picked!!.red > picked.green)
    }

    @Test
    fun `generated colors derive accent from seed while keeping neutral surfaces`() {
        val seed = Color(0xFF00AA55)
        val dark = miuixColorsFromSeed(darkMode = true, seed = seed)
        val light = miuixColorsFromSeed(darkMode = false, seed = seed)
        val baseDark = miuixColors(darkMode = true)
        val baseLight = miuixColors(darkMode = false)

        org.junit.Assert.assertNotEquals(MiuixPalette.Blue500, dark.accent)
        org.junit.Assert.assertNotEquals(dark.accent, light.accent)
        org.junit.Assert.assertNotEquals(Color.White, dark.onAccent)
                .let { /* onAccent 可能是白或黑，仅确保已由方案给出 */ }
        org.junit.Assert.assertTrue(dark.accent.alpha == 1f)
        // 中性面只掺入极少量种子色，仍保持 MIUIX 的深色纯黑 / 浅色灰白观感。
        org.junit.Assert.assertTrue(kotlin.math.abs(dark.background.red - baseDark.background.red) < 0.05f)
        org.junit.Assert.assertTrue(kotlin.math.abs(dark.surface.red - baseDark.surface.red) < 0.05f)
        org.junit.Assert.assertTrue(kotlin.math.abs(light.background.red - baseLight.background.red) < 0.05f)
        org.junit.Assert.assertTrue(kotlin.math.abs(light.surface.red - baseLight.surface.red) < 0.05f)
        org.junit.Assert.assertEquals(dark.accent.copy(alpha = 0.20f), dark.surfaceSelected)
        org.junit.Assert.assertEquals(light.accent.copy(alpha = 0.10f), light.surfaceSelected)
        org.junit.Assert.assertEquals(dark.accent, dark.info)

        val style = miuixLauncherStyleFromSeed(darkMode = true, seed = seed)
        org.junit.Assert.assertEquals(dark.accent, style.accentColor)
        org.junit.Assert.assertEquals(dark.accent, style.positiveColor)
        org.junit.Assert.assertEquals(dark.surface, style.cardColor)
        org.junit.Assert.assertEquals(dark.background, style.screenBackground)
        org.junit.Assert.assertEquals(22.dp, style.capsuleMaxRadius)
    }

    @Test
    fun `black seeds fall back to a blue-leaning accent`() {
        val colors = miuixColorsFromSeed(darkMode = true, seed = Color.Black)
        org.junit.Assert.assertTrue(colors.accent.blue >= colors.accent.red)
        org.junit.Assert.assertTrue(colors.accent.blue >= colors.accent.green)
    }
}
