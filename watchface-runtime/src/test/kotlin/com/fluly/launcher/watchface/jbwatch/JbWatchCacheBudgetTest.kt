package com.fluly.launcher.watchface.jbwatch

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 钉住 JB 侧两级位图缓存的预算字面量。
 *
 * 真机（2.75GB 手表）native heap 归因实测后从 24MB + 12MB 下调；位图像素物理上
 * 住在 malloc 堆里，这几档预算是相互独立叠加的，谁悄悄回涨都会把「锁屏表盘稳态
 * 十几 MB」的结论推翻。改预算请连同真机复测（换几次表盘后看 Native Heap 水位）
 * 一起更新这里的字面量。
 */
class JbWatchCacheBudgetTest {

    @Test
    fun bitmapCacheBudgetStaysAtEightMebibytes() {
        assertEquals(8 * 1024, JB_WATCH_BITMAP_CACHE_MAX_KIB)
    }

    @Test
    fun lastVisualFrameCacheBudgetStaysAtSixMebibytes() {
        assertEquals(6 * 1024 * 1024, JB_WATCH_LAST_VISUAL_FRAME_CACHE_MAX_BYTES)
    }
}
