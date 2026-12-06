package com.fluly.launcher.applist.nativeview

import android.view.HapticFeedbackConstants
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.recyclerview.widget.RecyclerView
import com.fluly.launcher.ui.input.ROTARY_HAPTIC_MIN_INTERVAL_MS
import com.fluly.launcher.ui.input.ROTARY_SCROLL_MAX_STEP_PX
import com.fluly.launcher.ui.input.ROTARY_SCROLL_MULTIPLIER
import kotlin.math.roundToInt

internal enum class NativeAppListScrollSource {
    RotaryEncoder,
    MouseOrTouchpad,
}

internal fun shouldPerformNativeAppListHaptic(
    source: NativeAppListScrollSource,
    enabled: Boolean,
    gateAccepted: Boolean,
    scrollOffsetChanged: Boolean,
): Boolean =
    enabled &&
        gateAccepted &&
        scrollOffsetChanged &&
        source == NativeAppListScrollSource.RotaryEncoder

internal fun nativeAppListScrollDeltaPixels(
    source: NativeAppListScrollSource,
    axisValue: Float,
    verticalScrollFactor: Float,
): Int {
    if (
        !axisValue.isFinite() ||
        !verticalScrollFactor.isFinite() ||
        verticalScrollFactor <= 0f
    ) {
        return 0
    }

    val pixelDelta = when (source) {
        NativeAppListScrollSource.RotaryEncoder ->
            (-axisValue * verticalScrollFactor * ROTARY_SCROLL_MULTIPLIER)
                .coerceIn(-ROTARY_SCROLL_MAX_STEP_PX, ROTARY_SCROLL_MAX_STEP_PX)

        NativeAppListScrollSource.MouseOrTouchpad -> -axisValue * verticalScrollFactor
    }
    return if (pixelDelta.isFinite()) pixelDelta.roundToInt() else 0
}

internal class NativeAppListHapticGate(
    private val minIntervalMs: Long = ROTARY_HAPTIC_MIN_INTERVAL_MS,
) {
    private var lastAcceptedAtMs: Long? = null

    init {
        require(minIntervalMs >= 0L) {
            "minIntervalMs must be non-negative"
        }
    }

    fun tryAcquire(nowMs: Long): Boolean {
        val lastAccepted = lastAcceptedAtMs
        val shouldAccept = when {
            lastAccepted == null -> true
            nowMs < lastAccepted -> true
            else -> nowMs - lastAccepted >= minIntervalMs
        }
        if (shouldAccept) {
            lastAcceptedAtMs = nowMs
        }
        return shouldAccept
    }
}

internal interface NativeAppListScrollTarget {
    fun verticalScrollOffset(): Int

    fun scrollBy(deltaPixels: Int)

    fun performClockTick()
}

internal class NativeAppListConsumedScrollOwner(
    private val target: NativeAppListScrollTarget,
    private val configProvider: () -> NativeAppListConfig,
    private val hapticGate: NativeAppListHapticGate = NativeAppListHapticGate(),
) {
    fun scrollBy(
        source: NativeAppListScrollSource,
        deltaPixels: Int,
        eventTimeMs: Long,
    ): Boolean {
        if (deltaPixels == 0) return false

        val offsetBeforeScroll = target.verticalScrollOffset()
        target.scrollBy(deltaPixels)
        val scrollOffsetChanged =
            target.verticalScrollOffset() != offsetBeforeScroll
        val hapticsEnabled = configProvider().rotaryHapticsEnabled
        val gateAccepted =
            source == NativeAppListScrollSource.RotaryEncoder &&
                hapticsEnabled &&
                scrollOffsetChanged &&
                hapticGate.tryAcquire(eventTimeMs)
        if (
            shouldPerformNativeAppListHaptic(
                source = source,
                enabled = hapticsEnabled,
                gateAccepted = gateAccepted,
                scrollOffsetChanged = scrollOffsetChanged,
            )
        ) {
            target.performClockTick()
        }
        return scrollOffsetChanged
    }
}

internal class NativeAppListScrollController(
    private val recyclerView: RecyclerView,
    private val configProvider: () -> NativeAppListConfig = { NativeAppListConfig() },
) {
    private val verticalScrollFactor =
        ViewConfiguration.get(recyclerView.context).scaledVerticalScrollFactor

    /**
     * 提到 controller 层，因为环状蜂窝不走 [consumedScrollOwner]（它的「偏移」是二维
     * 盘心平移，不是一维 scrollOffset），但仍然要同一套刻度震动的节流。
     */
    private val hapticGate = NativeAppListHapticGate()
    private val consumedScrollOwner = NativeAppListConsumedScrollOwner(
        target = RecyclerViewNativeAppListScrollTarget(recyclerView),
        configProvider = configProvider,
        hapticGate = hapticGate,
    )

    fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_SCROLL) return false

        val source = event.nativeAppListScrollSource() ?: return false
        val axisValue = when (source) {
            NativeAppListScrollSource.RotaryEncoder ->
                event.getAxisValue(MotionEvent.AXIS_SCROLL)

            NativeAppListScrollSource.MouseOrTouchpad ->
                event.getAxisValue(MotionEvent.AXIS_VSCROLL)
        }
        val deltaPixels = nativeAppListScrollDeltaPixels(
            source = source,
            axisValue = axisValue,
            verticalScrollFactor = verticalScrollFactor,
        )
        if (deltaPixels == 0) return false

        val hive = recyclerView.layoutManager as? NativeHiveLayoutManager
        if (hive != null && configProvider().presentation == NativeAppListPresentation.HIVE) {
            return dispatchHiveRotary(hive, source, deltaPixels, event.eventTime)
        }

        return consumedScrollOwner.scrollBy(
            source = source,
            deltaPixels = deltaPixels,
            eventTimeMs = event.eventTime,
        )
    }

    /**
     * 环状蜂窝的表冠：纵向平移视野，和普通列表同向同速。
     *
     * 返回 false（内容小于视口、没有平移余地）必须原样冒泡给外层；返回 true 则吞掉
     * 事件 —— 到边界时若返回 false，有些 ROM 会把它当成一次失败的滚动再补边缘效果。
     */
    private fun dispatchHiveRotary(
        hive: NativeHiveLayoutManager,
        source: NativeAppListScrollSource,
        deltaPixels: Int,
        eventTimeMs: Long,
    ): Boolean {
        if (!hive.onRotaryScroll(deltaPixels)) return false
        val config = configProvider()
        if (
            source == NativeAppListScrollSource.RotaryEncoder &&
            config.rotaryHapticsEnabled &&
            hapticGate.tryAcquire(eventTimeMs)
        ) {
            recyclerView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        return true
    }
}

private class RecyclerViewNativeAppListScrollTarget(
    private val recyclerView: RecyclerView,
) : NativeAppListScrollTarget {
    override fun verticalScrollOffset(): Int =
        recyclerView.computeVerticalScrollOffset()

    override fun scrollBy(deltaPixels: Int) {
        recyclerView.scrollBy(0, deltaPixels)
    }

    override fun performClockTick() {
        recyclerView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }
}

private fun MotionEvent.nativeAppListScrollSource(): NativeAppListScrollSource? =
    when {
        isFromSource(InputDevice.SOURCE_ROTARY_ENCODER) ->
            NativeAppListScrollSource.RotaryEncoder

        isFromSource(InputDevice.SOURCE_MOUSE) ||
            isFromSource(InputDevice.SOURCE_TOUCHPAD) ->
            NativeAppListScrollSource.MouseOrTouchpad

        else -> null
    }
