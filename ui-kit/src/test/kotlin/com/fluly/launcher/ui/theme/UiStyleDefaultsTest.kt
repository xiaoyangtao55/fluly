package com.fluly.launcher.ui.theme

import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UiStyleDefaultsTest {
    @Test
    fun `all saved launcher styles migrate to miuix`() {
        assertEquals(UiStyle.MIUIX, DEFAULT_UI_STYLE)
        listOf(null, "not-a-style", "APPLE_WATCH", "MATERIAL_3", "MIUIX").forEach { saved ->
            assertEquals(UiStyle.MIUIX, uiStyleFromPreference(saved))
        }
    }

    @Test
    fun `watchOS capsule geometry remains unchanged across light and dark`() {
        val dark = appleWatchLauncherStyle(true).capsuleMaxRadius!!
        assertTrue(dark > 28.dp)
        assertEquals(dark, appleWatchLauncherStyle(false).capsuleMaxRadius)
    }

    @Test
    fun `miuix tokens keep hyperOS colors shapes and motion`() {
        val dark = miuixLauncherStyle(true)
        val light = miuixLauncherStyle(false)
        assertEquals(UiStyle.MIUIX, dark.uiStyle)
        assertEquals(Color(0xFF3482FF), dark.accentColor)
        assertEquals(dark.accentColor, dark.positiveColor)
        assertEquals(Color(0xFF000000), dark.screenBackground)
        assertEquals(Color(0xFFF7F7F7), light.screenBackground)
        assertEquals(Color(0xFF1F1F1F), dark.cardColor)
        assertEquals(Color.White, light.cardColor)
        assertEquals(22.dp, dark.capsuleMaxRadius)
        assertEquals(CornerSize(18.dp), (dark.cardShape as RoundedCornerShape).topStart)
        assertEquals(CornerSize(14.dp), (dark.rowShape as RoundedCornerShape).topStart)
        assertEquals(CornerSize(22.dp), (dark.panelShape as RoundedCornerShape).topStart)
        assertEquals(0.8.dp, dark.glass.borderWidth)
        assertEquals(0.8.dp, dark.glassThick.borderWidth)
        assertEquals(21.sp, dark.dialogTitleSize)
        assertEquals(0.62f, dark.promptScrimAlpha, 0.0001f)
        assertEquals(4.dp, dark.progressBarHeight)
        assertEquals(0.18f, dark.progressTrackAlpha, 0.0001f)
        assertTrue(dark.progressFillUsesAccent)
        assertEquals(0.dp, dark.settingsGroupRowSpacing)
        assertEquals(0.99f, dark.settingsRowPressScale, 0.0001f)
        assertEquals(58.dp, dark.settingsRowMinHeight)
        // watchOS 档沿用默认值，不能因新增令牌被悄悄改掉。
        val apple = appleWatchLauncherStyle(true)
        assertEquals(23.sp, apple.dialogTitleSize)
        assertEquals(0.70f, apple.promptScrimAlpha, 0.0001f)
        assertEquals(3.dp, apple.progressBarHeight)
        assertTrue(!apple.progressFillUsesAccent)
        assertEquals(10.dp, apple.settingsGroupRowSpacing)
        assertEquals(0.975f, apple.settingsRowPressScale, 0.0001f)
        assertEquals(76.dp, apple.settingsRowMinHeight)
    }

    @Test
    fun `launcherStyleFor dispatches explicitly requested styles`() {
        assertEquals(UiStyle.MIUIX, launcherStyleFor(UiStyle.MIUIX, true).uiStyle)
        assertEquals(UiStyle.APPLE_WATCH, launcherStyleFor(UiStyle.APPLE_WATCH, true).uiStyle)
        assertEquals(
            appleWatchLauncherStyle(false).accentColor,
            launcherStyleFor(UiStyle.MATERIAL_3, false).accentColor,
        )
        assertEquals(UiStyle.MIUIX, DEFAULT_UI_STYLE)
        assertEquals(
            miuixLauncherStyle(true).accentColor,
            launcherStyleFor(DEFAULT_UI_STYLE, true).accentColor,
        )
        val seed = androidx.compose.ui.graphics.Color(0xFF00AA55)
        assertEquals(
            miuixLauncherStyleFromSeed(true, seed).accentColor,
            launcherStyleFor(UiStyle.MIUIX, true, seed).accentColor,
        )
        assertEquals(
            MiuixPalette.Blue500,
            launcherStyleFor(UiStyle.MIUIX, true, seedColor = null).accentColor,
        )
    }
}
