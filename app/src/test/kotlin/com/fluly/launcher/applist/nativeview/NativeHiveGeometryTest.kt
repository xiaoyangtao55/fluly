package com.fluly.launcher.applist.nativeview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

class NativeHiveGeometryTest {

    @Test
    fun emptyListProducesNoPlacements() {
        val geometry = NativeHiveGeometry.create(
            itemCount = 0,
            viewportWidthPx = 466,
            viewportHeightPx = 466,
            iconSizePx = 100f,
        )

        assertEquals(0, geometry.itemCount)
        assertEquals(0f, geometry.minimumScrollOffsetPx, 0f)
        assertEquals(0f, geometry.maximumScrollOffsetPx, 0f)
    }

    @Test
    fun firstAppSitsAtCenterAndRingsFillOneSixTwelve() {
        val geometry = NativeHiveGeometry.create(
            itemCount = 19,
            viewportWidthPx = 466,
            viewportHeightPx = 466,
            iconSizePx = 100f,
        )

        val first = geometry.placements.first()
        assertEquals(0, first.ring)
        assertEquals(0f, first.centerX, 0.001f)
        assertEquals(0f, first.centerY, 0.001f)
        assertEquals(
            listOf(0, 1, 1, 1, 1, 1, 1),
            geometry.placements.take(7).map { it.ring },
        )
        assertEquals(1, geometry.placements.count { it.ring == 0 })
        assertEquals(6, geometry.placements.count { it.ring == 1 })
        assertEquals(12, geometry.placements.count { it.ring == 2 })
    }

    @Test
    fun everySlotHasAUniqueAxialCoordinate() {
        val geometry = NativeHiveGeometry.create(
            itemCount = 37,
            viewportWidthPx = 466,
            viewportHeightPx = 466,
            iconSizePx = 100f,
        )

        val coordinates = geometry.placements.map { it.q to it.r }
        assertEquals(coordinates.size, coordinates.toSet().size)
    }

    @Test
    fun neighboursSitExactlyOnePitchApart() {
        val geometry = NativeHiveGeometry.create(
            itemCount = 19,
            viewportWidthPx = 466,
            viewportHeightPx = 466,
            iconSizePx = 100f,
        )

        // 100 × 1.3 = 130 的间距，六条方向上处处相等。
        val pitch = geometry.pitchPx
        val nearest = geometry.placements.flatMapIndexed { index, a ->
            geometry.placements.drop(index + 1).map { b ->
                hypot((a.centerX - b.centerX).toDouble(), (a.centerY - b.centerY).toDouble())
            }
        }.minOrNull() ?: 0.0

        assertEquals(pitch.toDouble(), nearest, 0.01)
    }

    @Test
    fun everyLayoutKeepsTheConfiguredIconSize() {
        // 图标尺寸不再随应用数量压缩。曾经试过「反解图标把整张盘塞进屏幕」，结果是
        // 应用一多图标就缩成点阵，而「全可见」又让平移没有余地 —— 表冠和拖动都成了
        // 空操作。现在盘按设置尺寸铺开，看不到的部分靠平移去够。
        listOf(1, 7, 19, 37, 61, 127, 170, 400).forEach { count ->
            val geometry = NativeHiveGeometry.create(
                itemCount = count,
                viewportWidthPx = 466,
                viewportHeightPx = 466,
                iconSizePx = 100f,
            )
            assertEquals("count=$count icon", 100f, geometry.iconSizePx, 0.0001f)
            assertEquals("count=$count pitch", 130f, geometry.pitchPx, 0.0001f)
        }
    }

    @Test
    fun tinyClustersDoNotPanAtAll() {
        // 7 个应用只占两环（半径 130 + 半图标 50 = 180 < 233），整张盘都在屏幕里，
        // 平移没有意义 —— 拖动与表冠都应当直接放手。
        val geometry = NativeHiveGeometry.create(
            itemCount = 7,
            viewportWidthPx = 466,
            viewportHeightPx = 466,
            iconSizePx = 100f,
        )

        // 边界里还带着半个多图标的余量，所以 maxPan 可能是几像素；判据是「内容没溢出」。
        assertFalse(geometry.panHasRoom())
    }

    @Test
    fun panRangeCoversTheOverflowPlusHalfAnIcon() {
        // 边界 = 内容比视口宽出来的那一半 + 半个多图标，让最外一圈能拖到接近屏心。
        val geometry = NativeHiveGeometry.create(
            itemCount = 61,
            viewportWidthPx = 466,
            viewportHeightPx = 466,
            iconSizePx = 100f,
        )

        val expectedX = (geometry.contentWidthPx - 466f) / 2f + 100f * HIVE_PAN_BLEED_RATIO
        assertEquals(expectedX, geometry.maxPanX, 0.0001f)
        assertTrue("maxPanX=${geometry.maxPanX}", geometry.maxPanX > 0f)
        assertTrue(geometry.panHasRoom())
    }

