package com.fluly.launcher.viewmodel

import com.fluly.launcher.ui.navigation.ScreenState
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 侧键策略的纯逻辑单测：切换目标 + 预设键码映射。
 *
 * 不碰 Activity / 真机，保证「物理键切换应用列表」的核心决策可回归。
 */
class LauncherSideKeyPolicyTest {

    @Test
    fun faceTogglesToApps() {
        assertEquals(ScreenState.Apps, sideKeyToggleTarget(ScreenState.Face))
    }

    @Test
    fun appsTogglesBackToFace() {
        assertEquals(ScreenState.Face, sideKeyToggleTarget(ScreenState.Apps))
    }

    @Test
    fun otherStatesOpenApps() {
        // 通知/侧屏/小组件/单应用/设置里按侧键都直接进应用列表。
        listOf(
            ScreenState.App,
            ScreenState.Stack,
            ScreenState.Notifications,
            ScreenState.Widgets,
            ScreenState.Settings,
        ).forEach { state ->
            assertEquals("from $state", ScreenState.Apps, sideKeyToggleTarget(state))
        }
    }

    @Test
    fun presetsMapToExpectedKeyCodes() {
        assertEquals(android.view.KeyEvent.KEYCODE_F9, SideKeyPreset.F9.keyCode)
        assertEquals(android.view.KeyEvent.KEYCODE_HOME, SideKeyPreset.HOME.keyCode)
        assertEquals(android.view.KeyEvent.KEYCODE_BACK, SideKeyPreset.BACK.keyCode)
    }
}
