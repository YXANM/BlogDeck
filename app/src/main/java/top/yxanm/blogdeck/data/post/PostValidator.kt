package top.yxanm.blogdeck.data.post

import top.yxanm.blogdeck.data.site.SiteLinks
import java.io.File

/**
 * 提交/保存前的 frontmatter 校验（T2.4）。
 *
 * 规则对齐仓库 `src/content/config.ts` 的 posts schema：title 必填、published 必须是日期、
 * `tags:` 不能是空值（YAML null 会让整站 content 校验失败）、pin/draft/encrypted 必须是布尔；
 * 另外管两条加密红线：密文必须带 `<!-- ENCRYPTED -->`、密文里不能留 `password`。
 *
 * 能一键修好的问题带 `fix`，UI 上给「修复」按钮，修完仍走行级写回。
 */
enum class IssueLevel { Error, Warning }

data class PostIssue(
    val level: IssueLevel,
    val key: String?,
    val message: String,
    val fixLabel: String? = null,
    /** 传入整篇文本，返回修好的整篇文本 */
    val fix: ((String) -> String)? = null
) {
    val fixable: Boolean get() = fix != null
}

object PostValidator {

    /** 加密文章密码下限，和新建向导「至少 4 位」保持一致 */
    const val MIN_PASSWORD = 4

    private val dateRegex = Regex("""^(\d{4})-(\d{1,2})-(\d{1,2})([ T].*)?$""")

    fun errors(text: String, relPath: String, root: File? = null): List<PostIssue> =
        validate(text, relPath, root).filter { it.level == IssueLevel.Error }

    fun validate(text: String, relPath: String, root: File? = null): List<PostIssue> {
        val issues = ArrayList<PostIssue>()
        val doc = Frontmatter.parse(text)
        if (doc == null) {
            issues.add(
                PostIssue(
                    IssueLevel.Error,
                    null,
                    "缺少 frontmatter：文件开头要有 --- 包裹的字段块",
                    "补一个最小 frontmatter",
                    { t -> "---\ntitle: 未命名\npublished: ${today()}\ntags: []\n---\n" + t }
                )
            )
            return issues
        }

        val title = doc.str("title")
        if (title.isNullOrBlank()) {
            issues.add(PostIssue(IssueLevel.Error, "title", "title 必填且不能为空"))
        }

        val published = doc.str("published")
        when {
            published.isNullOrBlank() -> issues.add(PostIssue(IssueLevel.Error, "published", "published 必填（YYYY-MM-DD）"))
            !isDate(published) -> issues.add(PostIssue(IssueLevel.Error, "published", "published 不是可解析的日期：$published"))
        }

        // tags: 允许缺失或 []，但不允许空值（`tags:` 后面没东西 → YAML null → 整站校验失败）
        doc.entry("tags")?.let { entry ->
            if (entry.isNullValue) {
                issues.add(
                    PostIssue(
                        IssueLevel.Error,
                        "tags",
                        "tags: 后面是空的，YAML 会读成 null，构建时整站校验失败",
                        "改成 []",
                        { t -> Frontmatter.set(t, "tags", "[]") }
                    )
                )
            }
        }

        listOf("pin", "draft", "encrypted").forEach { key ->
            val entry = doc.entry(key) ?: return@forEach
            val v = entry.value
            if (v == null || !(v.equals("true", true) || v.equals("false", true))) {
                issues.add(
                    PostIssue(
                        IssueLevel.Error,
                        key,
                        "$key 必须是 true 或 false（当前：${v ?: "空值"}）",
                        "改成 false",
                        { t -> Frontmatter.setBool(t, key, false) }
                    )
                )
            }
        }

        listOf("words", "minutes").forEach { key ->
            val entry = doc.entry(key) ?: return@forEach
            val v = entry.value
            if (v == null || v.toIntOrNull() == null || v.toInt() < 0) {
                issues.add(
                    PostIssue(
                        IssueLevel.Error,
                        key,
                        "$key 必须是非负整数（当前：${v ?: "空值"}），schema 里是数字",
                        "改成 0",
                        { t -> Frontmatter.set(t, key, "0") }
                    )
                )
            }
        }

        doc.entry("lang")?.let { entry ->
            if (entry.isNullValue) {
                issues.add(PostIssue(IssueLevel.Warning, "lang", "lang: 是空值，建议留空整行或写成 zh_CN"))
            }
        }

        val isCipher = relPath.substringAfterLast('/').endsWith(".md") &&
            relPath.contains("/posts/") && doc.bool("encrypted")
        val body = bodyOf(text)
        if (isCipher) {
            if (!CipherMarker.isCipherBody(body)) {
                issues.add(
                    PostIssue(
                        IssueLevel.Error,
                        "encrypted",
                        "这是密文产物，但正文没有 ${CipherMarker.PREFIX} … --> 标记（构建脚本会漏掉它）"
                    )
                )
            }
            if (doc.has("password")) {
                issues.add(
                    PostIssue(
                        IssueLevel.Error,
                        "password",
                        "密文产物里不能留 password 行，会明文泄漏密码",
                        "删掉 password 行",
                        { t -> removeKey(t, "password") }
                    )
                )
            }
        }

        val isPlain = relPath.contains("/private-src/")
        if (isPlain) {
            val pwd = doc.str("password")
            when {
                pwd.isNullOrBlank() -> issues.add(
                    PostIssue(
                        IssueLevel.Error,
                        "password",
                        "private-src 的明文源必须有 password，否则构建时脚本会「未配置密码，跳过」"
                    )
                )
                // 与新建向导同一口径（T4.1①）：脚本只要求非空，太短的密码线上等于没锁
                pwd.trim().length < MIN_PASSWORD -> issues.add(
                    PostIssue(
                        IssueLevel.Error,
                        "password",
                        "密码只有 ${pwd.trim().length} 位，至少 $MIN_PASSWORD 位；构建脚本不会拦，但这种密码线上等于没锁"
                    )
                )
                pwd.trim().contains(' ') -> issues.add(
                    PostIssue(
                        IssueLevel.Error,
                        "password",
                        "密码里有空格：密码门按原样逐字比对，带空格很容易输不对"
                    )
                )
            }
        }

        if (!isCipher && body.isBlank()) {
            if (isPlain) {
                // 构建时 encrypt-posts.js 直接「⚠️ 正文为空，跳过」，线上不会出这篇，
                // 而旧密文会留在 posts 里（源文件还在，脚本不清理），所以不能只是提醒
                issues.add(
                    PostIssue(
                        IssueLevel.Error,
                        null,
                        "正文是空的：构建时加密脚本会跳过这篇（日志「正文为空，跳过」），线上不会出现，旧密文还会留着"
                    )
                )
            } else {
                issues.add(PostIssue(IssueLevel.Warning, null, "正文是空的，构建出来是一篇空文章"))
            }
        }

        // T3.2：图片引用能不能真的找到文件（构建时缺图就是一张空图）
        if (root != null) issues.addAll(checkImages(root, relPath, body))

        // T3.3：站内文章链接会不会 404（草稿、改名后残留的旧链接、少结尾斜杠）
        if (root != null) issues.addAll(checkLinks(root, relPath, body))

        // T4.2④：两篇文件算出同一个 slug，线上只能剩一篇
        if (root != null) issues.addAll(checkSlugCollisions(root))

        return issues
    }

