package com.example.chatreplacer.replacer

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

data class ReplacerConfig(
    val replaceMode: ReplaceMode = ReplaceMode.BOTH,
    val words: List<WordRule> = emptyList(),
    val regexes: List<RegexRule> = emptyList(),
    val sessionRules: SessionRules = SessionRules()
)

/**
 * 规则持久化：SharedPreferences + 内置 org.json，无第三方依赖。
 */
object RuleStore {
    private const val PREFS = "chatreplacer_config"
    private const val KEY_JSON = "config_json"

    fun load(context: Context): ReplacerConfig {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_JSON, null) ?: return ReplacerConfig()
        return try {
            val o = JSONObject(raw)
            val sess = o.optJSONObject("session") ?: JSONObject()
            ReplacerConfig(
                replaceMode = ReplaceMode.from(o.optString("replaceMode", "both")),
                words = parsePairsJson(o.optJSONArray("words")).map { WordRule(it.first, it.second) },
                regexes = parsePairsJson(o.optJSONArray("regexes")).map { RegexRule(it.first, it.second) },
                sessionRules = SessionRules(
                    listMode = ListMode.from(sess.optString("listMode", "whitelist")),
                    exactNames = jsonArrayToSet(sess.optJSONArray("exactNames")),
                    keywords = jsonArrayToList(sess.optJSONArray("keywords")),
                    allowedPackages = jsonArrayToSet(
                        sess.optJSONArray("allowedPackages"),
                        default = setOf("com.tencent.mm", "com.tencent.mobileqq")
                    )
                )
            )
        } catch (_: Exception) {
            ReplacerConfig()
        }
    }

    fun save(context: Context, config: ReplacerConfig) {
        val o = JSONObject().apply {
            put("replaceMode", config.replaceMode.value)
            put("words", pairsToJson(config.words.map { it.from to it.to }))
            put("regexes", pairsToJson(config.regexes.map { it.pattern to it.to }))
            put("session", JSONObject().apply {
                put("listMode", config.sessionRules.listMode.value)
                put("exactNames", setToJson(config.sessionRules.exactNames))
                put("keywords", listToJson(config.sessionRules.keywords))
                put("allowedPackages", setToJson(config.sessionRules.allowedPackages))
            })
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_JSON, o.toString()).apply()
    }

    /** 每行按第一个 '=' 拆成「原内容=替换后」，允许右侧包含 '='。 */
    fun parsePairs(text: String): List<Pair<String, String>> =
        text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx <= 0) null else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
            }
            .toList()

    fun formatPairs(pairs: List<Pair<String, String>>): String =
        pairs.joinToString("\n") { "${it.first}=${it.second}" }

    private fun parsePairsJson(arr: JSONArray?): List<Pair<String, String>> {
        if (arr == null) return emptyList()
        val out = ArrayList<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val from = item.optString("key")
            if (from.isNotEmpty()) out.add(from to item.optString("value"))
        }
        return out
    }

    private fun pairsToJson(pairs: List<Pair<String, String>>): JSONArray {
        val arr = JSONArray()
        for ((key, value) in pairs) {
            arr.put(JSONObject().put("key", key).put("value", value))
        }
        return arr
    }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i).trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }

    private fun jsonArrayToSet(
        arr: JSONArray?,
        default: Set<String> = emptySet()
    ): Set<String> = if (arr == null) default else jsonArrayToList(arr).toSet()

    private fun listToJson(list: List<String>): JSONArray {
        val arr = JSONArray()
        list.filter { it.isNotEmpty() }.forEach { arr.put(it) }
        return arr
    }

    private fun setToJson(set: Set<String>): JSONArray = listToJson(set.toList())
}

/**
 * 规则与名单设置页。纯代码构建 UI，便于直接嵌入任意输入法宿主工程。
 */
