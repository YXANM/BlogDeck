package top.yxanm.blogdeck.data.site

import top.yxanm.blogdeck.data.post.IssueLevel
import java.io.File

/**
 * T5.3：关于页 `src/content/spec/about.md` 的读写与 frontmatter 体检。
 *
 * 关于页不是 posts 集合：Astro 的 spec 集合 schema 是空对象，`about.astro` 只渲染正文，
 * 所以这里不要求 title / published，也不把未知字段当错误。真正会让构建出问题的是
 * 文件开头有 `---` 却没有闭合，或者 frontmatter 里出现 `title` 缺冒号、重复键这类行。
 *
 * 保存时先写 `.bdk-tmp` 再换名；写之前再跑一次校验，防止绕过 UI 写坏文件。
 */
object SiteAboutPage {

    const val REL_PATH = "src/content/spec/about.md"

    data class Stats(
        val hasFrontmatter: Boolean,
        val fieldCount: Int,
        /** 去掉 frontmatter 后的正文字符数（含换行） */
        val bodyChars: Int
    )

    data class Issue(
        val level: IssueLevel,
        val message: String
    )

    fun read(repoRoot: File): Result<String> = runCatching {
        val file = File(repoRoot, REL_PATH)
        if (!file.isFile) error("找不到 $REL_PATH")
        file.readText()
    }

    /**
     * 保存关于页。frontmatter 硬错误会直接拒绝写盘，避免把整站 content 校验弄挂。
     * 正文为空只是提醒（构建不会报错，但关于页会变空），不在这里拦。
     */
    fun write(repoRoot: File, text: String): Result<Unit> = runCatching {
        val file = File(repoRoot, REL_PATH)
        if (!file.isFile) error("找不到 $REL_PATH")
        val errors = validate(text).filter { it.level == IssueLevel.Error }
        if (errors.isNotEmpty()) {
            error(errors.joinToString("；") { it.message })
        }

        val tmp = File(file.parentFile, "${file.name}.bdk-tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            file.writeText(text)
            tmp.delete()
        }
    }

    fun inspect(text: String): Stats {
        val lines = normalize(text).split('\n')
        val end = frontmatterEnd(lines)
        return if (end == null) {
            Stats(hasFrontmatter = false, fieldCount = 0, bodyChars = text.length)
        } else if (end < 0) {
            Stats(hasFrontmatter = true, fieldCount = 0, bodyChars = 0)
        } else {
            val body = lines.subList(end + 1, lines.size).joinToString("\n")
            Stats(
                hasFrontmatter = true,
                fieldCount = topLevelKeys(lines, 1, end).size,
                bodyChars = body.length
            )
        }
    }

    /**
     * 只做「会让 Astro 读 frontmatter 失败」的检查：
     * - 开头有 `---` 但没闭合；
     * - frontmatter 里的顶层行没有 `key:`；
     * - 重复的顶层 key；
     * - 缩进行出现在任何 key 之前，或用了 Tab 缩进。
     *
     * 空 frontmatter、没有 frontmatter 都算通过。spec schema 是空对象，
     * 有字段时给一条提醒：这些字段不会出现在 about.astro 的渲染结果里。
     */
    fun validate(text: String): List<Issue> {
        val lines = normalize(text).split('\n')
        val issues = ArrayList<Issue>()
        val end = frontmatterEnd(lines)
        if (end == null) {
            if (normalize(text).isBlank()) {
                issues.add(Issue(IssueLevel.Warning, "正文是空的；构建不会报错，但关于页只剩一个空壳"))
            }
            return issues
        }
        if (end < 0) {
            issues.add(
                Issue(
                    IssueLevel.Error,
                    "frontmatter 没有闭合的 ---：文件开头有 ---，构建会把它当 frontmatter，后面整篇都可能读不出来"
                )
            )
            return issues
        }

        val fields = topLevelKeys(lines, 1, end)
        var currentKey: String? = null
        for (i in 1 until end) {
            val raw = lines[i]
            val line = raw.trimEnd()
            if (line.isBlank() || line.trimStart().startsWith("#")) continue
            val indented = raw.startsWith(" ") || raw.startsWith("\t")
            if (indented) {
                if (currentKey == null) {
                    issues.add(
                        Issue(
                            IssueLevel.Error,
                            "frontmatter 第 ${i + 1} 行缩进了，但上面还没有字段名"
                        )
                    )
                }
                if (raw.startsWith("\t")) {
                    issues.add(
                        Issue(
                            IssueLevel.Error,
                            "frontmatter 第 ${i + 1} 行用了 Tab 缩进；YAML 只认空格"
                        )
                    )
                }
                continue
            }

            val colon = line.indexOf(':')
            if (colon <= 0) {
                issues.add(
                    Issue(
                        IssueLevel.Error,
                        "frontmatter 第 ${i + 1} 行不是 key: value：$line"
                    )
                )
                currentKey = null
                continue
            }
            val key = line.substring(0, colon).trim()
            if (key.isEmpty()) {
                issues.add(
                    Issue(
                        IssueLevel.Error,
                        "frontmatter 第 ${i + 1} 行的字段名是空的"
                    )
                )
                currentKey = null
                continue
            }
            if (key in fields.keys && fields[key] != i) {
                issues.add(
                    Issue(
                        IssueLevel.Error,
                        "frontmatter 字段重复：$key（第 ${fields[key]!! + 1} 行与第 ${i + 1} 行）"
                    )
                )
            }
            currentKey = key
        }

        if (fields.isNotEmpty()) {
            issues.add(
                Issue(
                    IssueLevel.Warning,
                    "spec 集合的 schema 是空对象：frontmatter 里的 ${fields.size} 个字段不会渲染，关于页内容请写在正文"
                )
            )
        }

        val body = lines.subList(end + 1, lines.size).joinToString("\n")
        if (body.isBlank()) {
            issues.add(Issue(IssueLevel.Warning, "正文是空的；构建不会报错，但关于页只剩一个空壳"))
        }
        return issues
    }

    /** 顶层 key → 它所在行号（0-based）；缩进行、注释和空行不算字段 */
    private fun topLevelKeys(lines: List<String>, start: Int, end: Int): Map<String, Int> {
        val keys = LinkedHashMap<String, Int>()
        for (i in start until end) {
            val raw = lines[i]
            if (raw.isBlank() || raw.startsWith(" ") || raw.startsWith("\t")) continue
            val line = raw.trimEnd()
            if (line.startsWith("#")) continue
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val key = line.substring(0, colon).trim()
            if (key.isNotEmpty()) keys.putIfAbsent(key, i)
        }
        return keys
    }

    /** 没有 frontmatter 返回 null；开头有 `---` 但没闭合返回 -1 */
    private fun frontmatterEnd(lines: List<String>): Int? {
        if (lines.firstOrNull()?.trimEnd() != "---") return null
        for (i in 1 until lines.size) {
            if (lines[i].trimEnd() == "---") return i
        }
        return -1
    }

    private fun normalize(text: String): String =
        text.replace("\r\n", "\n").replace('\r', '\n')
}
