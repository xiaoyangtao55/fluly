package com.fluly.launcher.ui.style

import androidx.compose.ui.unit.dp
import com.fluly.launcher.ui.theme.UiStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class FlulyLoadingIndicatorPolicyTest {
    @Test
    fun `miuix keeps the requested visual size across usages`() {
        val requested = 28.dp
        FlulyLoadingIndicatorUsage.entries.forEach { usage ->
            assertEquals(requested, flulyLoadingIndicatorVisualSize(requested, UiStyle.MIUIX, usage))
        }
        assertEquals(11.dp, flulyLoadingIndicatorVisualSize(11.dp, UiStyle.MIUIX))
    }
}
