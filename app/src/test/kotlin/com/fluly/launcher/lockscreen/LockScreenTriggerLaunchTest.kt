package com.fluly.launcher.lockscreen

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/**
 * SAW 直启路径没有 FSI 的重试去重，靠 [startLockScreenWatchFace] 里的 `isAlive`
 * 短路避免重复拉起表盘 Activity。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class LockScreenTriggerLaunchTest {

    @After fun tearDown() {
        LockScreenWatchFaceActivity.isAlive = false
    }

    @Test fun `an alive lock face is not launched again`() {
        val app = RuntimeEnvironment.getApplication()
        LockScreenWatchFaceActivity.isAlive = true
        startLockScreenWatchFace(app)
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test fun `an inactive lock face launches the lock activity`() {
        val app = RuntimeEnvironment.getApplication()
        LockScreenWatchFaceActivity.isAlive = false
        startLockScreenWatchFace(app)
        val started = shadowOf(app).nextStartedActivity
        assertNotNull(started)
        assertEquals(
            LockScreenWatchFaceActivity::class.java.name,
            started?.component?.className,
        )
    }
}