    /**
     * 站内链接体检：`/posts/<slug>/` 这种必须能在 `src/content/posts` 里找到对应文章，
     * 而且那篇不能是草稿（草稿不产出页面）。结尾斜杠也管，站点是 `trailingSlash: "always"`。
     */
    private fun checkLinks(root: File, relPath: String, body: String): List<PostIssue> {
        val result = ArrayList<PostIssue>()
        val config = SiteLinks.readConfig(root)
        val postsDir = File(root, "src/content/posts")
        val known = knownPosts(postsDir)
        SiteLinks.linksIn(body).forEach { href ->
            val slug = SiteLinks.slugOfLink(config, href) ?: return@forEach
            val target = known[slug]
            when {
                target == null -> result.add(
                    PostIssue(
                        IssueLevel.Warning,
                        "link",
                        "站内链接指向的文章不存在：$href（构建后是 404）"
                    )
                )

                target.draft -> result.add(
                    PostIssue(
                        IssueLevel.Warning,
                        "link",
                        "站内链接指向草稿「$slug」，草稿不产出页面，构建后会 404"
                    )
                )
            }
            if (config.trailingSlash && !href.substringBefore('#').substringBefore('?').endsWith("/")) {
                result.add(
                    PostIssue(
                        IssueLevel.Warning,
                        "link",
                        "站内链接结尾少了 /：$href（站点 trailingSlash 是 always）"
                    )
                )
            }
        }
        return result
    }

    private class LinkTarget(val files: List<String>, val draft: Boolean)

