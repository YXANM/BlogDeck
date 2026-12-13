package top.yxanm.blogdeck.data.post

import top.yxanm.blogdeck.data.site.SiteLinks
import java.io.File

/**
 * T4.2③：给文章改名，并把其它文章里指向它的站内链接一起改写。
 *
 * 为什么不能只改一个文件：
 * - 加密文章在两个目录各有一份（`posts/<名>.md` 密文 + `private-src/<名>.md` 明文源），
 *   只改一个的话下次构建会按旧名字又生成一份密文；
 * - 站内链接是硬编码路径（`[标题](/posts/<slug>/)`），改名后旧链接全变 404，
 *   而且编辑器体检只会报「文章不存在」，不会自动修。
 *
 * slug 没变的情况（只改大小写、或只改了会被 astro 删掉的标点）只移动文件，不改写链接。
 */
object PostRenamer {

    private const val POSTS = "src/content/posts"
    private const val PRIVATE = "src/content/private-src"

    /** 匹配 `/posts/<slug>/`，带不带结尾斜杠都行；后面必须断开，避免把 `/posts/a/b` 改坏 */
    private val POST_LINK = Regex("""(/posts/)([^/\s)"'?#]+)(/?)(?=[\s)"'#?.,]|$)""")

    data class FileChange(val relPath: String, val count: Int)

    data class Outcome(
        /** 改名后真正存在的相对路径 */
        val renamed: List<String> = emptyList(),
        /** 每个被改写的文件与条数 */
        val rewritten: List<FileChange> = emptyList(),
        val oldSlug: String = "",
        val newSlug: String = "",
        val error: String? = null
    ) {
        val linkCount: Int get() = rewritten.sumOf { it.count }
    }

    /** 用户输入的名字：允许带 `.md`，不许带路径分隔符、不许以点开头 */
    fun normalizeName(raw: String): String? {
        val name = raw.trim().removeSuffix(".md").trim()
        if (name.isEmpty()) return null
        if (name.contains('/') || name.contains('\\')) return null
        if (name.startsWith(".")) return null
        return name
    }

    /**
     * 只算出「哪些路径要移到哪」，不碰磁盘（单测直接测它，UI 的确认框也能先看明白）。
     * 返回 null 表示输入不合法。
     */
    fun plan(relPath: String, isBundle: Boolean, newName: String): List<Pair<String, String>>? {
        val base = normalizeName(newName) ?: return null
        val path = relPath.replace('\\', '/')
        // 文件：所在目录；目录式：文章目录本身
        val oldDir = if (isBundle) path.removeSuffix("/index.md") else path.substringBeforeLast('/', "")
        val oldName = if (isBundle) oldDir.substringAfterLast('/')
        else path.substringAfterLast('/').removeSuffix(".md")
        if (base == oldName) return emptyList()

        val moves = ArrayList<Pair<String, String>>(2)
        if (isBundle) {
            val newDir = if (oldDir.contains('/')) "${oldDir.substringBeforeLast('/')}/$base" else base
            moves.add(oldDir to newDir)
            // 加密文章的明文源目录同名，存在性交给 rename 判断
            when {
                oldDir.startsWith("$POSTS/") ->
                    moves.add(
                        PRIVATE + "/" + oldDir.removePrefix("$POSTS/") to
                            PRIVATE + "/" + newDir.removePrefix("$POSTS/")
                    )
                oldDir.startsWith("$PRIVATE/") ->
                    moves.add(
                        POSTS + "/" + oldDir.removePrefix("$PRIVATE/") to
                            POSTS + "/" + newDir.removePrefix("$PRIVATE/")
                    )
            }
        } else {
            moves.add(path to "$oldDir/$base.md")
            if (path.startsWith("$POSTS/")) {
                val privateDir = siblingDir(oldDir, POSTS, PRIVATE)
                moves.add("$privateDir/${path.substringAfterLast('/')}" to "$privateDir/$base.md")
            } else if (path.startsWith("$PRIVATE/")) {
                val postsDir = siblingDir(oldDir, PRIVATE, POSTS)
                moves.add("$postsDir/${path.substringAfterLast('/')}" to "$postsDir/$base.md")
            }
        }
        return moves
    }

