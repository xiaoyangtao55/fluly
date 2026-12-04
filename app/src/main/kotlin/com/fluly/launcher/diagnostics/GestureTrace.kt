package com.fluly.launcher.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.util.concurrent.Executors

/**
 * 手势诊断日志的应用内缓冲。
 *
 * 目的在于让没有 adb logcat 的设备也能取到证据：所有 [log] 同时写 logcat、写内存环形缓冲、
 * 追加到 `filesDir/gesture_trace.log`。调试页可以直接读缓冲并复制或分享出去。
 *
 * 每行以 `+毫秒` 开头，表示进程启动后的相对时间，用来判断两个事件之间隔了多久
 * （例如 HOME intent 与 onPause 是否落在同一帧内）。
 */
object GestureTrace {

    private const val TAG = "FlulyGesture"
    private const val CAPACITY = 500
    private const val FILE_NAME = "gesture_trace.log"
    private const val MAX_FILE_BYTES = 256L * 1024L

    private val buffer = ArrayDeque<String>(CAPACITY)
    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "FlulyGestureTrace").apply { isDaemon = true }
    }
    private val startedAt = SystemClock.elapsedRealtime()

    @Volatile
    private var traceFile: File? = null

    @Volatile
    private var dropped = 0

    fun install(context: Context) {
        if (traceFile != null) return
        traceFile = File(context.applicationContext.filesDir, FILE_NAME)
    }

    fun log(message: String) {
        val line = "+%07d  %s".format(SystemClock.elapsedRealtime() - startedAt, message)
        Log.i(TAG, line)
        synchronized(buffer) {
            if (buffer.size >= CAPACITY) {
                buffer.removeFirst()
                dropped++
            }
            buffer.addLast(line)
        }
        val file = traceFile ?: return
        writer.execute {
            runCatching {
                if (file.length() > MAX_FILE_BYTES) {
                    file.writeText("")
                }
                file.appendText(line + "\n")
            }
        }
    }

    /** 供调试页展示用，最近 [limit] 条；[limit] <= 0 表示全部。 */
    fun recent(limit: Int = 0): String = synchronized(buffer) {
        val lines = if (limit <= 0 || limit >= buffer.size) buffer.toList() else buffer.takeLast(limit)
        if (lines.isEmpty()) {
            "（还没有手势记录）"
        } else {
            buildString {
                if (dropped > 0) append("… 已丢弃最旧 $dropped 条\n")
                lines.forEach { append(it).append('\n') }
            }
        }
    }

    fun count(): Int = synchronized(buffer) { buffer.size }

    fun filePath(): String = traceFile?.absolutePath.orEmpty()

    /** 报告头，导出时贴在日志前面，免得多问一轮设备信息。 */
    private fun header(context: Context): String = buildString {
        appendLine("Fluly 手势诊断")
        appendLine("包名: ${context.packageName}")
        appendLine("日志条数: ${count()}  丢弃: $dropped")
        appendLine("文件: ${filePath()}")
        appendLine("---")
    }

    fun copy(context: Context): Boolean = runCatching {
        val text = header(context) + recent()
        context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText("Fluly gesture trace", text))
        true
    }.getOrDefault(false)

    /** 优先分享落盘文件（长文本不会被截断），拿不到 URI 时退回纯文本分享。 */
    fun share(context: Context): Boolean = try {
        val file = traceFile
        val uri = if (file != null && file.isFile && file.length() > 0L) {
            androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
        } else {
            null
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, header(context) + recent())
            if (uri != null) {
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(context.contentResolver, "Fluly gesture trace", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        context.startActivity(
            Intent.createChooser(send, "导出手势日志").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
        true
    } catch (_: Exception) {
        false
    }

    fun clear() {
        synchronized(buffer) {
            buffer.clear()
            dropped = 0
        }
        traceFile?.let { file -> writer.execute { runCatching { file.writeText("") } } }
    }
}