    @Test
    fun unfinishedOuterRingStillCentresTheCluster() {
        // 170 个应用的第 7 环只铺了 43 格，盘不再中心对称。盘心必须取包围盒中点，
        // 否则 pan = 0 时视觉重心偏上，用户会以为「已经拖到底了」。
        val geometry = NativeHiveGeometry.create(
            itemCount = 170,
            viewportWidthPx = 466,
            viewportHeightPx = 466,
            iconSizePx = 100f,
        )

        val minX = geometry.placements.minOf { it.centerX }
        val maxX = geometry.placements.maxOf { it.centerX }
        val minY = geometry.placements.minOf { it.centerY }
        val maxY = geometry.placements.maxOf { it.centerY }
        assertEquals(0f, (minX + maxX) / 2f, 0.01f)
        assertEquals(0f, (minY + maxY) / 2f, 0.01f)
        assertEquals((maxX - minX) + 100f, geometry.contentWidthPx, 0.01f)
    }

    @Test
    fun panShiftsEverySlotByTheSameAmount() {
        val geometry = NativeHiveGeometry.create(
            itemCount = 37,
            viewportWidthPx = 466,
            viewportHeightPx = 466,
            iconSizePx = 100f,
        )
        val xBefore = geometry.centerX(19)
        val yBefore = geometry.screenCenterY(19, 0f)

        geometry.setPan(-42f, 27f)

        assertEquals(xBefore - 42f, geometry.centerX(19), 0.001f)
        assertEquals(yBefore + 27f, geometry.screenCenterY(19, 0f), 0.001f)
    }

    @Test
    fun slotsAreOrderedByRingThenClockwiseFromTop() {
        val geometry = NativeHiveGeometry.create(
            itemCount = 19,
            viewportWidthPx = 466,
            viewportHeightPx = 466,
            iconSizePx = 100f,
        )

        val rings = geometry.placements.map { it.ring }
        assertEquals(rings.sorted(), rings)

        geometry.placements.groupBy { it.ring }.forEach { (ring, slots) ->
            if (ring == 0) return@forEach
            val angles = slots.map { clockwiseFromTop(it.centerX, it.centerY) }
            assertEquals("ring=$ring", angles.sorted(), angles)
        }
    }

    @Test
    fun fisheyeLeavesCenterAloneAndShrinksTheRim() {
        val config = NativeAppListConfig(
            presentation = NativeAppListPresentation.HIVE,
            fisheyeEnabled = true,
            fisheyeStrength = 1f,
        )

        val center = nativeHiveChildVisual(
            centerX = 233f,
            centerY = 233f,
            viewportWidth = 466f,
            viewportHeight = 466f,
            config = config,
        )
        assertEquals(1f, center.scale, 0.0001f)
        assertEquals(1f, center.alpha, 0.0001f)

        val rimDistance = 466f * HIVE_FISHEYE_RADIUS_FRACTION
        val rim = nativeHiveChildVisual(
            centerX = 233f + rimDistance,
            centerY = 233f,
            viewportWidth = 466f,
            viewportHeight = 466f,
            config = config,
        )
        assertEquals(1f - HIVE_FISHEYE_SQUASH, rim.scale, 0.0001f)
        assertEquals(1f - HIVE_FISHEYE_FADE, rim.alpha, 0.0001f)
        // 向心收拢：右侧的图标被往左拉。
        assertTrue(rim.translationX < 0f)
    }

    @Test
    fun fisheyeDisabledKeepsEveryIconUntouched() {
        val config = NativeAppListConfig(
            presentation = NativeAppListPresentation.HIVE,
            fisheyeEnabled = false,
        )

        val visual = nativeHiveChildVisual(
            centerX = 0f,
            centerY = 0f,
            viewportWidth = 466f,
            viewportHeight = 466f,
            config = config,
        )

        assertEquals(1f, visual.scale, 0.0001f)
        assertEquals(1f, visual.alpha, 0.0001f)
        assertEquals(0f, visual.translationX, 0.0001f)
        assertEquals(0f, visual.translationY, 0.0001f)
    }

