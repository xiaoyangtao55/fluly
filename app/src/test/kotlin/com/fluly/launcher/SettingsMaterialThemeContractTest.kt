package com.fluly.launcher

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsMaterialThemeContractTest {
    private fun source(relative: String): String = TestSourceRoots.read(relative)

    @Test
    fun `settings theme is scoped and independent of launcher preference`() {
        val settings = source("SettingsActivity.kt")
        val activity = settings.substringBefore("private fun applySettingsEdgeToEdge")
        assertTrue(activity.contains("SettingsMaterialTheme(themeMode = themeMode, screenShape = screenShape)"))
        assertFalse(activity.contains("viewModel.uiStyle.collectAsStateWithLifecycle()"))
        assertFalse(settings.contains("vm.setUiStyle("))
        assertFalse(settings.contains("row(\"ui_style_miuix\")"))
        assertTrue(source("LauncherActivity.kt").contains("WatchLauncherTheme("))
    }

    @Test
    fun `settings theme follows miuix without dynamic colors`() {
        val theme = source("ui/theme/SettingsMaterialTheme.kt")
        assertTrue(theme.contains("launcherStyleFor(UiStyle.MIUIX, dark, seedColor)"))
        assertTrue(theme.contains("FlulyThemeSeed.color"))
        assertTrue(theme.contains("flulyColorScheme(style, dark)"))
        assertTrue(theme.contains("ProvideLauncherStyle(style)"))
        assertFalse(theme.contains("dynamicDarkColorScheme"))
        assertFalse(theme.contains("dynamicLightColorScheme"))
        assertFalse(theme.contains("UiStyle.MATERIAL_3"))
        assertFalse(theme.contains("Build.VERSION_CODES.S"))
    }
}
