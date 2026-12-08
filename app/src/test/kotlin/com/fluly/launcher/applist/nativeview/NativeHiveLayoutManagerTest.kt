package com.fluly.launcher.applist.nativeview

import android.app.Activity
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import kotlin.math.abs

/**
 * 环状蜂窝的交互内核：二维平移、越界阻力、回弹、表冠与惯性。
 *
 * 几何本身在 [NativeHiveGeometryTest] 里测；这里只关心「输入怎么变成 pan」。
 * 用 Robolectric 跑真实的 RecyclerView，因为平移完全建立在
 * `offsetChildrenHorizontal/Vertical` 之上 —— 纯逻辑单测验证不到那一层。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w466dp-h466dp-mdpi")
class NativeHiveLayoutManagerTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun buildList(itemCount: Int = 37): Pair<RecyclerView, NativeHiveLayoutManager> {
        val config = NativeAppListConfig(
            presentation = NativeAppListPresentation.HIVE,
            iconSizePx = 100,
        )
        val layoutManager = NativeHiveLayoutManager { config }
        val recyclerView = RecyclerView(context).apply {
            this.layoutManager = layoutManager
            adapter = FakeAdapter(itemCount)
        }
        // 必须真的挂到窗口上：LayoutManager 的 attachedRecyclerView 只在
        // onAttachedToWindow 里赋值，而惯性/回弹都要靠它 postOnAnimation。
        activity.setContentView(recyclerView)
        recyclerView.measure(
            View.MeasureSpec.makeMeasureSpec(466, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(466, View.MeasureSpec.EXACTLY),
        )
        recyclerView.layout(0, 0, 466, 466)
        lastList = recyclerView
        return recyclerView to layoutManager
    }

    private val activity: Activity by lazy {
        Robolectric.buildActivity(Activity::class.java).setup().get()
    }

    private var lastList: RecyclerView? = null

    @After
    fun detachLists() {
        // 惯性/回弹挂在 OverScroller + postOnAnimation 上；摘掉 LayoutManager 会
        // 走到 onDetachedFromWindow 的 abort，避免帧回调漏到下一个用例。
        lastList?.layoutManager = null
        lastList = null
    }

    /**
     * 手动驱动动画帧：OverScroller 按 `uptimeMillis` 采样，Robolectric 的
     * Choreographer 又不保证按真实帧率回调，所以直接推进时钟 + 跑一帧。
     */
    private fun advance(millis: Long, layoutManager: NativeHiveLayoutManager) {
        val step = 16L
        var remaining = millis
        while (remaining > 0) {
            val delta = minOf(step, remaining)
            ShadowSystemClock.advanceBy(Duration.ofMillis(delta))
            layoutManager.runFrameForTest()
            shadowOf(Looper.getMainLooper()).idle()
            remaining -= delta
        }
    }

    @Test
    fun diagonalScrollConsumesBothAxesInOneFrame() {
        val (recyclerView, layoutManager) = buildList()

        // 一次 scrollBy 同时带 dx 与 dy：RecyclerView 会先后调横向、纵向滚动，
        // 视觉统一推迟到 onScrolled 补算，但两轴的 pan 都必须当场生效。
        recyclerView.scrollBy(30, -50)

        assertEquals(-30f, layoutManager.panXForTest, 1f)
        assertEquals(50f, layoutManager.panYForTest, 1f)
    }

    @Test
    fun hiveAttachesEveryItemInAdapterOrder() {
        val (recyclerView, layoutManager) = buildList(itemCount = 170)

        // 环形蜂窝刻意让全部子项保持 attach（命中/焦点/TalkBack 都依赖真实 View）。
        // 填充是升序的，插入位置必须保持 adapter 顺序，否则绘制层级会乱。
        val attached = (0 until recyclerView.childCount)
            .map { recyclerView.getChildAdapterPosition(recyclerView.getChildAt(it)) }
        assertEquals(170, attached.size)
        assertEquals(attached.sorted(), attached)
        assertEquals(170, layoutManager.geometryForTest()?.itemCount ?: -1)
    }

    @Test
    fun hitTestResolvesNearestSlotFromGeometry() {
        val (_, layoutManager) = buildList(itemCount = 37)
        val center = FloatArray(2)

        // 每个格心附近都应命中它自己。
        for (position in listOf(0, 1, 5, 19, 36)) {
            assertTrue(layoutManager.slotCenterFor(position, center))
            assertEquals(
                "position=$position",
                position,
                layoutManager.positionAt(center[0] + 2f, center[1] - 2f),
            )
        }

        // 缩放 / 平移之后同一套反查仍然成立。
        assertTrue(layoutManager.pinchBy(1.25f, 233f, 233f))
        assertTrue(layoutManager.slotCenterFor(19, center))
        assertEquals(19, layoutManager.positionAt(center[0], center[1]))

        // 触点远在盘外时退回线性扫描，仍给出一个有效格位而不是 -1。
        assertTrue(layoutManager.positionAt(-5000f, -5000f) >= 0)

        // 排除源格位后不会再返回它。
        assertTrue(layoutManager.slotCenterFor(19, center))
        assertTrue(layoutManager.positionAt(center[0], center[1], excludedPosition = 19) != 19)
    }

    @Test
    fun installingAnItemKeepsTheVisibleDiscAnchored() {
        val (recyclerView, layoutManager) = buildList(itemCount = 37)
        recyclerView.itemAnimator = null
        recyclerView.scrollBy(0, -140)

        // 与 LM 捕获锚点时的口径一致：屏内可见、离视口中心最近的那一项。
        var anchorView: View? = null
        var anchorX = 0f
        var anchorY = 0f
        var best = Float.MAX_VALUE
        for (index in 0 until recyclerView.childCount) {
            val child = recyclerView.getChildAt(index)
            if (child.visibility != View.VISIBLE) continue
            val cx = child.left + child.width / 2f
            val cy = child.top + child.height / 2f
            val distance = (cx - 233f) * (cx - 233f) + (cy - 233f) * (cy - 233f)
            if (distance < best) {
                best = distance
                anchorView = child
                anchorX = cx
                anchorY = cy
            }
        }
        assertTrue("应至少有一个可见子项", anchorView != null)
        val anchorPosition = recyclerView.getChildAdapterPosition(requireNotNull(anchorView))
        assertTrue(anchorPosition >= 0)

        // 追加一个应用：itemCount 变化，包围盒重算，所有格位相对盘心都会平移。
        val adapter = recyclerView.adapter as FakeAdapter
        adapter.appendItem()
        recyclerView.measure(
            View.MeasureSpec.makeMeasureSpec(466, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(466, View.MeasureSpec.EXACTLY),
        )
        recyclerView.layout(0, 0, 466, 466)
        shadowOf(Looper.getMainLooper()).idle()

        val geometry = layoutManager.geometryForTest() as NativeHiveGeometry
        assertEquals(38, geometry.itemCount)
        // 锚点项必须留在原来的屏幕位置，而不是跟着新包围盒整体跳半格。
        assertEquals(anchorX, geometry.centerX(anchorPosition), 2f)
        assertEquals(anchorY, geometry.screenCenterY(anchorPosition, 0f), 2f)
    }

    @Test
    fun dragMovesTheDiscAndReportsWhatItConsumed() {
        val (recyclerView, layoutManager) = buildList()

        recyclerView.scrollBy(0, -50)
        assertEquals(50f, layoutManager.panYForTest, 1f)

        recyclerView.scrollBy(30, 0)
        assertEquals(-30f, layoutManager.panXForTest, 1f)
    }

    @Test
    fun draggingPastTheBoundFollowsAtThirtyFourPercent() {
        val (recyclerView, layoutManager) = buildList()

        // 一次拖到远超盘外：越界部分只跟 34%，不能硬钳死 —— 硬钳死的话「已经到底」
        // 和「这一下没推动」就分辨不出来。
        repeat(20) { recyclerView.scrollBy(0, -400) }

        val geometry = layoutManager.geometryForTest() as NativeHiveGeometry
        val exceeded = layoutManager.panYForTest
        assertTrue("panY=$exceeded maxPanY=${geometry.maxPanY}", exceeded > geometry.maxPanY)
        assertTrue(
            "panY=$exceeded 不该无限越界",
            exceeded < geometry.maxPanY + geometry.iconSizePx * 4f,
        )
    }

    @Test
    fun releasingOutsideTheBoundSpringsBackInside() {
        val (recyclerView, layoutManager) = buildList()

        repeat(20) { recyclerView.scrollBy(0, -400) }
        layoutManager.settle()
        advance(700, layoutManager)

        val geometry = layoutManager.geometryForTest() as NativeHiveGeometry
        assertEquals(geometry.maxPanY, layoutManager.panYForTest, 1.5f)
    }

    @Test
    fun rotaryPansVerticallyInsteadOfSteppingAFocus() {
        val (_, layoutManager) = buildList()

        // 表冠往下卷 = 内容上移 = panY 减小；与普通列表的滚动方向一致。
        assertTrue(layoutManager.onRotaryScroll(200))
        advance(500, layoutManager)

        assertTrue("panY=${layoutManager.panYForTest}", layoutManager.panYForTest < 0f)
    }

    @Test
    fun rotaryAtTheEdgeIsSwallowedWithoutMoving() {
        val (_, layoutManager) = buildList()

        // 一路卷到上边界。
        repeat(40) { layoutManager.onRotaryScroll(-400) }
        advance(600, layoutManager)
        val atEdge = layoutManager.panYForTest
        val geometry = layoutManager.geometryForTest() as NativeHiveGeometry
        assertEquals(geometry.maxPanY, atEdge, 1.5f)

        // 再往同一方向卷：事件吞掉（不冒泡给外层），但画面不动、也不该回弹。
        assertTrue(layoutManager.onRotaryScroll(-400))
        advance(600, layoutManager)
        assertEquals(atEdge, layoutManager.panYForTest, 1.5f)
    }

    @Test
    fun tinyClusterLetsTheWheelBubbleUp() {
        val (recyclerView, layoutManager) = buildList(itemCount = 7)

        // 7 个应用整张盘都在屏幕里 —— 不接管，事件留给外层。
        assertFalse(layoutManager.onRotaryScroll(200))
        recyclerView.scrollBy(0, -80)
        assertEquals(0f, layoutManager.panYForTest, 0.001f)
    }

    @Test
    fun hiveSlotCenterForResolvesTwoDimensionalRingPositions() {
        val (_, layoutManager) = buildList(itemCount = 7)
        val center = FloatArray(2)
        val first = FloatArray(2)
        val second = FloatArray(2)

        // 7 个应用恰好铺满环 0 + 环 1，包围盒对称，盘心那一格落在视口正中。
        assertTrue(layoutManager.slotCenterFor(0, center))
        assertEquals(233f, center[0], 0.5f)
        assertEquals(233f, center[1], 0.5f)

        // 环 1 的相邻两格在两个轴上都分开 —— 拖拽落点是真正的二维坐标，不是纵向近似。
        assertTrue(layoutManager.slotCenterFor(1, first))
        assertTrue(layoutManager.slotCenterFor(2, second))
        assertTrue(
            "dx=${abs(first[0] - second[0])} 该有横向分量",
            abs(first[0] - second[0]) > 1f,
        )
        assertTrue(
            "dy=${abs(first[1] - second[1])} 该有纵向分量",
            abs(first[1] - second[1]) > 1f,
        )

        // 越界位置拿不到槽心，调用方据此退回兜底估算。
        assertFalse(layoutManager.slotCenterFor(7, first))
    }

    @Test
    fun scrollToPositionCentresASlotThatFitsInThePanRange() {
        val (_, layoutManager) = buildList()

        // 环 1 的格子离盘心只有 130px，远在 209 的平移边界之内 —— 可以精确居中。
        layoutManager.scrollToPosition(6)
        advance(600, layoutManager)

        val geometry = layoutManager.geometryForTest() as NativeHiveGeometry
        assertEquals(geometry.viewportWidthPx / 2f, geometry.centerX(6), 2f)
        assertEquals(geometry.viewportHeightPx / 2f, geometry.screenCenterY(6, 0f), 2f)
    }

    @Test
    fun scrollToPositionStopsAtTheBoundForTheOuterRing() {
        val (_, layoutManager) = buildList()

        // 平移边界是「内容边缘贴到视口边缘」，不是「任意格推到正中心」：环 3 的顶点
        // 距盘心 338px，超过 209 的边界，所以只能尽量靠近。
        layoutManager.scrollToPosition(19)
        advance(600, layoutManager)

        val geometry = layoutManager.geometryForTest() as NativeHiveGeometry
        assertEquals(geometry.maxPanY, layoutManager.panYForTest, 2f)
        val y = geometry.screenCenterY(19, 0f)
        assertTrue("y=$y", y > 0f && y < geometry.viewportHeightPx)
    }

    @Test
    fun flingStartsAnInertialScroll() {
        val (_, layoutManager) = buildList()

        // RecyclerView 传的是内容速度：正 y = 内容上移。
        assertTrue(layoutManager.fling(0, 2400))
        advance(120, layoutManager)

        // 内容上移 = panY 减小。
        assertTrue("panY=${layoutManager.panYForTest}", layoutManager.panYForTest < 0f)
        assertTrue(layoutManager.consumedByFling())
    }

    @Test
    fun hoverCrownEventAbortsTheInertia() {
        val (_, layoutManager) = buildList()

        layoutManager.fling(0, 2400)
        advance(60, layoutManager)
        val midway = layoutManager.panYForTest
        layoutManager.onGestureDown()
        advance(400, layoutManager)

        assertEquals(midway, layoutManager.panYForTest, 1.5f)
        assertFalse(layoutManager.consumedByFling())
    }

    @Test
    fun pinchZoomsAroundTheFocusPixel() {
        val (_, layoutManager) = buildList()
        val geometry = layoutManager.geometryForTest() as NativeHiveGeometry
        val focusX = 330f
        val focusY = 180f
        val probe = 10
        val beforeX = geometry.centerX(probe)
        val beforeY = geometry.screenCenterY(probe, 0f)
        val zoomBefore = geometry.zoom

        assertTrue(layoutManager.pinchBy(1.35f, focusX, focusY))

        val zoomAfter = geometry.zoom
        assertTrue("zoom=$zoomAfter", zoomAfter > zoomBefore)
        // 焦点下那个像素不动：任何一格到焦点的距离只按 zoom 比例缩放。
        assertEquals(
            focusX + (beforeX - focusX) * (zoomAfter / zoomBefore),
            geometry.centerX(probe),
            1.5f,
        )
        assertEquals(
            focusY + (beforeY - focusY) * (zoomAfter / zoomBefore),
            geometry.screenCenterY(probe, 0f),
            1.5f,
        )
    }

    @Test
    fun pinchingOutShrinksTheBoundsAndPullsTheDiscBackInside() {
        val (recyclerView, layoutManager) = buildList()
        repeat(20) { recyclerView.scrollBy(0, -400) }
        val geometry = layoutManager.geometryForTest() as NativeHiveGeometry
        assertTrue("panY=${geometry.panY}", geometry.panY > geometry.maxPanY)

        assertTrue(layoutManager.pinchBy(0.5f, 233f, 233f))

        assertTrue("zoom=${geometry.zoom}", geometry.zoom < 1f)
        // 缩小后边界变窄，原本合法的平移可能已经在界外 —— 必须一起收回来。
        assertTrue(
            "panY=${geometry.panY} maxPanY=${geometry.maxPanY}",
            abs(geometry.panY) <= geometry.maxPanY + 0.5f,
        )
    }

    @Test
    fun endPinchSpringsBackIntoTheZoomRange() {
        val (_, layoutManager) = buildList()
        val geometry = layoutManager.geometryForTest() as NativeHiveGeometry

        // 一次很猛的放大：越界部分只跟 22%，仍会越过上限。
        layoutManager.pinchBy(2f, 233f, 233f)
        assertTrue("zoom=${geometry.zoom}", geometry.zoom > HIVE_MAX_ZOOM)

        layoutManager.endPinch()
        advance(500, layoutManager)

        assertEquals(HIVE_MAX_ZOOM, geometry.zoom, 0.01f)
        assertEquals(HIVE_MAX_ZOOM, layoutManager.zoomForTest, 0.01f)
    }

    @Test
    fun draggingWhileZoomedInKeepsOneToOneFingerTracking() {
        val (recyclerView, layoutManager) = buildList()
        assertTrue(layoutManager.pinchBy(1.5f, 233f, 233f))
        val zoom = (layoutManager.geometryForTest() as NativeHiveGeometry).zoom

        recyclerView.scrollBy(0, -40)

        // 盘面在屏幕上走了 40px；几何单位里只有 40 / zoom。
        assertEquals(40f / zoom, layoutManager.panYForTest, 1.5f)
    }

    private class FakeAdapter(private var count: Int) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        init {
            setHasStableIds(true)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
            object : RecyclerView.ViewHolder(View(parent.context)) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit

        override fun getItemCount(): Int = count

        override fun getItemId(position: Int): Long = position.toLong()

        fun appendItem() {
            count++
            notifyItemInserted(count - 1)
        }
    }
}
