package top.yxanm.blogdeck.data.post

/**
 * frontmatter 的行级模型（T2.4）。
 *
 * 原则：不做 YAML 往返序列化。只维护「键 → 原始行」映射，写回时仅替换受影响的那几行，
 * 新键追加到结尾 `---` 之前。这样不会重排、不会丢注释、不会把 `tags: []` 写成多行块，
 * 保存后 `git diff` 也就只有目标行变化。
 */
data class FmEntry(
    val key: String,
    /** 这个键占用的原始行（含缩进与行尾空白），第一行是 `key:` 或 `key: value` */
    val rawLines: List<String>,
    /** 单值（已剥引号）；列表形态时为 null */
    val value: String?,
    /** 列表形态的取值（行内 `[a, b]` 或缩进 `- a`）；非列表为 null */
    val items: List<String>?
) {
    /** `key:` 后面什么都没写、也没有列表项 —— YAML 里这是 null，`tags` 这样写会让整站校验失败 */
    val isNullValue: Boolean get() = value == null && items == null
}

class FrontmatterDoc(
    /** 整个 frontmatter 的行范围（含首尾 `---`），0-based，闭区间 */
    val startLine: Int,
    val endLine: Int,
    val entries: List<FmEntry>
) {
    fun entry(key: String): FmEntry? = entries.firstOrNull { it.key == key }
    fun has(key: String): Boolean = entry(key) != null
    fun str(key: String): String? = entry(key)?.value
    fun bool(key: String): Boolean = str(key)?.equals("true", ignoreCase = true) == true
    fun list(key: String): List<String> = entry(key)?.items.orEmpty()
}

object Frontmatter {

    /** 没有 frontmatter（或开头 `---` 没有闭合）返回 null */
    fun parse(text: String): FrontmatterDoc? {
        val lines = text.split('\n')
        if (lines.isEmpty() || lines[0].trimEnd() != "---") return null
        var end = -1
        for (i in 1 until lines.size) {
            if (lines[i].trimEnd() == "---") {
                end = i
                break
            }
        }
        if (end < 0) return null

        val entries = ArrayList<FmEntry>()
        var i = 1
        while (i < end) {
            val raw = lines[i]
            val line = raw.trimEnd()
            val indented = raw.startsWith(" ") || raw.startsWith("\t")
            if (line.isBlank() || line.trimStart().startsWith("#") || indented) {
                i++
                continue
            }
            val colon = line.indexOf(':')
            if (colon <= 0) {
                i++
                continue
            }
            val key = line.substring(0, colon).trim()
            val inline = line.substring(colon + 1).trim()
            val rawLines = ArrayList<String>()
            rawLines.add(raw)
            var j = i + 1
            while (j < end) {
                val next = lines[j]
                if (next.isBlank()) break
                if (!(next.startsWith(" ") || next.startsWith("\t"))) break
                rawLines.add(next)
                j++
            }

            var value: String? = null
            var items: List<String>? = null
            if (inline.isNotEmpty()) {
                if (inline.startsWith("[") && inline.endsWith("]")) {
                    val inner = inline.substring(1, inline.length - 1).trim()
                    items = if (inner.isEmpty()) {
                        emptyList()
                    } else {
                        inner.split(',').map { unquote(it.trim()) }.filter { it.isNotEmpty() }
                    }
                } else {
                    value = unquote(inline)
                }
            } else {
                // 缩进列表：`tags:` 换行 `  - a`
                val collected = rawLines.drop(1)
                    .map { it.trim() }
                    .filter { it.startsWith("-") }
                    .map { unquote(it.removePrefix("-").trim()) }
                if (collected.isNotEmpty()) items = collected
            }
            entries.add(FmEntry(key, rawLines, value, items))
            i = j
        }
        return FrontmatterDoc(0, end, entries)
    }

    fun str(text: String, key: String): String? = parse(text)?.str(key)

    fun bool(text: String, key: String): Boolean = parse(text)?.bool(key) == true

    /**
     * 行级写回：只替换这个键占用的行；键不存在时追加到结尾 `---` 之前。
     * 值没变时原样返回，避免制造无意义的 diff。
     */
    fun set(text: String, key: String, rawValue: String): String {
        val lines = text.split('\n').toMutableList()
        val doc = parse(text)
        if (doc == null) {
            // 没有 frontmatter：补一个最小块（只写这个键）
            val head = "---\n$key: $rawValue\n---\n"
            return head + text
        }
        val entry = doc.entry(key)
        if (entry != null) {
            val index = lines.indexOfFirst { it == entry.rawLines.first() }
                .takeIf { it in doc.startLine + 1 until doc.endLine }
            if (index != null) {
                if (entry.rawLines.size == 1 && lines[index].trimEnd() == "$key: $rawValue") return text
                lines.subList(index, index + entry.rawLines.size).clear()
                lines.add(index, "$key: $rawValue")
                return lines.joinToString("\n")
            }
        }
        // 新键：插到闭合 `---` 之前
        lines.add(doc.endLine, "$key: $rawValue")
        return lines.joinToString("\n")
    }

    /** 布尔字段的规范写法 */
    fun setBool(text: String, key: String, value: Boolean): String = set(text, key, if (value) "true" else "false")

    /** 列表字段写成行内 `[a, b]`，空列表写 `[]`（不能写成空值） */
    fun setList(text: String, key: String, items: List<String>): String =
        set(text, key, if (items.isEmpty()) "[]" else items.joinToString(", ", "[", "]"))

    /** 字符串值：会破坏 YAML 的值加双引号 */
    fun setString(text: String, key: String, value: String): String = set(text, key, quoteIfNeeded(value))

    fun quoteIfNeeded(value: String): String {
        val v = value.trim()
        if (v.isEmpty()) return ""
        val needsQuote = v != value ||
            v.startsWith("\"") || v.startsWith("'") || v.startsWith("[") || v.startsWith("{") ||
            v.startsWith("&") || v.startsWith("*") || v.startsWith("-") || v.startsWith("!") ||
            v.startsWith("|") || v.startsWith(">") || v.startsWith("%") || v.startsWith("@") ||
            v.contains(": ") || v.contains(" #") || v.endsWith(":") ||
            v.equals("true", true) || v.equals("false", true) || v.equals("null", true) ||
            v.toDoubleOrNull() != null
        return if (needsQuote) "\"" + v.replace("\"", "\\\"") + "\"" else v
    }

    fun unquote(raw: String): String {
        val v = raw.trim()
        return if (v.length >= 2 && ((v.first() == '"' && v.last() == '"') || (v.first() == '\'' && v.last() == '\''))) {
            v.substring(1, v.length - 1)
        } else {
            v
        }
    }

    /** 把 `a, b、c` 之类的输入拆成列表 */
    fun splitList(input: String): List<String> =
        input.split(',', '，', '、').map { it.trim() }.filter { it.isNotEmpty() }
}