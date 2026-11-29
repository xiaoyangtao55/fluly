package com.fluly.launcher.ui.anim

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 钉住背衬三联帧缓存的预算字面量。
 *
 * cacheKey 含 PixelCopy generation，15s 空闲刷新每轮都会新增条目，缓存必然
 * 涨满预算——这个值就是稳态驻留的上界。真机归因后从 24 MiB 下调到 8 MiB
 * （约 3 组三联帧，覆盖「覆层关闭瞬间回退到上一代帧」的热路径）；回涨请连同
 * 真机复测（换几次表盘后看 Native Heap 水位）一起更新这里的字面量。
 */
class LegacyBackdropCacheBudgetTest {

    @Test
    fun backdropFrameCacheBudgetStaysAtEightMebibytes() {
        assertEquals(8 * 1024, LEGACY_BACKDROP_CACHE_MAX_KIB)
    }
}
