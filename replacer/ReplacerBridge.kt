package com.example.chatreplacer.replacer

import android.content.Context
import android.text.InputType
import android.view.inputmethod.EditorInfo

/**
 * 输入法宿主接入点：在向 InputConnection 提交文本之前调用 transform()，
 * 用返回值替换原文本上屏。这是成功率最高的时机，因为完全走系统输入法通道，
 * 不依赖目标 App 是否暴露可编辑无障碍节点。
 *
 * 接入 Fcitx5 Android 时：在候选上屏 / 预编辑文本 commit 的位置调用本方法，
 * 传入当前 EditorInfo 与待提交的文本即可；其余模块无需改动。
 */
object ReplacerBridge {
    @Volatile private var appContext: Context? = null

    /** 由 SessionStateProvider.onCreate() 调用，使宿主接入点无需关心 Context 作用域。 */
    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    fun transform(editorInfo: EditorInfo?, text: String): String {
        val ctx = appContext ?: return text
        return transform(ctx, editorInfo, text)
    }

    fun transform(context: Context, editorInfo: EditorInfo?, text: String): String {
        if (editorInfo == null || text.isEmpty() || isPasswordField(editorInfo)) return text

        val config = RuleStore.load(context)
        val state = SessionStateProvider.current(context)
        // 无障碍报告的后台/前台包名与当前输入框不一致时，说明状态已过期，保守不替换
        if (state.packageName != editorInfo.packageName) return text

        val enabled = SessionMatcher.shouldReplace(
            editorInfo.packageName, state.sessionTitle, config.sessionRules
        )
        if (!enabled) return text

        return ReplacementEngine.apply(text, config.replaceMode, config.words, config.regexes)
    }

    private fun isPasswordField(info: EditorInfo): Boolean {
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        return variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
    }
}