    /** slug → 算出它的文件（正常 1 个；大于 1 就是 T4.2④ 要报的冲突） */
    private fun slugIndex(postsDir: File): Map<String, List<Pair<String, Boolean>>> {
        val map = LinkedHashMap<String, MutableList<Pair<String, Boolean>>>()
        postsDir.listFiles()?.sortedBy { it.name }?.forEach { entry ->
            val rel = when {
                entry.isDirectory && !entry.name.startsWith(".") -> {
                    if (!File(entry, "index.md").isFile) return@forEach
                    "${entry.name}/index.md"
                }

                entry.isFile && entry.name.endsWith(".md") -> entry.name
                else -> return@forEach
            }
            val file = File(postsDir, rel)
            val slug = SiteLinks.slugOf(rel, rel.endsWith("/index.md"))
            map.getOrPut(slug) { mutableListOf() }.add(rel to isDraft(file))
        }
        return map
    }

    private fun knownPosts(postsDir: File): Map<String, LinkTarget> =
        slugIndex(postsDir).mapValues { (_, files) ->
            LinkTarget(files.map { it.first }, files.any { it.second })
        }

    /** T4.2④：两篇文件算出同一个 slug（大小写、全角标点、空格都可能是元凶） */
    private fun checkSlugCollisions(root: File): List<PostIssue> {
        val postsDir = File(root, "src/content/posts")
        return slugIndex(postsDir)
            .filter { it.value.size > 1 }
            .map { (slug, files) ->
                PostIssue(
                    IssueLevel.Warning,
                    "slug",
                    "两篇文件算出同一个 slug「$slug」：" +
                        files.joinToString("、") { it.first.removeSuffix("/index.md") + if (it.first.endsWith("/index.md")) "/" else "" } +
                        "；线上 /posts/$slug/ 只会剩一篇，另一篇被盖掉，建议改名"
                )
            }
    }

    private fun isDraft(file: File): Boolean =
        runCatching { Frontmatter.parse(file.readText())?.bool("draft") == true }.getOrDefault(false)

    private fun checkImages(root: File, relPath: String, body: String): List<PostIssue> {
        val result = ArrayList<PostIssue>()
        PostImages.linksIn(body).forEach { link ->
            val target = PostImages.resolveLocal(root, relPath, link) ?: return@forEach
            if (!target.isFile) {
                result.add(
                    PostIssue(
                        IssueLevel.Warning,
                        "image",
                        "图片找不到：$link（构建后这里会是裂图）"
                    )
                )
            }
            if (PostImages.hasNonAsciiOrUpper(link)) {
                result.add(
                    PostIssue(
                        IssueLevel.Warning,
                        "image",
                        "路径里有中文或大写：$link（GitHub Pages 区分大小写，建议改成英文小写）"
                    )
                )
            }
        }
        return result
    }

    /** 正文（frontmatter 闭合 `---` 之后的部分） */
    fun bodyOf(text: String): String {
        val doc = Frontmatter.parse(text) ?: return text
        val lines = text.split('\n')
        if (doc.endLine >= lines.size - 1) return ""
        return lines.subList(doc.endLine + 1, lines.size).joinToString("\n")
    }

    fun isDate(value: String): Boolean {
        val m = dateRegex.find(value.trim()) ?: return false
        val month = m.groupValues[2].toIntOrNull() ?: return false
        val day = m.groupValues[3].toIntOrNull() ?: return false
        return month in 1..12 && day in 1..31
    }

    /** 把能修的问题一次性修掉；返回修好的文本与剩余问题 */
    fun applyAllFixes(text: String, relPath: String): Pair<String, List<PostIssue>> {
        var current = text
        repeat(3) {
            val fixable = validate(current, relPath).firstOrNull { it.fixable } ?: return current to validate(current, relPath)
            current = fixable.fix!!.invoke(current)
        }
        return current to validate(current, relPath)
    }

    private fun removeKey(text: String, key: String): String {
        val doc = Frontmatter.parse(text) ?: return text
        val entry = doc.entry(key) ?: return text
        val lines = text.split('\n').toMutableList()
        val index = lines.indexOfFirst { it == entry.rawLines.first() }
        if (index < 0) return text
        lines.subList(index, index + entry.rawLines.size).clear()
        return lines.joinToString("\n")
    }

    fun today(): String {
        val cal = java.util.Calendar.getInstance()
        val y = cal.get(java.util.Calendar.YEAR)
        val m = cal.get(java.util.Calendar.MONTH) + 1
        val d = cal.get(java.util.Calendar.DAY_OF_MONTH)
        return "%04d-%02d-%02d".format(y, m, d)
    }
}