class SettingsActivity : Activity() {
    private lateinit var etWords: EditText
    private lateinit var etRegexes: EditText
    private lateinit var etExact: EditText
    private lateinit var etKeywords: EditText
    private lateinit var etPackages: EditText
    private lateinit var spReplaceMode: Spinner
    private lateinit var spListMode: Spinner
    private lateinit var tvSession: TextView
    private lateinit var etTest: EditText
    private lateinit var tvResult: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }
        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)

        fun label(text: String) {
            root.addView(TextView(this).apply {
                this.text = text
                textSize = 15f
                setPadding(0, 24, 0, 8)
            })
        }
        fun field(hint: String, lines: Int = 3): EditText = EditText(this).apply {
            this.hint = hint
            minLines = lines
            textSize = 14f
        }

        label("替换模式")
        spReplaceMode = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@SettingsActivity, android.R.layout.simple_spinner_item,
                listOf("固定词表", "正则规则", "词表 + 正则（依次执行）")
            )
        }
        root.addView(spReplaceMode)

        label("名单模式")
        spListMode = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@SettingsActivity, android.R.layout.simple_spinner_item,
                listOf("白名单：命中才替换", "黑名单：命中不替换", "全部启用", "总关闭")
            )
        }
        root.addView(spListMode)

        label("固定词表（每行 原词=替换词）")
        etWords = field("xswl=笑死我了\nhaha=哈哈哈")
        root.addView(etWords)

        label("正则规则（每行 模式=替换结果，支持 \$1 引用）")
        etRegexes = field("1[3-9]\\d{9}=手机号\n#(.+?)#=【\$1】")
        root.addView(etRegexes)

        label("会话精确匹配名单（每行一个完整会话名）")
        etExact = field("张三\n文件传输助手", 2)
        root.addView(etExact)

        label("会话关键词名单（每行一个关键词，包含即命中）")
        etKeywords = field("班\n宿舍", 2)
        root.addView(etKeywords)

        label("生效的 App 包名（逗号分隔）")
        etPackages = field("com.tencent.mm,com.tencent.mobileqq", 2)
        root.addView(etPackages)

        label("当前识别到的会话")
        tvSession = TextView(this).apply { textSize = 14f }
        root.addView(tvSession)
        root.addView(Button(this).apply {
            text = "刷新会话状态"
            setOnClickListener { refreshSession() }
        })

        label("即时测试")
        etTest = field("在这里输入一句话测试替换", 2)
        root.addView(etTest)
        tvResult = TextView(this).apply { textSize = 14f }
        root.addView(tvResult)
        root.addView(Button(this).apply {
            text = "测试当前规则"
            setOnClickListener { runTest() }
        })

        root.addView(Button(this).apply {
            text = "保存设置"
            setOnClickListener { save() }
        })
        root.addView(Button(this).apply {
            text = "读取已保存设置"
            setOnClickListener { load() }
        })

        load()
        refreshSession()
    }

    private fun load() {
        val c = RuleStore.load(this)
        spReplaceMode.setSelection(
            listOf(ReplaceMode.WORD_ONLY, ReplaceMode.REGEX_ONLY, ReplaceMode.BOTH)
                .indexOf(c.replaceMode).coerceAtLeast(0)
        )
        spListMode.setSelection(
            listOf(ListMode.WHITELIST, ListMode.BLACKLIST, ListMode.ALL, ListMode.OFF)
                .indexOf(c.sessionRules.listMode).coerceAtLeast(0)
        )
        etWords.setText(RuleStore.formatPairs(c.words.map { it.from to it.to }))
        etRegexes.setText(RuleStore.formatPairs(c.regexes.map { it.pattern to it.to }))
        etExact.setText(c.sessionRules.exactNames.joinToString("\n"))
        etKeywords.setText(c.sessionRules.keywords.joinToString("\n"))
        etPackages.setText(c.sessionRules.allowedPackages.joinToString(","))
    }

    private fun save() {
        val mode = listOf(ReplaceMode.WORD_ONLY, ReplaceMode.REGEX_ONLY, ReplaceMode.BOTH)[
            spReplaceMode.selectedItemPosition.coerceIn(0, 2)
        ]
        val listMode = listOf(ListMode.WHITELIST, ListMode.BLACKLIST, ListMode.ALL, ListMode.OFF)[
            spListMode.selectedItemPosition.coerceIn(0, 3)
        ]
        val words = RuleStore.parsePairs(etWords.text.toString()).map { WordRule(it.first, it.second) }
        val regexes = RuleStore.parsePairs(etRegexes.text.toString()).map { RegexRule(it.first, it.second) }
        val exact = etExact.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val keywords = etKeywords.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
        val packages = etPackages.text.toString().split(",")
            .map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        RuleStore.save(
            this,
            ReplacerConfig(
                replaceMode = mode,
                words = words,
                regexes = regexes,
                sessionRules = SessionRules(listMode, exact, keywords, packages)
            )
        )
        Toast.makeText(this, "已保存", Toast.LENGTH_SHORT).show()
    }

    private fun refreshSession() {
        val s = SessionStateProvider.current(this)
        tvSession.text = if (s.sessionTitle.isEmpty()) {
            "未识别到会话（请确认无障碍服务已开启，并打开微信/QQ 聊天页）"
        } else {
            "${s.packageName}  /  ${s.sessionTitle}"
        }
    }

    private fun runTest() {
        val c = RuleStore.load(this)
        val s = SessionStateProvider.current(this)
        val input = etTest.text.toString()
        val enabled = SessionMatcher.shouldReplace(s.packageName, s.sessionTitle, c.sessionRules)
        val output = ReplacementEngine.apply(input, c.replaceMode, c.words, c.regexes)
        tvResult.text = "会话命中：${SessionMatcher.hits(s.sessionTitle, c.sessionRules)}，" +
            "本次替换：${if (enabled) "启用" else "停用"}\n结果：$output"
    }
}
