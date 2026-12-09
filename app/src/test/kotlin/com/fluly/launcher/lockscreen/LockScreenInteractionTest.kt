package com.fluly.launcher.lockscreen

import com.fluly.launcher.watchface.BUILT_IN_WATCHFACE_ID
import com.fluly.launcher.watchface.WatchFaceDescriptor
import com.fluly.launcher.watchface.WatchFaceType
import org.junit.Assert.*
import org.junit.Test

class LockScreenInteractionTest {
    @Test fun `pause and stop caused by screen off preserve one launch token`() {
        val gate = LockScreenForegroundGate()
        gate.onResume()
        gate.onPause(isInteractive = false)
        gate.onStop(isInteractive = false)
        assertTrue(gate.consumeScreenOff())
        assertFalse(gate.consumeScreenOff())
    }

    @Test fun `opening another app revokes token even if launcher receiver remains registered`() {
        val gate = LockScreenForegroundGate()
        gate.onResume()
        gate.onPause(isInteractive = true)
        gate.onStop(isInteractive = false)
        assertFalse(gate.consumeScreenOff())
        gate.onResume()
        assertTrue(gate.consumeScreenOff())
    }

    @Test fun `never resumed launcher cannot launch a lock face`() {
        assertFalse(LockScreenForegroundGate().consumeScreenOff())
    }

    @Test fun `only a sufficiently long predominantly upward swipe exits`() {
        assertTrue(isLockScreenExitSwipe(10f, -60f, 48f))
        assertFalse(isLockScreenExitSwipe(0f, -47f, 48f))
        assertFalse(isLockScreenExitSwipe(0f, 60f, 48f))
        assertFalse(isLockScreenExitSwipe(70f, -60f, 48f))
    }

    @Test fun `renderers only run while resumed and screen interactive`() {
        assertTrue(isLockScreenFaceVisible(resumed = true, interactive = true))
        assertFalse(isLockScreenFaceVisible(resumed = false, interactive = true))
        assertFalse(isLockScreenFaceVisible(resumed = true, interactive = false))
        assertFalse(isLockScreenFaceVisible(resumed = false, interactive = false))
    }

    @Test fun `custom descriptors preserve native runtime type and source directory`() {
        val builtin = WatchFaceDescriptor(BUILT_IN_WATCHFACE_ID, WatchFaceType.BUILTIN, "Default")
        for (type in listOf(WatchFaceType.WATCHMAKER, WatchFaceType.JBWATCH)) {
            val imported = WatchFaceDescriptor("imported", type, "Custom", sourceDirPath = "/faces/custom")
            assertSame(imported, resolveLockScreenFace("imported", listOf(builtin, imported)))
            assertSame(builtin, resolveLockScreenFace("missing", listOf(builtin, imported)))
        }
    }

    @Test fun `saw grant takes the plain activity path so the screen stays dark`() {
        // 保留 SYSTEM_ALERT_WINDOW 只为「后台启动豁免」：授权后熄屏可裸 startActivity
        // 拉起 setShowWhenLocked 的 Activity，屏幕保持熄灭，不像 FSI 那样点亮屏幕。
        assertEquals(
            LockScreenAction.START_ACTIVITY,
            lockScreenAction(
                fullScreenIntentUsable = true,
                overlayPermissionGranted = true,
                enabled = true,
                gateEligible = false,
            ),
        )
    }

    @Test fun `without saw, full screen intent is the fallback`() {
        // 没有后台启动豁免时退回 FSI：官方许可的后台拉起方式，代价是可能点亮屏幕。
        assertEquals(
            LockScreenAction.NOTIFY_FULL_SCREEN,
            lockScreenAction(
                fullScreenIntentUsable = true,
                overlayPermissionGranted = false,
                enabled = true,
                gateEligible = false,
            ),
        )
    }

    @Test fun `without saw and fsi the legacy gate path is kept`() {
        assertEquals(
            LockScreenAction.START_ACTIVITY,
            lockScreenAction(
                fullScreenIntentUsable = false,
                overlayPermissionGranted = false,
                enabled = true,
                gateEligible = true,
            ),
        )
        assertEquals(
            LockScreenAction.NONE,
            lockScreenAction(
                fullScreenIntentUsable = false,
                overlayPermissionGranted = false,
                enabled = true,
                gateEligible = false,
            ),
        )
    }

    @Test fun `feature toggle off wins over every path`() {
        assertEquals(
            LockScreenAction.NONE,
            lockScreenAction(
                fullScreenIntentUsable = true,
                overlayPermissionGranted = true,
                enabled = false,
                gateEligible = true,
            ),
        )
        assertEquals(
            LockScreenAction.NONE,
            lockScreenAction(
                fullScreenIntentUsable = false,
                overlayPermissionGranted = false,
                enabled = false,
                gateEligible = true,
            ),
        )
    }
}
