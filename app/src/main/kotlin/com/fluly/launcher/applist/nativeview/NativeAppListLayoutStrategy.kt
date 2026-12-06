package com.fluly.launcher.applist.nativeview

import android.content.Context
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

interface NativeAppListLayoutStrategy {
    val semanticKey: Any

    fun createLayoutManager(
        context: Context,
        configProvider: () -> NativeAppListConfig,
    ): RecyclerView.LayoutManager
}

internal fun usesHostChildVisualPass(strategy: NativeAppListLayoutStrategy): Boolean =
    strategy.semanticKey == LinearNativeAppListLayoutStrategy.semanticKey

object LinearNativeAppListLayoutStrategy : NativeAppListLayoutStrategy {
    override val semanticKey: Any = "linear"

    override fun createLayoutManager(
        context: Context,
        configProvider: () -> NativeAppListConfig,
    ): RecyclerView.LayoutManager =
        NativeLinearLayoutManager(context, configProvider)
}

private class NativeLinearLayoutManager(
    context: Context,
    private val configProvider: () -> NativeAppListConfig,
) : LinearLayoutManager(context, RecyclerView.VERTICAL, false) {

    override fun calculateExtraLayoutSpace(
        state: RecyclerView.State,
        extraLayoutSpace: IntArray,
    ) {
        super.calculateExtraLayoutSpace(state, extraLayoutSpace)
        // Transformed rows remain visible beyond their layout bounds during
        // fisheye, blur and entry motion. Retain one full row on both edges so
        // RecyclerView cannot recycle a still-visible icon for one frame.
        val oneRow = configProvider().rowHeightPx.coerceAtLeast(1)
        extraLayoutSpace[0] = maxOf(extraLayoutSpace[0], oneRow)
        extraLayoutSpace[1] = maxOf(extraLayoutSpace[1], oneRow)
    }

    /**
     * RecyclerView's default smooth-scrollbar estimator uses the transformed
     * child bounds and an average of the currently attached rows.  The native
     * app-list applies fisheye scale/translation to those rows, so that
     * estimator can report e.g. four pixels after a real twenty-pixel scroll.
     * The value is consumed by the pull hand-off and by the rotary controller;
     * returning an exact layout-space offset keeps the gesture remainder and
     * the visible scrollbar in the same coordinate system.
     */
    override fun computeVerticalScrollOffset(state: RecyclerView.State): Int {
        if (childCount == 0 || itemCount == 0) return 0
        val firstPosition = findFirstVisibleItemPosition().coerceAtLeast(0)
        val firstChild = findViewByPosition(firstPosition) ?: return 0
        val itemExtent = getDecoratedMeasuredHeight(firstChild).coerceAtLeast(1)
        return (
            firstPosition * itemExtent + paddingTop - getDecoratedTop(firstChild)
            ).coerceAtLeast(0)
    }

    override fun computeVerticalScrollExtent(state: RecyclerView.State): Int =
        height.coerceAtLeast(0)

    override fun computeVerticalScrollRange(state: RecyclerView.State): Int {
        if (itemCount == 0) return height.coerceAtLeast(0)
        val firstChild = findViewByPosition(findFirstVisibleItemPosition())
        val itemExtent = firstChild?.let { getDecoratedMeasuredHeight(it) }?.coerceAtLeast(1)
            ?: 1
        return (
            itemCount * itemExtent + paddingTop + paddingBottom
            ).coerceAtLeast(height)
    }

}

object StaggeredGridNativeAppListLayoutStrategy : NativeAppListLayoutStrategy {
    override val semanticKey: Any = "honeycomb"

    override fun createLayoutManager(
        context: Context,
        configProvider: () -> NativeAppListConfig,
    ): RecyclerView.LayoutManager = NativeStaggeredGridLayoutManager(configProvider)
}

object DenseGridNativeAppListLayoutStrategy : NativeAppListLayoutStrategy {
    override val semanticKey: Any = "dense-grid"

    override fun createLayoutManager(
        context: Context,
        configProvider: () -> NativeAppListConfig,
    ): RecyclerView.LayoutManager = NativeDenseGridLayoutManager(configProvider)
}

object FlowNativeAppListLayoutStrategy : NativeAppListLayoutStrategy {
    override val semanticKey: Any = "flow"

    override fun createLayoutManager(
        context: Context,
        configProvider: () -> NativeAppListConfig,
    ): RecyclerView.LayoutManager = NativeFlowLayoutManager(configProvider)
}

object RingNativeAppListLayoutStrategy : NativeAppListLayoutStrategy {
    override val semanticKey: Any = "ring"

    override fun createLayoutManager(
        context: Context,
        configProvider: () -> NativeAppListConfig,
    ): RecyclerView.LayoutManager = NativeRingLayoutManager(configProvider)
}

/** 蜂窝（环形）：中心向外、二维平移的环状晶格。 */
object HiveNativeAppListLayoutStrategy : NativeAppListLayoutStrategy {
    override val semanticKey: Any = "hive"

    override fun createLayoutManager(
        context: Context,
        configProvider: () -> NativeAppListConfig,
    ): RecyclerView.LayoutManager = NativeHiveLayoutManager(configProvider)
}
