package com.fluly.launcher.ui.drawer

import com.fluly.launcher.ui.navigation.LayoutMode

internal enum class AppListBackend {
    NATIVE_LINEAR,
    NATIVE_STAGGERED_GRID,
    NATIVE_DENSE_GRID,
    NATIVE_FLOW,
    NATIVE_RING,
    NATIVE_HIVE,
}

internal fun appListBackend(layoutMode: LayoutMode): AppListBackend = when (layoutMode) {
    LayoutMode.List -> AppListBackend.NATIVE_LINEAR
    LayoutMode.StaggeredGrid -> AppListBackend.NATIVE_STAGGERED_GRID
    LayoutMode.Grid -> AppListBackend.NATIVE_DENSE_GRID
    LayoutMode.Flow -> AppListBackend.NATIVE_FLOW
    LayoutMode.Ring -> AppListBackend.NATIVE_RING
    LayoutMode.Hive -> AppListBackend.NATIVE_HIVE
}
