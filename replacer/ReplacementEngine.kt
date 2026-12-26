package com.example.chatreplacer.replacer

/**
 * 替换模式：可只用词表、只用正则，或两者依次执行。
 */
enum class ReplaceMode(val value: String) {
    WORD_ONLY("word"),
    REGEX_ONLY("regex"),
    BOTH("both");

    companion object {
        fun from(value: String): ReplaceMode =
            values().firstOrNull { it.value == value } ?: BOTH
    }
}

data class WordRule(val from: String, val to: String, val enabled: Boolean = true)
data class RegexRule(val pattern: String, val to: String, val enabled: Boolean = true)

/**
 * 纯函数替换引擎，无 Android 依赖，便于单元测试。
 *
 * 设计要点：
 * 1. 每条规则只跑一趟，替换结果不会回喂给后续规则，避免 A→B→A 的连锁循环。
 * 2. 词表按子串单趟扫描，支持在整句中替换，也支持整词缩写展开。
 * 3. 正则的 replacement 支持 $1、$2 反向引用（由 kotlin.text.Regex 提供）。
 * 4. 非法正则直接跳过，输入或输出超长时放弃本次替换，避免异常与卡顿。
 */
object ReplacementEngine {
    private const val MAX_INPUT = 500
    private const val MAX_OUTPUT = 1000

    fun apply(
        input: String,
        mode: ReplaceMode,
        words: List<WordRule>,
        regexes: List<RegexRule>
    ): String {
        if (input.isEmpty() || input.length > MAX_INPUT) return input
        var text = input
        if (mode == ReplaceMode.WORD_ONLY || mode == ReplaceMode.BOTH) {
            text = applyWords(text, words)
        }
        if (mode == ReplaceMode.REGEX_ONLY || mode == ReplaceMode.BOTH) {
            text = applyRegexes(text, regexes)
        }
        return if (text.length > MAX_OUTPUT) input else text
    }

    private fun applyWords(text: String, rules: List<WordRule>): String {
        var result = text
        for (rule in rules) {
            if (!rule.enabled || rule.from.isEmpty()) continue
            val sb = StringBuilder()
            var i = 0
            while (i < result.length) {
                if (result.startsWith(rule.from, i)) {
                    sb.append(rule.to)
                    i += rule.from.length
                } else {
                    sb.append(result[i])
                    i++
                }
            }
            result = sb.toString()
            if (result.length > MAX_OUTPUT) return text
        }
        return result
    }

    private fun applyRegexes(text: String, rules: List<RegexRule>): String {
        var result = text
        for (rule in rules) {
            if (!rule.enabled || rule.pattern.isEmpty()) continue
            try {
                result = Regex(rule.pattern).replace(result, rule.to)
            } catch (_: Exception) {
                // 非法正则不影响其它规则
            }
            if (result.length > MAX_OUTPUT) return text
        }
        return result
    }
}
