package com.example.chatreplacer.replacer

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

/**
 * 只读取当前聊天页顶部会话名，不执行任何点击、输入或 SET_TEXT。
 * 文本替换全部由输入法通道完成，因此这里保持最小权限与最小行为。
 */
class SessionObserverService : AccessibilityService() {
    private var lastUpdate = 0L
    private var lastSignature = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = serviceInfo?.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_DEFAULT
            notificationTimeout = 250
            canRetrieveWindowContent = true
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val now = System.currentTimeMillis()
        if (now - lastUpdate < 200L) return
        val pkg = event.packageName?.toString() ?: return
        val title = if (pkg in TARGET_PACKAGES) readTitle() else ""
        val signature = "$pkg|$title"
        if (signature == lastSignature) return
        lastUpdate = now
        lastSignature = signature
        SessionStateProvider.update(this, pkg, title)
    }

    override fun onInterrupt() {}

    private fun readTitle(): String {
        val root = rootInActiveWindow ?: return ""
        val density = resources.displayMetrics.density
        val minTop = (48f * density).toInt()
        val maxTop = (190f * density).toInt()
        val candidates = ArrayList<Pair<Int, String>>()
        collect(root, 0, minTop, maxTop, candidates)
        val best = candidates.minByOrNull { it.first }?.second ?: return ""
        return cleanTitle(best)
    }

    private fun collect(
        node: AccessibilityNodeInfo?,
        depth: Int,
        minTop: Int,
        maxTop: Int,
        out: MutableList<Pair<Int, String>>
    ) {
        if (node == null || depth > 8 || out.size >= 60) return
        if ("android.widget.TextView" == node.className?.toString()) {
            val text = node.text?.toString()?.trim().orEmpty()
            if (text.isNotEmpty() && text.length <= 40 && !NOISE.contains(text)) {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                if (bounds.top in minTop..maxTop && bounds.height() > 0) {
                    out.add(bounds.top to text)
                }
            }
        }
        for (i in 0 until node.childCount) {
            collect(node.getChild(i), depth + 1, minTop, maxTop, out)
        }
    }

    /** 去掉群名末尾的人数后缀，例如「高一25班群(38)」→「高一25班群」。 */
    private fun cleanTitle(title: String): String =
        title.replace(Regex("[（(]\\d+[）)]\\s*$"), "").trim()

    companion object {
        private val TARGET_PACKAGES = setOf(
            "com.tencent.mm",
            "com.tencent.mobileqq",
            "com.tencent.mobileqqi",
            "com.tencent.qqlite"
        )
        private val NOISE = setOf(
            "返回", "消息", "通讯录", "发现", "我", "搜索", "更多",
            "聊天", "微信", "QQ", "发送", "取消", "输入消息"
        )
    }
}
