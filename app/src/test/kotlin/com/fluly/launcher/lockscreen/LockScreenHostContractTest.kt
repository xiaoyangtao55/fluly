package com.fluly.launcher.lockscreen

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockScreenHostContractTest {
    private val root = generateSequence(File(".").canonicalFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    @Test fun reusedOverlayReloadsAndCannotLaunchPermissionPrompts() {
        val activity = File(root, "app/src/main/kotlin/com/fluly/launcher/lockscreen/LockScreenWatchFaceActivity.kt").readText()
        val reuse = activity.substringAfter("override fun onNewIntent").substringBefore("private var touchDownX")
        assertTrue(reuse.contains("setIntent(intent)"))
        assertTrue(reuse.contains("reloadConfiguration()"))
        assertTrue(activity.contains("configurationJob?.cancel()"))
        // 渲染主体抽到了共享组合里，锁屏的权限请求守卫跟着搬过去。
        val content = File(root, "app/src/main/kotlin/com/fluly/launcher/lockscreen/LockScreenFaceContent.kt").readText()
        assertTrue(content.contains("allowPermissionRequests = false"))
        assertTrue(activity.contains("LockScreenFaceContent("))
        val runtime = File(root, "watchface-runtime/src/main/kotlin/com/fluly/launcher/watchface/standard/WatchmakerWatchFaceView.kt").readText()
        assertTrue(runtime.contains("view.setPermissionRequestsAllowed(allowPermissionRequests)"))
        assertTrue(runtime.contains("if (!permissionRequestsAllowed || prepared == null"))
    }

    @Test fun overlayCarrierRemovedButSawRetainedForBalExemption() {
        // 悬浮窗载体已删除：文件与 manifest 服务、FGS 权限都不该再出现。
        assertFalse(
            File(root, "app/src/main/kotlin/com/fluly/launcher/lockscreen/LockScreenFaceOverlay.kt").exists(),
        )
        assertFalse(
            File(root, "app/src/main/kotlin/com/fluly/launcher/lockscreen/LockScreenFaceOverlayService.kt").exists(),
        )
        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        // SAW 保留，但只作「后台启动豁免」：仍需声明它才能拿到 BAL 豁免。
        assertTrue(manifest.contains("SYSTEM_ALERT_WINDOW"))
        assertFalse(manifest.contains("LockScreenFaceOverlayService"))
        assertFalse(manifest.contains("FOREGROUND_SERVICE_SPECIAL_USE"))
        assertFalse(manifest.contains("PROPERTY_SPECIAL_USE_FGS_SUBTYPE"))
    }

    @Test fun lockScreenFaceKeepsFullScreenIntentAsFallback() {
        // FSI 现在只作 SAW 未授权时的兜底：全屏意图通知拉起 setShowWhenLocked
        // 的 Activity，是官方许可的后台拉起方式（代价是可能点亮屏幕）。
        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("USE_FULL_SCREEN_INTENT"))
        val trigger = File(root, "app/src/main/kotlin/com/fluly/launcher/lockscreen/LockScreenTrigger.kt").readText()
        assertTrue(trigger.contains("setFullScreenIntent"))
        // FSI 只在 IMPORTANCE_HIGH 通道下立即弹出，但必须无声无振动。
        assertTrue(trigger.contains("IMPORTANCE_HIGH"))
        assertTrue(trigger.contains("setSound(null, null)"))
        assertTrue(trigger.contains("enableVibration(false)"))
        assertTrue(trigger.contains("NOTIFY_FULL_SCREEN"))
        // 熄屏触发器必须挂 applicationContext（进程级）：HOME Activity 会被系统随手
        // 销毁，挂 Activity 上的 receiver 在 onDestroy 被反注册后熄屏就无人响应。
        assertTrue(trigger.contains("object LockScreenFaceTrigger"))
        assertTrue(trigger.contains("applicationContext"))
        assertTrue(trigger.contains("fun ensureRegistered"))
        val activity = File(root, "app/src/main/kotlin/com/fluly/launcher/lockscreen/LockScreenWatchFaceActivity.kt").readText()
        assertTrue(activity.contains("LOCK_SCREEN_FSI_NOTIFICATION_ID"))
        // 上滑走 requestDismissKeyguard：PIN 弹层盖在表盘之上；成功/失败都收尾，
        // 取消认证保留表盘；ROM 裁掉 USER_PRESENT 时靠 +2s 自查兜底。
        assertTrue(activity.contains("requestDismissKeyguard(this"))
        assertTrue(activity.contains("onDismissSucceeded"))
        assertTrue(activity.contains("UNLOCK_SELF_CHECK_DELAY_MS"))
    }

    @Test fun staticScreenOffReceiverCoversProcessDeath() {
        // 进程被 LMK 杀掉后，靠清单静态 receiver 仍能收到熄屏广播。
        val manifest = File(root, "app/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains(".lockscreen.LockScreenScreenOffReceiver"))
        assertTrue(manifest.contains("android.intent.action.SCREEN_OFF"))
        val receiver = File(
            root,
            "app/src/main/kotlin/com/fluly/launcher/lockscreen/LockScreenScreenOffReceiver.kt",
        )
        assertTrue(receiver.exists())
        val src = receiver.readText()
        // goAsync 拿到异步预算去读 DataStore；按 isRegistered 让位给存活进程的动态 receiver。
        assertTrue(src.contains("goAsync"))
        assertTrue(src.contains("isRegistered"))
        assertTrue(src.contains("dataStore.data.first()"))
    }
}