    /** 真改名 + 批量改写。失败时尽量保持原样：先校验全部目标，再动磁盘 */
    fun rename(root: File, relPath: String, isBundle: Boolean, newName: String): Outcome {
        val moves = plan(relPath, isBundle, newName)
            ?: return Outcome(error = "名字不能为空、不能带 / 或 \\、不能以 . 开头")
        if (moves.isEmpty()) return Outcome(error = "名字没变")

        val effective = moves.filter { File(root, it.first).exists() }
        if (effective.isEmpty()) return Outcome(error = "找不到要改的文件：$relPath")
        effective.forEach { (from, target) ->
            val source = File(root, from)
            val existing = File(root, target)
            // 只改大小写时，Windows / 部分 Android 卷上「目标已存在」其实是同一个文件
            if (existing.exists() && !sameFile(source, existing)) {
                return Outcome(error = "已经有同名文件：$target")
            }
        }

        val oldSlug = SiteLinks.slugOf(relPath, isBundle)
        val newBase = normalizeName(newName)!!
        val newRelPath = if (isBundle) {
            val oldDir = relPath.removeSuffix("/index.md")
            val parent = oldDir.substringBeforeLast('/', "")
            (if (parent.isEmpty()) newBase else "$parent/$newBase") + "/index.md"
        } else {
            val parent = relPath.substringBeforeLast('/', "")
            (if (parent.isEmpty()) newBase else "$parent/$newBase") + ".md"
        }
        val newSlug = SiteLinks.slugOf(newRelPath, isBundle)
        if (newSlug.isEmpty()) return Outcome(error = "这个名字会被站点清成空 slug，换一个带字母或数字的")

        val renamed = ArrayList<String>(effective.size)
        effective.forEach { (from, to) ->
            val source = File(root, from)
            val target = File(root, to)
            target.parentFile?.mkdirs()
            val ok = if (sameFile(source, target)) {
                // 同一个文件、只是大小写不同：先挪到临时名再挪回来，否则某些卷上 rename 直接失败
                val temp = File(source.parentFile, source.name + ".renaming")
                source.renameTo(temp) && temp.renameTo(target)
            } else {
                source.renameTo(target)
            }
            if (!ok) return Outcome(error = "改名失败：$from → $to（可能有程序正占用文件）")
            renamed.add(to)
        }

        if (oldSlug == newSlug) {
            return Outcome(renamed = renamed, oldSlug = oldSlug, newSlug = newSlug)
        }

        val changes = ArrayList<FileChange>()
        contentFiles(root).forEach { file ->
            val text = runCatching { file.readText() }.getOrNull() ?: return@forEach
            val (next, count) = rewriteLinks(text, oldSlug, newSlug)
            if (count > 0 && next != text) {
                runCatching { file.writeText(next) }.onSuccess {
                    changes.add(FileChange(file.relativeTo(root).path.replace('\\', '/'), count))
                }
            }
        }
        return Outcome(
            renamed = renamed,
            rewritten = changes.sortedBy { it.relPath },
            oldSlug = oldSlug,
            newSlug = newSlug
        )
    }

    /**
     * 把正文里指向 [oldSlug] 的站内链接换成 [newSlug]，返回新文本与条数。
     * 围栏代码块里的示例链接不动——那是文档，不是真链接。
     */
    fun rewriteLinks(text: String, oldSlug: String, newSlug: String): Pair<String, Int> {
        if (oldSlug.isEmpty() || oldSlug.equals(newSlug, ignoreCase = true)) return text to 0
        var count = 0
        val out = StringBuilder(text.length)
        var inFence = false
        val lines = text.split('\n')
        lines.forEachIndexed { index, line ->
            val trimmed = line.trimStart()
            if (trimmed.startsWith("```")) {
                inFence = !inFence
                out.append(line)
            } else if (inFence) {
                out.append(line)
            } else {
                val replaced = POST_LINK.replace(line) { match ->
                    val segment = match.groupValues[2]
                    if (SiteLinks.decodeSegment(segment).equals(oldSlug, ignoreCase = true)) {
                        count++
                        match.groupValues[1] + SiteLinks.encodeSegment(newSlug) + match.groupValues[3]
                    } else {
                        match.value
                    }
                }
                out.append(replaced)
            }
            if (index != lines.lastIndex) out.append('\n')
        }
        return out.toString() to count
    }

    /** 同层镜像目录：`<root>/posts/a/b` 在另一边的 `<root>/private-src/a/b` */
    private fun siblingDir(dir: String, from: String, to: String): String {
        val rest = if (dir.length > from.length) dir.removePrefix(from).trimStart('/') else ""
        return if (rest.isEmpty()) to else "$to/$rest"
    }

    /** 两个路径是不是同一个文件（大小写不敏感，照顾 NTFS 与部分 Android 卷） */
    private fun sameFile(a: File, b: File): Boolean {
        val ca = runCatching { a.canonicalPath }.getOrDefault(a.absolutePath)
        val cb = runCatching { b.canonicalPath }.getOrDefault(b.absolutePath)
        return ca.equals(cb, ignoreCase = true)
    }

    /** `posts` 与 `private-src` 下的所有 markdown（含目录式文章） */
    private fun contentFiles(root: File): List<File> {        val out = ArrayList<File>()
        listOf(POSTS, PRIVATE).forEach { dir ->
            File(root, dir).walkTopDown()
                .filter { it.isFile && it.name.endsWith(".md") }
                .forEach { out.add(it) }
        }
        return out
    }
}
