package top.yxanm.blogdeck.data.snippet

import android.content.Context
import org.json.JSONObject

/**
 * 一条片段：`body` 是要插进正文的 Markdown，`caret` 是插完后光标落在 body 里的第几个字符。
 *
 * 清单来自 `assets/snippets.json`（随 APK 走、只读、不进博客仓库）。JSON 里用
 * `{{caret}}` 标光标落点，解析时把它摘掉并换算成偏移量——这样「光标停在段落中间」
 * 这件事不用在 JSON 里写数字，改片段内容也不会把偏移写错。
 */
data class SnippetItem(
    val id: String,
    val title: String,
    val hint: String,
    val body: String,
    /** 块级片段：插入时前后补空行，让它独占一段；行内片段原地插 */
    val block: Boolean,
    val caret: Int
)

data class SnippetCategory(
    val id: String,
    val title: String,
    /** 这一类为什么收进来（扫描真源时的命中数），面板上直接显示 */
    val note: String,
    val items: List<SnippetItem>
)

/** 一次插入的结果：`text` 是真正要写进块里的内容（含补的空行），`caret` 是相对它开头的光标位 */
data class Insertion(val text: String, val caret: Int)

object SnippetStore {

    /** JSON 里标光标落点的记号；写进文件前一定被摘掉 */
    const val MARK = "{{caret}}"

    const val ASSET = "snippets.json"

    /**
     * 读 assets 里的清单。读不出来（文件缺失 / JSON 坏）就当空清单，
     * 面板上会显示「清单读不出来」，不崩。
     */
    fun load(context: Context): List<SnippetCategory> = runCatching {
        context.assets.open(ASSET).use { it.readBytes().decodeToString() }
    }.mapCatching(::parse).getOrDefault(emptyList())

    /**
     * 解析清单。容错口径：坏条目跳过，好条目照用——宁可少一条，也不要整份清单读不出来。
     * 同 id 的条目只留第一条（防止复制粘贴时手滑重复）。
     */
    fun parse(json: String): List<SnippetCategory> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val categories = root.optJSONArray("categories") ?: return emptyList()
        val seen = mutableSetOf<String>()
        val result = mutableListOf<SnippetCategory>()
        for (i in 0 until categories.length()) {
            val category = categories.optJSONObject(i) ?: continue
            val id = category.optString("id").trim()
            val title = category.optString("title").trim()
            if (id.isEmpty() || title.isEmpty()) continue
            val array = category.optJSONArray("items") ?: continue
            val items = mutableListOf<SnippetItem>()
            for (j in 0 until array.length()) {
                val item = array.optJSONObject(j)?.let { itemOf(it, seen) } ?: continue
                items += item
                seen += item.id
            }
            // 一条都没解析出来的分类不显示：空分类点了也没东西
            if (items.isNotEmpty()) {
                result += SnippetCategory(id, title, category.optString("note").trim(), items)
            }
        }
        return result
    }

    private fun itemOf(json: JSONObject, seen: Set<String>): SnippetItem? {
        val id = json.optString("id").trim()
        val title = json.optString("title").trim()
        val raw = json.optString("body")
        if (id.isEmpty() || title.isEmpty() || raw.isBlank() || id in seen) return null
        val mark = raw.indexOf(MARK)
        val body = if (mark < 0) raw else raw.replace(MARK, "")
        return SnippetItem(
            id = id,
            title = title,
            hint = json.optString("hint").trim(),
            body = body,
            block = json.optBoolean("block", true),
            caret = if (mark < 0) body.length else mark
        )
    }

    /**
     * 算一次插入：`before` / `after` 是光标前后那一段块内文本。
     * 块级片段前后补空行（Markdown 里块与块之间必须隔一个空行，只有一个换行会被并进上一段），
     * 行内片段原地插。光标按前面补了几个字符一起平移。
     */
    fun insertion(item: SnippetItem, before: String, after: String): Insertion {
        val prefix = if (item.block) blankPrefix(before) else ""
        val suffix = if (item.block) blankSuffix(after) else ""
        return Insertion(prefix + item.body + suffix, prefix.length + item.caret)
    }

    /** 前面已经空了几行就少补几行：空行 → 0，单个换行 → 补 1，其它 → 补 2 */
    fun blankPrefix(before: String): String = when {
        before.isEmpty() -> ""
        before.endsWith("\n\n") -> ""
        before.endsWith("\n") -> "\n"
        else -> "\n\n"
    }

    fun blankSuffix(after: String): String = when {
        after.isEmpty() -> ""
        after.startsWith("\n\n") -> ""
        after.startsWith("\n") -> "\n"
        else -> "\n\n"
    }
}
