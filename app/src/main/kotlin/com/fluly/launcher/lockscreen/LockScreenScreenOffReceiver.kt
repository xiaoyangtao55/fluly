package com.fluly.launcher.lockscreen

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.fluly.launcher.viewmodel.LauncherViewModel
import com.fluly.launcher.viewmodel.dataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val TAG = "LockScreenWatchFace"

/**
 * 清单静态 `ACTION_SCREEN_OFF` 接收器：补上进程级动态 receiver 的空窗。
 *
 * [LockScreenFaceTrigger] 把 `SCREEN_OFF` receiver 注册在 applicationContext 上，
 * 但进程被 LMK 杀掉后它就不再武装，直到下次 `LauncherActivity.onCreate` 才重新注册——
 * 这期间从别的 App 熄屏不会有表盘。清单静态 receiver 即使在进程死后，系统仍会拉起进程
 * 来投递熄屏广播（`SCREEN_ON/OFF` 属隐式广播豁免），因此覆盖了这段空窗。
 *
 * - 进程存活时动态 receiver 已经接管（[LockScreenFaceTrigger.isRegistered] == true），
 *   这里直接让位，避免一次熄屏触发两遍。
 * - 冷启动时内存里的 `featureEnabled` 还没加载，所以从 DataStore 读持久化的开关，
 *   而不是信内存默认值。
 */
class LockScreenScreenOffReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_SCREEN_OFF) return
        // 进程活着：动态 receiver 负责本拍，别重复拉起。
        if (LockScreenFaceTrigger.isRegistered) return

        val appContext = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val enabled = runCatching {
                    appContext.dataStore.data.first()[LauncherViewModel.KEY_LOCK_SCREEN_WATCH_FACE] ?: false
                }.getOrDefault(false)
                Log.i(TAG, "static SCREEN_OFF (cold start) enabled=$enabled")
                LockScreenFaceTrigger.dispatchScreenOff(appContext, enabled, gateEligible = false)
            } finally {
                pending.finish()
            }
        }
    }
}
