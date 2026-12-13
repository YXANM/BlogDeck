package top.yxanm.blogdeck.data.post

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 新建文章向导的数据层（T3.1）。
 *
 * 四套模板的差别只有三件事：落到哪个目录、frontmatter 里多写哪几行、正文给什么骨架。
 * 目录与字段口径都来自仓库实测：
 * - 普通/置顶/动态都进 `src/content/posts/`；
 * - 加密文章明文进 `src/content/private-src/`，frontmatter 带 `password`，
 *   构建时 `scripts/encrypt-posts.js` 才会产出 `posts/<同名>.md` 的密文。
 */
enum class PostTemplate(
    val label: String,
    val hint: String,
    val dir: String
) {
    Normal(
        label = "普通文章",
        hint = "posts/<名>.md，常规长文",
        dir = "src/content/posts"
    ),
    Pinned(
        label = "置顶文章",
        hint = "多写一行 pin: true，列表里永远排最前",
        dir = "src/content/posts"
    ),
    Encrypted(
        label = "加密文章",
        hint = "明文写 private-src/，构建时加密成 posts/<名>.md",
        dir = "src/content/private-src"
    ),
    Moment(
        label = "动态文章",
        hint = "带「番组观察记 / 游戏进行时 / 旋律手账」骨架，适合随手记",
        dir = "src/content/posts"
    );

    val isEncrypted: Boolean get() = this == Encrypted
    val isPinned: Boolean get() = this == Pinned || this == Moment
}

data class NewPostSpec(
    val template: PostTemplate = PostTemplate.Normal,
    val title: String = "",
    val slug: String = "",
    val published: String = PostValidator.today(),
    val description: String = "",
    val tags: String = "",
    val category: String = "",
    val password: String = ""
)

object NewPost {

    private const val TAG = "BlogDeckNewPost"

    /** 动态模板的正文骨架，照搬现有 `动态 demo.md` 的分区 */
    private const val MOMENT_BODY = """## 番组观察记

- [ ] 

## 游戏进行时

- 

## 旋律手账

- 

## 次回预告·更新计划

- 
"""

    /** 文件名：留空就用标题；非法字符换 `-`，压掉多余空格，最多 60 字符 */
    fun fileNameOf(spec: NewPostSpec): String = sanitize(spec.slug.ifBlank { spec.title })

    fun sanitize(raw: String): String {
        var s = raw.trim().replace(Regex("""[/\\:*?"<>|\u0000-\u001f]"""), "-")
        s = s.replace(Regex("""\s+"""), " ")
        s = s.trim().trimEnd('.')
        if (s.length > 60) s = s.take(60).trim()
        return s
    }

    fun relPathOf(spec: NewPostSpec): String = "${spec.template.dir}/${fileNameOf(spec)}.md"

    /** 目标文件已经存在时给个可用的替代名：`标题-2`、`标题-3`… */
    fun suggestFreeName(root: File, spec: NewPostSpec): String {
        val base = fileNameOf(spec).ifBlank { "untitled" }
        val dir = File(root, spec.template.dir)
        if (!File(dir, "$base.md").exists()) return base
        var index = 2
        while (index < 100) {
            val candidate = "$base-$index"
            if (!File(dir, "$candidate.md").exists()) return candidate
            index++
        }
        return "$base-${System.currentTimeMillis() % 1000}"
    }

    fun validate(root: File, spec: NewPostSpec): List<String> {
        val issues = ArrayList<String>()
        if (spec.title.isBlank()) issues.add("标题不能为空")
        val name = fileNameOf(spec)
        if (name.isBlank()) {
            issues.add("文件名不能为空（会直接用标题生成，也可以自己填）")
        } else if (File(File(root, spec.template.dir), "$name.md").exists()) {
            issues.add("$name.md 已经存在了，换个名字或在「文件名」里改")
        }
        if (!PostValidator.isDate(spec.published)) {
            issues.add("发布日期得是 2026-12-12 这种格式")
        }
        if (spec.template.isEncrypted) {
            val pwd = spec.password.trim()
            when {
                pwd.isEmpty() -> issues.add("加密文章必须设密码，否则构建时会被直接跳过")
                pwd.length < PostValidator.MIN_PASSWORD ->
                    issues.add("密码太短了，至少 ${PostValidator.MIN_PASSWORD} 位")
                pwd.contains(' ') -> issues.add("密码里不要带空格")
            }
        }
        if (!root.isDirectory) issues.add("仓库目录不存在：${root.absolutePath}")
        return issues
    }

    /** 完整的文章文本：frontmatter + 正文骨架 */
    fun build(spec: NewPostSpec): String {
        val fm = StringBuilder("---\n")
        fm.append("title: ").append(Frontmatter.quoteIfNeeded(spec.title.trim())).append('\n')
        fm.append("published: ").append(spec.published.trim()).append('\n')
        if (spec.description.isNotBlank()) {
            fm.append("description: ").append(Frontmatter.quoteIfNeeded(spec.description.trim())).append('\n')
        }
        val tags = Frontmatter.splitList(spec.tags)
        if (tags.isEmpty()) {
            fm.append("tags: []\n")
        } else {
            fm.append("tags:\n")
            tags.forEach { fm.append("  - ").append(Frontmatter.quoteIfNeeded(it)).append('\n') }
        }
        if (spec.category.isNotBlank()) {
            fm.append("category: ").append(Frontmatter.quoteIfNeeded(spec.category.trim())).append('\n')
        }
        fm.append("draft: false\n")
        if (spec.template.isPinned) fm.append("pin: true\n")
        if (spec.template.isEncrypted) {
            fm.append("encrypted: true\n")
            // 密码放在明文源里：脚本读完就剔掉，不会进 posts/
            fm.append("password: ").append(Frontmatter.quoteIfNeeded(spec.password.trim())).append('\n')
        }
        fm.append("---\n")

        val body = if (spec.template == PostTemplate.Moment) MOMENT_BODY else ""
        return fm.toString() + body
    }

    /** 写文件；返回相对仓库根的路径（编辑器直接吃这个） */
    suspend fun create(root: File, spec: NewPostSpec): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val problems = validate(root, spec)
            require(problems.isEmpty()) { problems.joinToString("；") }
            val relPath = relPathOf(spec)
            val file = File(root, relPath)
            file.parentFile?.mkdirs()
            file.writeText(build(spec))
            Log.i(TAG, "create $relPath ${file.length()} bytes")
            relPath
        }
    }
}