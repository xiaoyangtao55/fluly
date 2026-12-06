package com.fluly.launcher.ui.drawer

import com.fluly.launcher.ui.navigation.LayoutMode
import org.junit.Assert.assertEquals
import org.junit.Test

class AppListBackendPolicyTest {
    @Test
    fun `layout mode alone selects the native presentation`() {
        assertEquals(
            AppListBackend.NATIVE_LINEAR,
            appListBackend(LayoutMode.List),
        )
        assertEquals(
            AppListBackend.NATIVE_STAGGERED_GRID,
            appListBackend(LayoutMode.StaggeredGrid),
        )
        assertEquals(
            AppListBackend.NATIVE_DENSE_GRID,
            appListBackend(LayoutMode.Grid),
        )
    }
}
