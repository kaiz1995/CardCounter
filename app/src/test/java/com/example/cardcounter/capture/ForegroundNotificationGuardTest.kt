package com.example.cardcounter.capture

import com.example.cardcounter.service.OverlayService
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

/**
 * 守卫测试：防止前台服务通知包含数字或在录屏期间动态刷入计数文本。
 * Android 15+ 敏感通知保护会把通知正文里的长数字串误判为验证码（key_sensitive_content=true），
 * 进而将本应用加入 SensitiveContentPackages，强制给悬浮窗打上 isSecure=true，导致 MediaProjection 整屏黑屏。
 */
class ForegroundNotificationGuardTest {

    @Test
    fun foregroundNotificationTextsContainNoDigits() {
        val texts = listOf(
            "CaptureProbeService.NOTIFICATION_TITLE" to CaptureProbeService.NOTIFICATION_TITLE,
            "CaptureProbeService.NOTIFICATION_TEXT" to CaptureProbeService.NOTIFICATION_TEXT,
            "OverlayService.NOTIFICATION_TITLE" to OverlayService.NOTIFICATION_TITLE,
            "OverlayService.NOTIFICATION_TEXT" to OverlayService.NOTIFICATION_TEXT
        )
        val digitPattern = Regex("\\d")
        texts.forEach { (name, text) ->
            assertFalse(
                "$name 不能包含数字（当前：$text）：否则 Android 15+ 会将其误判为敏感验证码通知并拉黑本应用截屏，请改为纯静态文字。",
                digitPattern.containsMatchIn(text)
            )
        }
    }

    @Test
    fun captureProbeServiceDoesNotRepublishNotificationsDuringCapture() {
        val sourceFile = locateSource("src/main/java/com/example/cardcounter/capture/CaptureProbeService.kt")
        val source = sourceFile.readText(Charsets.UTF_8)
        assertFalse(
            "CaptureProbeService 不允许调用 NotificationManager.notify 动态刷新通知：请保持 startForeground 的静态纯文字通知，避免触发 Android 15+ 敏感通知拦截导致截屏全黑。",
            Regex("\\.notify\\s*\\(").containsMatchIn(source)
        )
    }

    private fun locateSource(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app", relativePath)
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("未找到源码文件：$relativePath（工作目录：${File(".").absolutePath}）")
    }
}
