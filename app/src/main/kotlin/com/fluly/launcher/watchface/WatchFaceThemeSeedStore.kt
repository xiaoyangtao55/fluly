package com.fluly.launcher.watchface

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.fluly.launcher.ui.theme.FlulyThemeSeed

/**
 * 把当前表盘主色（MIUIX 取色种子）落盘，冷启动直接进入设置 / 商店 / 编辑器时
 * 也能沿用上一次桌面算出的种子，而不是先闪回默认品牌蓝。
 */
object WatchFaceThemeSeedStore {
    private const val PREFS_NAME = "fluly_theme_seed"
    private const val KEY_SEED_ARGB = "seed_argb"

    fun restoreIntoMemory(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val argb = prefs.getInt(KEY_SEED_ARGB, 0)
        if (argb != 0) FlulyThemeSeed.update(Color(argb))
    }

    fun save(context: Context, seed: Color) {
        if (seed.alpha <= 0.01f) return
        val opaque = seed.copy(alpha = 1f)
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_SEED_ARGB, opaque.toArgb())
            .apply()
    }
}