    @Test
    fun zoomScalesEverySlotAwayFromTheViewportCentre() {
        val geometry = NativeHiveGeometry.create(
            itemCount = 19,
            viewportWidthPx = 466,
            viewportHeightPx = 466,
            iconSizePx = 100f,
        )
        // 取盘上离中心最远的一格：它的偏移在缩放前后差别最大，最能看出「整盘一起放大」。
        val probe = geometry.placements.indices.maxByOrNull {
            abs(geometry.placements[it].centerX) + abs(geometry.placements[it].centerY)
        }!!
        val offsetBefore = geometry.centerX(probe) - 233f
        val offsetBeforeY = geometry.screenCenterY(probe, 0f) - 233f
        assertTrue(abs(offsetBefore) > 1f)
        assertTrue(abs(offsetBeforeY) > 1f)

        geometry.setZoom(1.5f)

        // 缩放只改「离盘心多远」，盘心本身（视口中心）不动。
        assertEquals(233f, geometry.centerX(0), 0.001f)
        assertEquals(offsetBefore * 1.5f, geometry.centerX(probe) - 233f, 0.01f)
        assertEquals(offsetBeforeY * 1.5f, geometry.screenCenterY(probe, 0f) - 233f, 0.01f)
    }

    @Test
    fun zoomedPanBoundsFollowTheViewportDividedByZoom() {
        val geometry = NativeHiveGeometry.create(
            itemCount = 19,
            viewportWidthPx = 466,
            viewportHeightPx = 466,
            iconSizePx = 100f,
        )
        val baseMax = geometry.maxPanX

        // 边界是「内容边缘贴到视口边缘」：放大后内容在屏幕上更大，要看全同样的边缘
        // 就得挪得更远（几何单位里也更大）。
        geometry.setZoom(HIVE_MAX_ZOOM)
        assertTrue(geometry.maxPanX > baseMax)

        geometry.setZoom(HIVE_MIN_ZOOM)
        assertTrue(geometry.maxPanX < baseMax)
        // 缩到内容整张进屏时不再有平移空间，边界收到 0（那半个图标的余量也一起没了）。
        assertEquals(0f, geometry.maxPanX, 0.01f)
    }

    @Test
    fun zoomedOutClusterThatFitsStopsClaimingPanRoom() {
        val geometry = NativeHiveGeometry.create(
            itemCount = 19,
            viewportWidthPx = 466,
            viewportHeightPx = 466,
            iconSizePx = 100f,
        )
        assertTrue(geometry.panHasRoom())

        // 缩到 0.48 后整张盘进屏（620px 的内容只剩 297px）—— 那时拖动与表冠都该还给外层。
        geometry.setZoom(HIVE_MIN_ZOOM)
        assertFalse(geometry.panHasRoom())
    }

    @Test
    fun pinchPanKeepsTheFocusPixelStillForEverySlot() {
        val pan = 40f
        val focus = 97f
        val from = 1f
        val to = 1.2f
        val moved = hivePinchPan(pan, focus, from, to)

        // 焦点那一格原地不动：它的未缩放偏移是 focus/z0，即 p = focus - pan。
        assertEquals(focus, (focus - pan + moved) * to, 0.01f)
        // 其余各格到焦点的距离只按 zoom 比例缩放 —— 整张盘像被两根手指捏住。
        for (point in listOf(-200f, -60f, 0f, 150f, 320f)) {
            val before = point * from
            val after = focus + (before - focus) * to / from
            assertEquals(after, (point - pan + moved) * to, 0.01f)
        }
        assertTrue("放大时平移应当向焦点方向让位", moved < pan)
    }

    @Test
    fun zoomResistanceOnlyFollowsTwentyTwoPercentBeyondTheRange() {
        assertEquals(HIVE_MAX_ZOOM, hiveZoomResisted(HIVE_MAX_ZOOM), 0.0001f)
        assertEquals(1f, hiveZoomResisted(1f), 0.0001f)

        val over = hiveZoomResisted(2f)
        assertEquals(HIVE_MAX_ZOOM + (2f - HIVE_MAX_ZOOM) * HIVE_ZOOM_RESISTANCE, over, 0.0001f)

        val under = hiveZoomResisted(0.2f)
        assertEquals(
            HIVE_MIN_ZOOM + (0.2f - HIVE_MIN_ZOOM) * HIVE_ZOOM_RESISTANCE,
            under,
            0.0001f,
        )
    }

    private fun clockwiseFromTop(x: Float, y: Float): Double {
        val angle = atan2(y.toDouble(), x.toDouble()) - (-PI / 2.0)
        val wrapped = angle % (2 * PI)
        return if (wrapped < 0) wrapped + 2 * PI else wrapped
    }
}
