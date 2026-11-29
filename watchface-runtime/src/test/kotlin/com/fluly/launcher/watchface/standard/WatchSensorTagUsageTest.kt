package com.fluly.launcher.watchface.standard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 传感器标签按需注册的判定口径。与 [WatchmakerRuntimeContractsTest] 里位置标签
 * 的用例同一思路：表达式内命中、子串陷阱不命中、花括号外的字面文本不命中。
 */
class WatchSensorTagUsageTest {

    @Test
    fun heartRateTagsMatchExpressionsAndHistoryVariants() {
        for (raw in listOf("{shr}", "{shrp}", "{sthr}", "{heart}", "{heart_rate}", "{shr_3}", "rotation={shr*2}")) {
            assertTrue("应命中: $raw", WatchmakerTagResolver.usesHeartRateTags(raw))
        }
    }

    @Test
    fun heartRateLookalikesOutsideTheTagSetDoNotMatch() {
        for (raw in listOf("shrx", "{shrx}", "{shrq}", "{shr_}", "心跳 shr 显示", "{alangcode}")) {
            assertFalse("不应命中: $raw", WatchmakerTagResolver.usesHeartRateTags(raw))
        }
    }

    @Test
    fun stepTagsMatchRealSensorTagsButNotConstantPlaceholders() {
        for (raw in listOf("{ssc}", "{steps}", "{step_count}", "{sscp}", "{stsc}")) {
            assertTrue("应命中: $raw", WatchmakerTagResolver.usesStepTags(raw))
        }
        // sstr/sdst 族解析为常量，不需要传感器在听。
        for (raw in listOf("{sstr}", "{sdst}", "{scal}")) {
            assertFalse("不应命中: $raw", WatchmakerTagResolver.usesStepTags(raw))
        }
    }

    @Test
    fun compassAndGyroTagsMatchTheirOwnFamilies() {
        for (raw in listOf("{scr}", "{sct}", "{sctd}", "{scb}", "{scbb}", "{sctdbb}")) {
            assertTrue("罗盘应命中: $raw", WatchmakerTagResolver.usesCompassTags(raw))
        }
        assertFalse(WatchmakerTagResolver.usesCompassTags("{sctx}"))
        for (raw in listOf("{sgx}", "{sgy}", "rotation=\"{sgz*2}\"")) {
            assertTrue("陀螺应命中: $raw", WatchmakerTagResolver.usesGyroTags(raw))
        }
        assertFalse(WatchmakerTagResolver.usesGyroTags("{sgxx}"))
    }

    @Test
    fun luaScriptBracedTagsAreRecognizedLikeLocationScan() {
        val script = """
            local bpm = tonumber('{shr}')
            local heading = '{sct}'
            if bpm > 60 then draw() end
        """.trimIndent()
        val usage = WatchmakerTagResolver.resolveSensorTagUsage(script)
        assertTrue(usage.needsHeartRate)
        assertTrue(usage.needsCompass)
        assertFalse(usage.needsSteps)
        assertFalse(usage.needsGyro)
    }

    @Test
    fun plainTextWithoutBracesNeverCountsAsUsage() {
        assertFalse(WatchmakerTagResolver.resolveSensorTagUsage("心率 shr 步数 ssc 罗盘 sct").let {
            it.needsHeartRate || it.needsSteps || it.needsCompass || it.needsGyro
        })
        assertEquals(WatchSensorTagUsage.ALL_UNNEEDED, WatchmakerTagResolver.resolveSensorTagUsage("12:34"))
    }

    @Test
    fun mergeUnionsEveryCategory() {
        val heartOnly = WatchSensorTagUsage(needsHeartRate = true, needsSteps = false, needsCompass = false, needsGyro = false)
        val gyroCompass = WatchSensorTagUsage(needsHeartRate = false, needsSteps = false, needsCompass = true, needsGyro = true)
        val merged = WatchSensorTagUsage.ALL_UNNEEDED.merge(heartOnly).merge(gyroCompass)
        assertEquals(
            WatchSensorTagUsage(needsHeartRate = true, needsSteps = false, needsCompass = true, needsGyro = true),
            merged,
        )
    }

    @Test
    fun gyroParallaxAttributeForcesMotionSensorWithoutTouchingOtherCategories() {
        val heartOnly = WatchSensorTagUsage(needsHeartRate = true, needsSteps = false, needsCompass = false, needsGyro = false)
        assertEquals(
            WatchSensorTagUsage(needsHeartRate = true, needsSteps = false, needsCompass = false, needsGyro = true),
            heartOnly.withGyroParallax(enabled = true),
        )
        assertEquals(heartOnly, heartOnly.withGyroParallax(enabled = false))
        assertEquals(
            WatchSensorTagUsage.ALL_UNNEEDED.copy(needsGyro = true),
            WatchSensorTagUsage.ALL_UNNEEDED.withGyroParallax(enabled = true),
        )
    }
}
