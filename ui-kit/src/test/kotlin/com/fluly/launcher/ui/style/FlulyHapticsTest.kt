package com.fluly.launcher.ui.style

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.fluly.launcher.ui.theme.UiStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** MIUIX（HyperOS）触觉映射。 */
class FlulyHapticsTest {
    private val style = UiStyle.MIUIX

    @Test
    fun `toggle gives distinct feedback for on and off`() {
        assertNotEquals(FlulyHaptics.toggleOn(style), FlulyHaptics.toggleOff(style))
        assertEquals(FlulyHaptics.toggleOn(style), FlulyHaptics.toggle(style, checked = true))
        assertEquals(FlulyHaptics.toggleOff(style), FlulyHaptics.toggle(style, checked = false))
    }

    @Test
    fun `hyperos uses the stronger confirm and reject pair`() {
        assertEquals(HapticFeedbackType.Confirm, FlulyHaptics.toggleOn(style))
        assertEquals(HapticFeedbackType.Reject, FlulyHaptics.toggleOff(style))
    }

    @Test
    fun `continuous sliders never use a per-step tick`() {
        val continuous = FlulyHaptics.sliderTick(style, stepped = false)
        assertEquals(HapticFeedbackType.GestureThresholdActivate, continuous)
        assertNotEquals(HapticFeedbackType.SegmentFrequentTick, continuous)
    }

    @Test
    fun `stepped sliders tick densely`() {
        assertEquals(HapticFeedbackType.SegmentFrequentTick, FlulyHaptics.sliderTick(style, stepped = true))
    }

    @Test
    fun `slider release and scroll end are gesture ends`() {
        assertEquals(HapticFeedbackType.GestureEnd, FlulyHaptics.sliderRelease(style))
        assertEquals(HapticFeedbackType.GestureEnd, FlulyHaptics.scrollEnd(style))
    }
}
