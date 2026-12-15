package com.fluly.launcher.ui.style

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * MIUIX 下动作区保持轻量排布：按钮组与浮动工具条用横向 Row，分裂按钮用两枚并排按钮。
 * 不再分派 Material 3 Expressive 容器。
 */

@Composable
fun FlulyExpressiveButtonGroup(
    modifier: Modifier = Modifier,
    slot: @Composable () -> Unit,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        content = { slot() },
    )
}

@Composable
fun FlulyExpressiveSplitButton(
    primaryOnClick: () -> Unit,
    secondaryOnClick: () -> Unit,
    modifier: Modifier = Modifier,
    primaryContent: @Composable () -> Unit,
    secondaryContent: @Composable () -> Unit,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Button(onClick = primaryOnClick, modifier = Modifier.weight(1f)) { primaryContent() }
        OutlinedButton(
            onClick = secondaryOnClick,
            modifier = Modifier.weight(1f),
            content = { secondaryContent() },
        )
    }
}

@Composable
fun FlulyExpressiveFloatingToolbar(
    modifier: Modifier = Modifier,
    expanded: Boolean = true,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        content = { content() },
    )
}
