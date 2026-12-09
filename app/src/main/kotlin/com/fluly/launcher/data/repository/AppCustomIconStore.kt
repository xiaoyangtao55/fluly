package com.fluly.launcher.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * 单个应用的自定义图标存储。
 *
 * ## 为什么只落一张定稿 PNG
 *
 * 自定义图标有两条来源：本地图片、ADW 图标包里的某个图标。两条路在**选择时**就把
 * 结果编码成 PNG 落盘，读取侧（[AppRepository]）只认「这个 componentKey 有没有一张
 * 覆盖图」，不必区分来源，也不怕图标包之后被卸载 —— 图标已经固化成本地文件。
 *
 * 与 `AppListBackgroundStorage` 不同，这里**原地覆盖同一个文件名**（按 componentKey
 * 的哈希命名），靠 [signatureFor] 里带的自增 revision 让缓存失效：同尺寸同 mtime 的
 * 覆盖也能被认出来，不会出现「换了图还画旧的」。
 */
class AppCustomIconStore(private val context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val iconDir = File(appContext.filesDir, ICON_DIR).apply { mkdirs() }

    /**
     * componentKey → revision 的内存缓存。
     *
     * [signatureFor] 在每轮全量刷新里对**每个应用**都会调一次，若每次都去解析一遍
     * prefs 里的 JSON，上百个应用就是上百次字符串解析。写操作之后直接更新这份缓存，
     * 读侧就只有内存查找。
     */
    @Volatile
    private var entriesCache: Map<String, Int>? = null

    /**
     * 返回这个应用的覆盖图签名；没有覆盖图时返回 `null`。
     *
     * 签名串会被拼进 [AppRepository] 的图标缓存键，覆盖图一变缓存键就变，自然失效。
     * revision 兜住「同一秒内、字节数恰好相同」这种 mtime+length 认不出的极端情形。
     */
    @Synchronized
    fun signatureFor(componentKey: String): String? {
        val revision = entries()[componentKey] ?: return null
        val file = fileFor(componentKey)
        if (!file.isFile) return null
        return "r$revision|${file.length()}|${file.lastModified()}"
    }

    /** 覆盖图路径；没有可用的覆盖图时返回 `null`。 */
    @Synchronized
    fun pathFor(componentKey: String): String? {
        entries()[componentKey] ?: return null
        val file = fileFor(componentKey)
        return if (file.isFile) file.absolutePath else null
    }

    fun hasCustomIcon(componentKey: String): Boolean = signatureFor(componentKey) != null

    /**
     * 保存一张已经定稿的图标位图（会重新编码为 PNG）。成功返回 true。
     */
    fun saveBitmap(componentKey: String, bitmap: Bitmap): Boolean {
        if (componentKey.isBlank()) return false
        val png = runCatching {
            java.io.ByteArrayOutputStream().use { output ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) return false
                output.toByteArray()
            }
        }.getOrNull() ?: return false
        return savePng(componentKey, png)
    }

    /**
     * 保存一张已经编码好的 PNG 字节。成功返回 true。
     *
     * 先写临时文件再改名，写一半失败时旧图还完好可用。
     */
    @Synchronized
    fun savePng(componentKey: String, png: ByteArray): Boolean {
        if (componentKey.isBlank() || png.isEmpty()) return false
        val target = fileFor(componentKey)
        val temp = File(iconDir, "${target.name}.tmp")
        val written = runCatching {
            temp.outputStream().use { it.write(png) }
            temp.renameTo(target) || run {
                // 改名偶发失败（如目标仍被占用）时退化为直接覆盖。
                target.outputStream().use { it.write(png) }
                temp.delete()
                true
            }
        }.getOrDefault(false)
        if (!written) return false
        val entries = entries().toMutableMap()
        entries[componentKey] = (entries[componentKey] ?: 0) + 1
        saveEntries(entries)
        entriesCache = entries.toMap()
        return true
    }

    /** 清除覆盖图并删除文件。原本就没有覆盖图时返回 false。 */
    @Synchronized
    fun clear(componentKey: String): Boolean {
        val entries = entries().toMutableMap()
        val removed = entries.remove(componentKey) != null
        fileFor(componentKey).delete()
        if (removed) {
            saveEntries(entries)
            entriesCache = entries.toMap()
        }
        return removed
    }

    /**
     * 解码覆盖图，最长边按 [maxSide] 采样。
     *
     * 输出尺寸本来就只有几十像素，采样解码避免把一张相机原图整张 materialise 出来。
     */
    @Synchronized
    fun loadBitmap(componentKey: String, maxSide: Int): Bitmap? {
        val file = fileFor(componentKey)
        if (!file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sampleSize = 1
        var width = bounds.outWidth
        var height = bounds.outHeight
        val limit = maxSide.coerceAtLeast(1)
        while (width > 0 && height > 0 && (width / 2 >= limit || height / 2 >= limit)) {
            width /= 2
            height /= 2
            sampleSize *= 2
        }
        return runCatching {
            BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sampleSize },
            )
        }.getOrNull()
    }

    private fun fileFor(componentKey: String): File =
        File(iconDir, "${sha1Hex(componentKey)}.png")

    private fun entries(): Map<String, Int> =
        entriesCache ?: loadEntriesFromPrefs().also { entriesCache = it }

    private fun loadEntriesFromPrefs(): Map<String, Int> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyMap()
        return runCatching {
            val json = JSONObject(raw)
            buildMap {
                json.keys().forEach { key ->
                    if (key.isNotBlank()) put(key, json.optInt(key, 0).coerceAtLeast(0))
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun saveEntries(entries: Map<String, Int>) {
        val json = JSONObject()
        entries.forEach { (key, revision) -> json.put(key, revision) }
        prefs.edit().putString(KEY_ENTRIES, json.toString()).apply()
    }

    private fun sha1Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(value.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            digest.forEach { byte ->
                append(HEX[(byte.toInt() shr 4) and 0x0F])
                append(HEX[byte.toInt() and 0x0F])
            }
        }
    }

    private companion object {
        private const val PREFS_NAME = "app_custom_icons"
        private const val KEY_ENTRIES = "entries"
        private const val ICON_DIR = "app_custom_icons"
        private const val HEX = "0123456789abcdef"
    }
}
