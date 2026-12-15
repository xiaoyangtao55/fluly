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
        assertEquals(0.8.dp, light.glass.borderWidth)
    }

    @Test
    fun `launcherStyleFor follows seed or falls back to brand blue`() {
        assertEquals(UiStyle.MIUIX, DEFAULT_UI_STYLE)
        assertEquals(
            miuixLauncherStyle(true).accentColor,
            launcherStyleFor(true).accentColor,
        )
        val seed = Color(0xFF00AA55)
        assertEquals(
            miuixLauncherStyleFromSeed(true, seed).accentColor,
            launcherStyleFor(true, seed).accentColor,
        )
        assertEquals(MiuixPalette.Blue500, launcherStyleFor(true, seedColor = null).accentColor)
    }
}
