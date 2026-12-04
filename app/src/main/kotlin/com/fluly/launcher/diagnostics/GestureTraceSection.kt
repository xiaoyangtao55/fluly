package com.fluly.launcher.diagnostics

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.fluly.launcher.ui.theme.LauncherTheme

/**
 * 手势日志的查看与导出。
 *
 * 表盘上不方便连 adb 的设备靠这块取证据：复现一次上滑，回到这里就能读到完整时间线。
 * 复制走剪贴板，分享同时带上文件 URI，长文本不会被截断。
 */
@Composable
fun GestureTraceSection() {
    val context = LocalContext.current
    val style = LauncherTheme.style
    var refresh by remember { mutableIntStateOf(0) }
    var expanded by remember { mutableStateOf(false) }
    val text = remember(refresh, expanded) {
        GestureTrace.recent(if (expanded) 0 else PREVIEW_LINES)
    }
    // 从表盘切回设置页时自动刷新，省掉"复现完还得手动点一下"的那步。
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose { }
    }
    Column(
        modifier = Modifier.fillMaxWidth().background(style.cardColor, style.cardShape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "手势日志",
            color = style.titleColor,
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            "记录 home intent、按键消费、生命周期与触摸落点。共 ${GestureTrace.count()} 条。" +
                "复现一次上滑后回到这里即可看到全过程。",
            color = style.secondaryTextColor,
            style = MaterialTheme.typography.bodySmall,
        )
        SelectionContainer {
            Text(
                text,
                color = style.bodyColor,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = if (expanded) 400.dp else 180.dp)
                    .verticalScroll(rememberScrollState()),
            )
        }
        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
            Text(if (expanded) "查看最近 $PREVIEW_LINES 条" else "展开全部", color = style.accentColor)
        }
        TextButton(
            onClick = {
                val ok = GestureTrace.copy(context)
                Toast.makeText(
                    context,
                    if (ok) "已复制到剪贴板" else "复制失败",
                    Toast.LENGTH_SHORT,
                ).show()
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("复制日志", color = style.accentColor)
        }
        TextButton(onClick = { GestureTrace.share(context) }, modifier = Modifier.fillMaxWidth()) {
            Text("分享 / 导出文件", color = style.accentColor)
        }
        TextButton(
            onClick = {
                GestureTrace.clear()
                refresh++
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("清空并开始新一轮", color = style.accentColor)
        }
        Text(
            "文件：${GestureTrace.filePath().ifEmpty { "尚未初始化" }}",
            color = style.secondaryTextColor,
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton(onClick = { refresh++ }, modifier = Modifier.fillMaxWidth()) {
            Text("刷新", color = style.accentColor)
        }
    }
}

private const val PREVIEW_LINES = 14
