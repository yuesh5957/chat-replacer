package com.example.chatreplacer.replacer

/**
 * 名单模式：多种模式可随时切换。
 * - WHITELIST：只在命中的会话启用替换
 * - BLACKLIST：命中的会话不替换，其余会话启用替换
 * - ALL：限定 App 内全部启用，不依赖会话标题
 * - OFF：总关闭，临时停用全部替换
 */
enum class ListMode(val value: String) {
    WHITELIST("whitelist"),
    BLACKLIST("blacklist"),
    ALL("all"),
    OFF("off");

    companion object {
        fun from(value: String): ListMode =
            values().firstOrNull { it.value == value } ?: WHITELIST
    }
}

data class SessionRules(
    val listMode: ListMode = ListMode.WHITELIST,
    val exactNames: Set<String> = emptySet(),
    val keywords: List<String> = emptyList(),
    val allowedPackages: Set<String> = setOf("com.tencent.mm", "com.tencent.mobileqq")
)

/**
 * 会话判定：精确匹配与关键词匹配同时启用，满足任一即视为命中。
 */
object SessionMatcher {
    fun hits(sessionTitle: String, rules: SessionRules): Boolean {
        val title = sessionTitle.trim()
        if (title.isEmpty()) return false
        val exactHit = rules.exactNames.any { it.isNotEmpty() && it == title }
        val keywordHit = rules.keywords.any { it.isNotEmpty() && title.contains(it) }
        return exactHit || keywordHit
    }

    fun shouldReplace(
        packageName: String,
        sessionTitle: String,
        rules: SessionRules
    ): Boolean {
        if (rules.allowedPackages.isNotEmpty() && packageName !in rules.allowedPackages) {
            return false
        }
        val title = sessionTitle.trim()
        val hit = hits(title, rules)
        return when (rules.listMode) {
            ListMode.OFF -> false
            ListMode.ALL -> true
            ListMode.WHITELIST -> hit
            // 未识别到会话标题时保守处理，避免在不确定的会话里误替换
            ListMode.BLACKLIST -> title.isNotEmpty() && !hit
        }
    }
}
