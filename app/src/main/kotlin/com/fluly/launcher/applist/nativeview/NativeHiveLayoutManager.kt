package com.fluly.launcher.applist.nativeview

import android.os.SystemClock
import android.view.View
import android.view.ViewConfiguration
import android.widget.OverScroller
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 蜂窝（环形）的 RecyclerView 布局管理器。
 *
 * 与 [NativeRingLayoutManager] / [NativeStaggeredGridLayoutManager] 平级，共用
 * [NativeAppGridLayoutManager] 的生命周期、回收与滚动度量。差别在滚动模型：
 *
 * - 其他布局是**一维偏移**（`scrollOffsetPx`，内容上下走）；
 * - 这里是**二维盘心平移**（[NativeHiveGeometry.panX] / [panY]），屏幕只显示整张
 *   盘的一块，手指与表冠移动的是视野。
 *
 * ## 交互模型（对齐「一张可拖的地图」）
 *
 * | 输入 | 行为 |
 * |---|---|
 * | 单指拖动 | 二维跟手，越界只跟 [HIVE_DRAG_RESISTANCE]，松手弹回 |
 * | 双指捏合 | 以两指中点为锚缩放 [HIVE_MIN_ZOOM] ~ [HIVE_MAX_ZOOM]，越界 22% 阻力 |
 * | 甩动 | OverScroller 惯性，摩擦 0.55×，越界由 scroller 自己回弹 |
 * | 表冠 | 纵向平移 [HIVE_ROTARY_ANIM_MS]，与普通列表同向同速 |
 * | 内容小于视口 | 不接管任何滚动，事件还给外层 |
 *
 * 缩放的锚点在 [pinchBy] 里解算；平移量始终是**未缩放**的几何单位，所以拖动与
 * 惯性的速度都要除以当前 zoom 才能和手指 1:1。
 *
 * 早期版本在这里做过「表冠焦点步进 + 松手吸附 + 焦点环」，看起来像在翻页而不是在
 * 看一张盘：跨环时盘面会突然跳一整个环半径，而吸附又让手一松就往回弹。地图模型
 * 没有「当前是哪个应用」这个概念 —— 用户看准了直接点。
 *
 * 之所以仍然挂在 RecyclerView 上而不是整页自绘：真实子 View 自带命中测试、焦点顺序
 * 与 TalkBack 节点，长按菜单、拖拽与按压态全部现成。代价是每个应用一个 View ——
 * 屏幕外的那些在 [applyChildVisuals] 里置为 INVISIBLE，不参与绘制。
 */
internal class NativeHiveLayoutManager(
    private val configProvider: () -> NativeAppListConfig,
) : NativeAppGridLayoutManager(configProvider) {
    private val childVisualScratch = NativeSpatialChildVisual()
    private var geometryIconSize = Float.NaN
    private var geometryFisheyeEnabled = false
    private var geometryFisheyeStrength = Float.NaN

    /**
     * 已经真正 offset 到子 View 上的平移量。
     *
     * 用「取整差值累加」而不是每帧 `roundToInt(pan)`，否则亚像素的部分会在每次
     * 重排里被四舍五入吃掉，长距离拖动之后盘心会偏出好几像素。
     */
    private var renderedPanX = 0f
    private var renderedPanY = 0f

    /**
     * 当前缩放。几何实例会被重建（换设置、换屏、应用增减），这个值留在
     * LayoutManager 上，重建时再装回 [createGeometry] —— 否则捏到一半改设置会弹回 1。
     */
    private var renderedZoom = 1f

    private var scroller: OverScroller? = null
    private var framePosted = false
    private var flingStartedForGesture = false
    private var zoomAnimation: ZoomAnimation? = null

    /**
     * 本次 `scrollByInternal` 的视觉还没重算，等两轴都走完由 [onScrolled] 统一做一次。
     *
     * RecyclerView 在一次滚动里先后调横向与纵向，斜向拖动时两边都会消费位移。逐轴
     * 重算等于一帧遍历两遍全部子项，而且第一遍看到的是「x 已动、y 未动」的中间态。
     */
    private var pendingScrollVisuals = false

    private class ZoomAnimation(
        val from: Float,
        val to: Float,
        val startUptimeMs: Long,
        val durationMs: Int,
    )

    private val frameRunnable = Runnable { runFrame() }

    val panXForTest: Float
        get() = renderedPanX

    val panYForTest: Float
        get() = renderedPanY

    val zoomForTest: Float
        get() = renderedZoom

    /** 回弹 / 表冠动画的测试要把 pan 和真实几何对上，只读出口。 */
    internal fun geometryForTest(): NativeAppGridGeometry? = currentGeometryOrNull()

    /**
     * 某个 adapter 位置在盘上的**固定布局槽**中心（父容器坐标，含 pan 与 zoom，不含
     * 任何拖拽预览位移），写入 [out] 的 `[0]=centerX`、`[1]=centerY`。
     *
     * 拖拽重排时用它算「二维落点」：目标槽中心减源槽中心就是邻居该让位的位移向量。
     * 之所以单独暴露而不是读已挂载子项，是因为环状盘的槽位是极角分布，一旦目标槽的
     * 视图恰好在瞬时态没挂上（重排动画、首帧），就必须按几何求二维坐标 —— 不能再像
     * 普通列表那样按 `columns` 折算成纵向位移。
     *
     * 返回 false 表示位置越界或几何尚未建立，调用方退回自己的估算。
     */
    internal fun slotCenterFor(position: Int, out: FloatArray): Boolean {
        if (out.size < 2) return false
        val geometry = currentGeometryOrNull() as? NativeHiveGeometry ?: return false
        if (position < 0 || position >= geometry.itemCount) return false
        out[0] = geometry.centerX(position)
        out[1] = geometry.screenCenterY(position, currentRenderedScrollOffsetPx())
        return true
    }

    /**
     * 触点最近的格位（adapter 位置），拖拽重排命中用。
     *
     * 拖拽时每个 MOVE 都要找一次落点。子项全部 attach 的设计下按子项中心线性扫描是
     * 170 次距离计算；这里把触点反解成轴向坐标，做一次立方体取整再探 0~2 圈邻居，
     * 常态是常数次查表。只有触点落在盘外、探不到格位时才退回一次线性扫描。
     *
     * [directionX] / [directionY] 是这次触点相对上一次的位移，用于和原有子项扫描
     * 完全一致的「同距偏向前方」判定（`nativeReorderTiePrefersForwardCandidate`）。
     * [excludedPosition] 用于非预览阶段排除正在拖动的源格位。
     */
    internal fun positionAt(
        x: Float,
        y: Float,
        directionX: Float = 0f,
        directionY: Float = 0f,
        excludedPosition: Int = -1,
    ): Int {
        val geometry = currentGeometryOrNull() as? NativeHiveGeometry ?: return -1
        val zoom = geometry.zoom
        val pitch = geometry.pitchPx
        if (geometry.itemCount == 0 || zoom <= 0f || pitch <= 0f) return -1
        if (!x.isFinite() || !y.isFinite()) return -1
        val rowPitch = HIVE_ROW_RATIO * pitch
        if (rowPitch <= 0f) return -1
        // 反解：屏幕坐标 → 未缩放几何坐标 → 轴向浮点坐标。
        val gx = (x - width / 2f) / zoom - geometry.panX
        val gy = (y - height / 2f) / zoom - geometry.panY
        val approximateR = gy / rowPitch
        val approximateQ = gx / pitch - approximateR / 2f
        var cubeX = approximateQ
        var cubeZ = approximateR
        var cubeY = -cubeX - cubeZ
        var roundedX = cubeX.roundToInt()
        var roundedY = cubeY.roundToInt()
        var roundedZ = cubeZ.roundToInt()
        val diffX = abs(roundedX - cubeX)
        val diffY = abs(roundedY - cubeY)
        val diffZ = abs(roundedZ - cubeZ)
        if (diffX > diffY && diffX > diffZ) {
            roundedX = -roundedY - roundedZ
        } else if (diffY > diffZ) {
            roundedY = -roundedX - roundedZ
        } else {
            roundedZ = -roundedX - roundedY
        }

        var bestPosition = -1
        var bestDistance = Float.MAX_VALUE
        var bestCenterX = 0f
        var bestCenterY = 0f
        fun consider(position: Int) {
            if (position < 0 || position == excludedPosition) return
            val placement = geometry.placements[position]
            val centerX = width / 2f + (placement.centerX + geometry.panX) * zoom
            val centerY = height / 2f + (placement.centerY + geometry.panY) * zoom
            val distance = hypot(x - centerX, y - centerY)
            if (
                bestPosition < 0 ||
                distance < bestDistance ||
                nativeReorderTiePrefersForwardCandidate(
                    candidateDistance = distance,
                    bestDistance = bestDistance,
                    candidateCenterX = centerX,
                    candidateCenterY = centerY,
                    bestCenterX = bestCenterX,
                    bestCenterY = bestCenterY,
                    directionX = directionX,
                    directionY = directionY,
                )
            ) {
                bestPosition = position
                bestDistance = distance
                bestCenterX = centerX
                bestCenterY = centerY
            }
        }

        var offset = 0
        while (offset < HIVE_PROBE_OFFSETS.size) {
            consider(
                geometry.positionAtAxial(
                    roundedX + HIVE_PROBE_OFFSETS[offset],
                    roundedZ + HIVE_PROBE_OFFSETS[offset + 1],
                ),
            )
            offset += 2
        }
        if (bestPosition < 0) {
            // 触点在盘外（角落、越界拖动）：退回一次线性扫描，语义与旧的子项扫描一致。
            for (position in 0 until geometry.itemCount) consider(position)
        }
        return bestPosition
    }

    override fun hasSameGeometryConfig(
        config: NativeAppListConfig,
    ): Boolean =
        geometryIconSize == config.iconSizePx.toFloat() &&
            geometryFisheyeEnabled == config.fisheyeEnabled &&
            geometryFisheyeStrength == config.fisheyeStrength

    override fun rememberGeometryConfig(config: NativeAppListConfig) {
        geometryIconSize = config.iconSizePx.toFloat()
        geometryFisheyeEnabled = config.fisheyeEnabled
        geometryFisheyeStrength = config.fisheyeStrength
    }

    override fun createGeometry(
        itemCount: Int,
        viewportWidthPx: Int,
        viewportHeightPx: Int,
        config: NativeAppListConfig,
    ): NativeAppGridGeometry = NativeHiveGeometry.create(
        itemCount = itemCount,
        viewportWidthPx = viewportWidthPx,
        viewportHeightPx = viewportHeightPx,
        iconSizePx = config.iconSizePx.toFloat(),
        zoom = renderedZoom,
    )

    override fun onLayoutChildren(recycler: RecyclerView.Recycler, state: RecyclerView.State) {
        // 装 / 卸应用会改 itemCount，盘心按新包围盒重算，所有格位的相对坐标随之改变。
        // 不锚定的话整张盘会平移半格。先在旧布局里记住屏内最靠近中心的那一项，布局
        // 完成后把 pan 调到让它回到原来的屏幕位置。
        val anchor = captureItemAnchorOnCountChange(state.itemCount)
        super.onLayoutChildren(recycler, state)
        val geometry = currentGeometryOrNull() as? NativeHiveGeometry ?: return
        // 几何实例是重建出来的（配置/视口/应用数量变了），它的 pan 从 0 开始；交互
        // 状态留在这个 LayoutManager 上，所以重排之后要装回去 —— 否则拖动到一半
        // 改设置、换表盘，盘面会瞬间弹回中心。
        val anchoredPan = anchor?.let { resolveAnchorPan(it, geometry) }
        geometry.setPan(
            (anchoredPan?.get(0) ?: renderedPanX)
                .coerceIn(-geometry.maxPanX, geometry.maxPanX),
            (anchoredPan?.get(1) ?: renderedPanY)
                .coerceIn(-geometry.maxPanY, geometry.maxPanY),
        )
        // 缩放是重新布局而不是等比位移，两轴位移量都不一样，不能走 offsetChildren。
        renderedZoom = geometry.zoom
        relayoutAllChildren(geometry)
    }

    private data class ItemAnchor2D(
        val stableId: Long,
        val screenX: Float,
        val screenY: Float,
    )

    /**
     * itemCount 变化时，取屏内离视口中心最近、且有 stable id 的子项作为二维锚点。
     * 数量没变、没有稳定 id、或首帧没有子项时返回 null，走原来的 pan 保留逻辑。
     */
    private fun captureItemAnchorOnCountChange(itemCount: Int): ItemAnchor2D? {
        val previous = currentGeometryOrNull() as? NativeHiveGeometry ?: return null
        if (previous.itemCount <= 0 || previous.itemCount == itemCount) return null
        val recyclerView = attachedRecyclerViewOrNull() ?: return null
        val adapter = recyclerView.adapter ?: return null
        if (!adapter.hasStableIds() || childCount == 0) return null
        val viewportCenterX = width / 2f
        val viewportCenterY = height / 2f
        var bestView: View? = null
        var bestX = 0f
        var bestY = 0f
        var bestDistance = Float.MAX_VALUE
        for (index in 0 until childCount) {
            val child = getChildAt(index) ?: continue
            if (child.visibility != View.VISIBLE) continue
            val row = child as? NativeAppListRowView
            val centerX = row?.iconCenterXInParentForHitTest()
                ?: (getDecoratedLeft(child) + getDecoratedMeasuredWidth(child) / 2f)
            val centerY = row?.iconCenterYInParentForHitTest()
                ?: (getDecoratedTop(child) + getDecoratedMeasuredHeight(child) / 2f)
            val dx = centerX - viewportCenterX
            val dy = centerY - viewportCenterY
            val distance = dx * dx + dy * dy
            if (distance < bestDistance) {
                bestDistance = distance
                bestView = child
                bestX = centerX
                bestY = centerY
            }
        }
        val anchored = bestView ?: return null
        val stableId = recyclerView.getChildViewHolder(anchored).itemId
        if (stableId == RecyclerView.NO_ID) return null
        return ItemAnchor2D(stableId, bestX, bestY)
    }

    /** 让锚点项在新几何里回到原屏幕位置所需的 pan；锚点已被删除时返回 null。 */
    private fun resolveAnchorPan(
        anchor: ItemAnchor2D,
        geometry: NativeHiveGeometry,
    ): FloatArray? {
        val recyclerView = attachedRecyclerViewOrNull() ?: return null
        val adapter = recyclerView.adapter ?: return null
        var position = -1
        var index = 0
        while (index < adapter.itemCount) {
            if (adapter.getItemId(index) == anchor.stableId) {
                position = index
                break
            }
            index++
        }
        if (position !in 0 until geometry.itemCount) return null
        val zoom = geometry.zoom
        if (zoom <= 0f) return null
        val placement = geometry.placements[position]
        return floatArrayOf(
            (anchor.screenX - geometry.viewportWidthPx / 2f) / zoom - placement.centerX,
            (anchor.screenY - geometry.viewportHeightPx / 2f) / zoom - placement.centerY,
        )
    }

    override fun canScrollHorizontally(): Boolean = true

    /**
     * 手指横向拖动。RecyclerView 只在 `canScrollHorizontally()` 为真时才会把横向
     * 位移送到这里；抽屉外层没有横向 Pager（应用列表整页是一个 AndroidView），
     * 所以不会抢手势。
     */
    override fun scrollHorizontallyBy(
        dx: Int,
        recycler: RecyclerView.Recycler,
        state: RecyclerView.State,
    ): Int {
        if (dx == 0 || state.itemCount == 0) return 0
        abortHiveAnimation()
        val geometry = ensureGeometry(state.itemCount) as? NativeHiveGeometry ?: return 0
        if (!geometry.panHasRoom()) return 0
        val before = geometry.panX
        // dx 是屏幕像素，pan 是未缩放的单位：放大后同样一段手指位移只该挪更少的格。
        applyPan(
            geometry,
            withDragResistance(before - dx / geometry.zoom, -geometry.maxPanX, geometry.maxPanX),
            geometry.panY,
            applyVisuals = false,
        )
        val consumed = ((before - geometry.panX) * geometry.zoom).roundToInt()
        if (consumed != 0) pendingScrollVisuals = true
        return consumed
    }

    override fun scrollVerticallyBy(
        dy: Int,
        recycler: RecyclerView.Recycler,
        state: RecyclerView.State,
    ): Int {
        if (dy == 0 || state.itemCount == 0) return 0
        abortHiveAnimation()
        val geometry = ensureGeometry(state.itemCount) as? NativeHiveGeometry ?: return 0
        if (!geometry.panHasRoom()) return 0
        val before = geometry.panY
        applyPan(
            geometry,
            geometry.panX,
            withDragResistance(before - dy / geometry.zoom, -geometry.maxPanY, geometry.maxPanY),
            applyVisuals = false,
        )
        val consumed = ((before - geometry.panY) * geometry.zoom).roundToInt()
        if (consumed != 0) pendingScrollVisuals = true
        return consumed
    }

    /**
     * 两轴滚动都结束之后，统一按最终 pan 重算一遍子项视觉。
     *
     * RecyclerView 在一次 `scrollByInternal` 里先横向、后纵向，全部消费完才派发
     * `OnScrollListener.onScrolled`，这里挂一个内部监听器收这一次回调。
     * 只有真的消费了位移才会置位（`consumed != 0` 时必然派发），所以不会留下
     * 「推迟了却没执行」的悬挂状态；惯性、回弹、表冠这些不经过两轴分发的路径
     * 仍在 [applyPan] 里当场重算。
     */
    private val scrollVisualsListener = object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
            if (!pendingScrollVisuals) return
            pendingScrollVisuals = false
            val geometry = currentGeometryOrNull() as? NativeHiveGeometry ?: return
            applyChildVisuals(geometry, configProvider())
        }
    }

    /** 把 [position] 那一格挪到视口中心。搜索定位、无障碍 focus 都走这里。 */
    override fun scrollToPosition(position: Int) {
        if (position < 0) return
        val geometry = currentGeometryOrNull() as? NativeHiveGeometry
        if (geometry == null || geometry.itemCount == 0) {
            super.scrollToPosition(position)
            return
        }
        val target = geometry.placements[position.coerceIn(0, geometry.itemCount - 1)]
        animatePanTo(
            geometry,
            (-target.centerX).coerceIn(-geometry.maxPanX, geometry.maxPanX),
            (-target.centerY).coerceIn(-geometry.maxPanY, geometry.maxPanY),
        )
    }

    /**
     * 表冠：纵向平移视野。
     *
     * 与参考实现一致 —— 表冠**不**驱动缩放、也不逐格跳转。蜂窝是一张二维的盘，
     * 表冠只有一个轴，那就只负责「上下看」，横向交给手指。真正的语义对齐普通列表：
     * 卷一格，内容走同样多。
     *
     * 返回 false 表示「这张盘根本不需要滚动」，让事件冒泡回外层。
     */
    fun onRotaryScroll(deltaPixels: Int): Boolean {
        if (deltaPixels == 0) return false
        val geometry = currentGeometryOrNull() as? NativeHiveGeometry ?: return false
        if (geometry.itemCount == 0 || !geometry.panHasRoom()) return false
        // deltaPixels 与 scrollBy 的 dy 同号：正数表示内容上移，也就是 panY 减小。
        val targetY = (geometry.panY - deltaPixels).coerceIn(-geometry.maxPanY, geometry.maxPanY)
        if (abs(targetY - geometry.panY) < 0.5f) return true
        animatePanTo(geometry, geometry.panX, targetY)
        return true
    }

    /**
     * 双指捏合的一步。
     *
     * `focusX/focusY` 是两指中点在 RecyclerView 里的坐标；缩放锚点必须是它，而不是
     * 屏幕中心 —— 手指按住哪个区域，那个区域就该原地放大（见 [hivePinchPan]）。
     *
     * 缩放本身不重建几何：`pitch` 与 `iconSizePx` 都不动，只改 [NativeHiveGeometry.zoom]，
     * 然后把已 attach 的子项按新坐标重排一遍。改 `iconSizePx` 再 `markGeometryDirty()`
     * 会让间距一起变，盘面在捏合时「重排」，那是换布局不是缩放。
     *
     * 返回 false 表示这次捏合没有意义（空列表 / 几何还没建好），事件留给外层。
     */
    fun pinchBy(scaleFactor: Float, focusX: Float, focusY: Float): Boolean {
        if (!scaleFactor.isFinite() || scaleFactor <= 0f) return false
        if (width <= 0 || height <= 0) return false
        val geometry = currentGeometryOrNull() as? NativeHiveGeometry ?: return false
        if (geometry.itemCount == 0) return false
        abortHiveAnimation()
        val from = geometry.zoom
        // 幂次 < 1：手指捏合的原始比例会被压缩一点，微调更好控。
        val to = hiveZoomResisted(from * scaleFactor.pow(HIVE_ZOOM_RATE))
        if (abs(to - from) < 1e-4f) return true
        val anchorX = focusX - width / 2f
        val anchorY = focusY - height / 2f
        val targetX = hivePinchPan(geometry.panX, anchorX, from, to)
        val targetY = hivePinchPan(geometry.panY, anchorY, from, to)
        geometry.setZoom(to)
        geometry.setPan(
            targetX.coerceIn(-geometry.maxPanX, geometry.maxPanX),
            targetY.coerceIn(-geometry.maxPanY, geometry.maxPanY),
        )
        relayoutAllChildren(geometry)
        return true
    }

    /**
     * 双指松开：把缩放（可能因阻力停在区间外）弹回 [HIVE_MIN_ZOOM] ~ [HIVE_MAX_ZOOM]。
     *
     * 平移在捏合过程中已经按新边界钳过，所以这里只动缩放；缩小的每一帧都会重新收一次
     * 平移边界，盘不会留下「缩回去了但还偏在外面」的状态。
     */
    fun endPinch() {
        val geometry = currentGeometryOrNull() as? NativeHiveGeometry ?: return
        if (geometry.itemCount == 0) return
        val target = geometry.zoom.coerceIn(HIVE_MIN_ZOOM, HIVE_MAX_ZOOM)
        val delta = abs(target - geometry.zoom)
        if (delta < 0.002f) {
            applyZoom(geometry, target)
            return
        }
        val duration = HIVE_ZOOM_ANIM_MIN_MS +
            (min(1f, delta / 0.9f) * HIVE_ZOOM_ANIM_EXTRA_MS).roundToInt()
        zoomAnimation = ZoomAnimation(
            from = geometry.zoom,
            to = target,
            startUptimeMs = SystemClock.uptimeMillis(),
            durationMs = duration,
        )
        scheduleFrame()
    }

    /**
     * 甩动惯性。由 [NativeAppListView.fling] 转发进来 —— 不用 RecyclerView 自带的
     * ViewFlinger：它按一维 extent 判断该不该停，二维盘面没有可用的 extent。
     */
    fun fling(velocityX: Int, velocityY: Int): Boolean {
        val recyclerView = attachedRecyclerViewOrNull() ?: return false
        val geometry = currentGeometryOrNull() as? NativeHiveGeometry ?: return false
        if (geometry.itemCount == 0 || !geometry.panHasRoom()) return false
        val scroller = obtainScroller(recyclerView)
        scroller.abortAnimation()
        flingStartedForGesture = true
        val bleed = (geometry.iconSizePx * HIVE_FLING_OVERSCROLL_RATIO).roundToInt()
            .coerceAtLeast(1)
        // RecyclerView 传进来的是「内容移动速度」（与 scrollBy 的 dx/dy 同号），
        // 而 scroller 驱动的是 pan —— 两者反向。「内容上移」=「panY 减小」。
        // 速度是屏幕像素、pan 是未缩放单位，所以还要除以 zoom。
        scroller.fling(
            geometry.panX.roundToInt(),
            geometry.panY.roundToInt(),
            (-velocityX / geometry.zoom).roundToInt(),
            (-velocityY / geometry.zoom).roundToInt(),
            (-geometry.maxPanX).roundToInt(),
            geometry.maxPanX.roundToInt(),
            (-geometry.maxPanY).roundToInt(),
            geometry.maxPanY.roundToInt(),
            bleed,
            bleed,
        )
        scheduleFrame()
        return true
    }

    /**
     * 松手：越界时弹回。速度够快的情况会先走 [fling]（RecyclerView 在 UP 之后调），
     * 由调用方用 [markGestureSettled] 决定是否还要调这里。
     */
    fun settle() {
        val recyclerView = attachedRecyclerViewOrNull() ?: return
        val geometry = currentGeometryOrNull() as? NativeHiveGeometry ?: return
        if (geometry.itemCount == 0) return
        val targetX = geometry.panX.coerceIn(-geometry.maxPanX, geometry.maxPanX)
        val targetY = geometry.panY.coerceIn(-geometry.maxPanY, geometry.maxPanY)
        if (
            abs(targetX - geometry.panX) < 0.5f && abs(targetY - geometry.panY) < 0.5f
        ) {
            return
        }
        val scroller = obtainScroller(recyclerView)
        scroller.abortAnimation()
        scroller.springBack(
            geometry.panX.roundToInt(),
            geometry.panY.roundToInt(),
            (-geometry.maxPanX).roundToInt(),
            geometry.maxPanX.roundToInt(),
            (-geometry.maxPanY).roundToInt(),
            geometry.maxPanY.roundToInt(),
        )
        scheduleFrame()
    }

    /** 新的一次手势开始：按住时应当立刻停住惯性。 */
    fun onGestureDown() {
        flingStartedForGesture = false
        abortHiveAnimation()
    }

    /** 上一次手势是否已经交给了 `fling`（避免 UP 时再补一次回弹动画）。 */
    fun consumedByFling(): Boolean = flingStartedForGesture

    private fun animatePanTo(geometry: NativeHiveGeometry, targetX: Float, targetY: Float) {
        val recyclerView = attachedRecyclerViewOrNull()
        if (recyclerView == null) {
            applyPan(geometry, targetX, targetY)
            return
        }
        val scroller = obtainScroller(recyclerView)
        scroller.abortAnimation()
        val dx = (targetX - geometry.panX).roundToInt()
        val dy = (targetY - geometry.panY).roundToInt()
        if (dx == 0 && dy == 0) return
        scroller.startScroll(
            geometry.panX.roundToInt(),
            geometry.panY.roundToInt(),
            dx,
            dy,
            HIVE_ROTARY_ANIM_MS,
        )
        scheduleFrame()
    }

    private fun obtainScroller(recyclerView: RecyclerView): OverScroller {
        val existing = scroller
        if (existing != null) return existing
        val created = OverScroller(recyclerView.context).apply {
            setFriction(ViewConfiguration.getScrollFriction() * HIVE_FLING_FRICTION_SCALE)
        }
        scroller = created
        return created
    }

    private fun scheduleFrame() {
        if (framePosted) return
        val recyclerView = attachedRecyclerViewOrNull() ?: return
        framePosted = true
        recyclerView.postOnAnimation(frameRunnable)
    }

    /** 测试钩子：Robolectric 的 Choreographer 不保证按真实帧率回调，直接驱动一帧。 */
    internal fun runFrameForTest() = runFrame()

    private fun runFrame() {
        framePosted = false
        val geometry = currentGeometryOrNull() as? NativeHiveGeometry ?: return
        var pending = false
        // 缩放回弹与平移惯性可以同时存在（捏合结束、盘面恰好还有惯性），各推各的。
        zoomAnimation?.let { animation ->
            val elapsed = (SystemClock.uptimeMillis() - animation.startUptimeMs)
                .coerceAtLeast(0L)
            val progress = (elapsed.toFloat() / animation.durationMs).coerceIn(0f, 1f)
            // smoothstep：两端速度为 0，回弹不会「啪」地停住。
            val eased = progress * progress * (3f - 2f * progress)
            applyZoom(geometry, animation.from + (animation.to - animation.from) * eased)
            if (progress < 1f) {
                pending = true
            } else {
                applyZoom(geometry, animation.to)
                zoomAnimation = null
            }
        }
        val scroller = scroller
        if (scroller != null && scroller.computeScrollOffset()) {
            applyPan(geometry, scroller.currX.toFloat(), scroller.currY.toFloat())
            if (!scroller.isFinished) pending = true
        }
        if (pending) {
            scheduleFrame()
            return
        }
        // 少数平台在 fling 越界后不会自己弹回，这里兜一次。
        val targetX = geometry.panX.coerceIn(-geometry.maxPanX, geometry.maxPanX)
        val targetY = geometry.panY.coerceIn(-geometry.maxPanY, geometry.maxPanY)
        if (abs(targetX - geometry.panX) > 0.5f || abs(targetY - geometry.panY) > 0.5f) {
            val overscroller = scroller ?: obtainScroller(attachedRecyclerViewOrNull() ?: return)
            overscroller.springBack(
                geometry.panX.roundToInt(),
                geometry.panY.roundToInt(),
                (-geometry.maxPanX).roundToInt(),
                geometry.maxPanX.roundToInt(),
                (-geometry.maxPanY).roundToInt(),
                geometry.maxPanY.roundToInt(),
            )
            scheduleFrame()
        }
    }

    private fun abortHiveAnimation() {
        scroller?.abortAnimation()
        zoomAnimation = null
        if (framePosted) {
            attachedRecyclerViewOrNull()?.removeCallbacks(frameRunnable)
            framePosted = false
        }
    }

    /** 越界部分只跟一部分位移，松手再弹回。 */
    private fun withDragResistance(value: Float, min: Float, max: Float): Float = when {
        value < min -> min + (value - min) * HIVE_DRAG_RESISTANCE
        value > max -> max + (value - max) * HIVE_DRAG_RESISTANCE
        else -> value
    }

    private fun applyPan(
        geometry: NativeHiveGeometry,
        targetX: Float,
        targetY: Float,
        applyVisuals: Boolean = true,
    ) {
        geometry.setPan(targetX, targetY)
        // 位移是屏幕像素、pan 是未缩放单位：差多少像素要乘 zoom 才是子 View 该挪的距离。
        val zoom = geometry.zoom
        val dx = ((targetX - renderedPanX) * zoom).roundToInt()
        val dy = ((targetY - renderedPanY) * zoom).roundToInt()
        if (dx == 0 && dy == 0) return
        if (dx != 0) offsetChildrenHorizontal(dx)
        if (dy != 0) offsetChildrenVertical(dy)
        // 用实际挪过的像素反推 pan：亚像素部分留到下一帧补，盘心不会长距离拖动后偏移。
        renderedPanX += dx / zoom
        renderedPanY += dy / zoom
        if (applyVisuals) applyChildVisuals(geometry, configProvider())
    }

    /**
     * 缩放变化后按新坐标重排所有已 attach 的子项。
     *
     * 缩放不能像平移那样 `offsetChildren`：它改的是「每个子项离盘心多远」，各子项
     * 位移量不同（越靠外挪得越多）。所以这里直接按几何重排 —— 只 `layout` 不
     * `measure`，尺寸没变，170 个子项一次全排也在亚毫秒级。
     */
    private fun relayoutAllChildren(geometry: NativeHiveGeometry) {
        val scrollOffset = currentRenderedScrollOffsetPx()
        for (index in 0 until childCount) {
            val child = getChildAt(index) ?: continue
            val position = getPosition(child)
            if (position == RecyclerView.NO_POSITION) continue
            val width = getDecoratedMeasuredWidth(child)
            val height = getDecoratedMeasuredHeight(child)
            val left = (geometry.centerX(position) - width / 2f).roundToInt()
            val top = (geometry.screenCenterY(position, scrollOffset) - height / 2f).roundToInt()
            layoutDecoratedWithMargins(child, left, top, left + width, top + height)
        }
        renderedPanX = geometry.panX
        renderedPanY = geometry.panY
        renderedZoom = geometry.zoom
        applyChildVisuals(geometry, configProvider())
    }

    /** 只改缩放，顺带按新边界收一次平移；重排由 [relayoutAllChildren] 完成。 */
    private fun applyZoom(geometry: NativeHiveGeometry, target: Float) {
        val next = target.takeIf { it.isFinite() && it > 0f } ?: return
        if (abs(next - geometry.zoom) < 1e-4f) return
        geometry.setZoom(next)
        // 放大时边界变宽、缩小时变窄；缩小时原本合法的平移可能已经在界外，这里收回来。
        geometry.setPan(
            geometry.panX.coerceIn(-geometry.maxPanX, geometry.maxPanX),
            geometry.panY.coerceIn(-geometry.maxPanY, geometry.maxPanY),
        )
        renderedZoom = next
        relayoutAllChildren(geometry)
    }

    override fun onAttachedToWindow(view: RecyclerView) {
        super.onAttachedToWindow(view)
        // 重复 attach 时避免同一实例被注册两次。
        view.removeOnScrollListener(scrollVisualsListener)
        view.addOnScrollListener(scrollVisualsListener)
    }

    override fun onDetachedFromWindow(view: RecyclerView, recycler: RecyclerView.Recycler) {
        view.removeOnScrollListener(scrollVisualsListener)
        abortHiveAnimation()
        scroller = null
        super.onDetachedFromWindow(view, recycler)
    }

    override fun layoutChild(
        child: View,
        geometry: NativeAppGridGeometry,
        position: Int,
        config: NativeAppListConfig,
    ) {
        val hive = geometry as NativeHiveGeometry
        val size = hive.layoutSizePx()
        val layoutParams = child.layoutParams as RecyclerView.LayoutParams
        layoutParams.width = size
        layoutParams.height = size
        measureChildWithMargins(child, 0, 0)
        val centerX = hive.centerX(position)
        val centerY = hive.screenCenterY(position, currentRenderedScrollOffsetPx())
        val left = (centerX - getDecoratedMeasuredWidth(child) / 2f).roundToInt()
        val top = (centerY - getDecoratedMeasuredHeight(child) / 2f).roundToInt()
        layoutDecoratedWithMargins(
            child,
            left,
            top,
            left + getDecoratedMeasuredWidth(child),
            top + getDecoratedMeasuredHeight(child),
        )
    }

    override fun applyChildVisuals(
        geometry: NativeAppGridGeometry,
        config: NativeAppListConfig,
    ) {
        val hive = geometry as NativeHiveGeometry
        // 屏幕外的子项置 INVISIBLE：RecyclerView 不会因为 INVISIBLE 而重排，但绘制
        // 会被整个跳过。170 个应用全量 attach 时，这是保住帧率的关键一步。
        // 余量也要乘 zoom：放大后的图标半径更大，贴边那一圈不能按原尺寸判出屏。
        val cullMargin = hive.iconSizePx * hive.zoom * HIVE_CULL_MARGIN_RATIO
        for (index in 0 until childCount) {
            val child = requireNotNull(getChildAt(index))
            val row = child as? NativeAppListRowView
            // 只读布局值（decorated 边界 + 拖拽 / 下拉位移）。读 scale/translation 之后的
            // 值会把鱼眼喂回自己，形成帧率级自反馈环（与星环、心流同一条铁律）。
            val positionTranslationX =
                row?.positionTranslationXWithoutPreviewOrFlow() ?: child.translationX
            val positionTranslationY =
                row?.positionTranslationYWithoutPreviewOrFlow() ?: child.translationY
            val centerX = getDecoratedLeft(child) + getDecoratedMeasuredWidth(child) / 2f +
                positionTranslationX
            val centerY = getDecoratedTop(child) + getDecoratedMeasuredHeight(child) / 2f +
                positionTranslationY
            val onScreen = centerX > -cullMargin && centerX < width + cullMargin &&
                centerY > -cullMargin && centerY < height + cullMargin
            child.visibility = if (onScreen) View.VISIBLE else View.INVISIBLE
            if (!onScreen) continue
            val visual = nativeHiveChildVisual(
                centerX = centerX,
                centerY = centerY,
                viewportWidth = width.toFloat(),
                viewportHeight = height.toFloat(),
                config = config,
                output = childVisualScratch,
            )
            if (row != null) {
                row.setFlowTranslation(visual.translationX, visual.translationY)
                // 缩放是两层相乘：视口缩放（整张盘多大）与径向鱼眼（离屏幕中心多远）。
                row.setVisualScale(visual.scale * hive.zoom)
            } else {
                child.translationX = visual.translationX
                child.translationY = visual.translationY
                child.scaleX = visual.scale * hive.zoom
                child.scaleY = visual.scale * hive.zoom
            }
            child.alpha = visual.alpha
        }
    }
}

/** 剔除余量，按图标边长的比例。半格左右，避免边缘格在进出时闪。 */
internal const val HIVE_CULL_MARGIN_RATIO: Float = 1.5f

/**
 * 反查命中要探的轴向偏移：0~2 圈共 19 个格（含中心），每两个一组 `(q, r)`。
 * 预先展开成数组，拖动时每次 MOVE 不用再生成环坐标列表。
 */
private val HIVE_PROBE_OFFSETS: IntArray = (0..2)
    .flatMap { ringCoordinates(it) }
    .flatMap { (q, r) -> listOf(q, r) }
    .toIntArray()
