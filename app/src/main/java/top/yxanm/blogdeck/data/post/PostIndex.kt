package top.yxanm.blogdeck.data.post

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 一篇文章。字段对齐站点 `src/content.config.ts` 的 posts schema，
 * 只取界面要用的那几个，解析不了的保持 null 而不是猜。
 */
data class PostItem(
    /** 相对仓库根，如 `src/content/posts/guide/index.md` */
    val relPath: String,
    val title: String,
    val published: String?,
    val publishOrder: Int,
    val draft: Boolean,
    val encrypted: Boolean,
    val pinned: Boolean,
    val category: String?,
    val tags: List<String>,
    val description: String?,
    /** 目录 bundle（`<目录>/index.md`） */
    val isBundle: Boolean,
    /** private-src 里有同名明文源，说明可改明文再走加密脚本 */
    val hasPlainSource: Boolean,
    /** private-src 有源、但 posts 里还没有对应密文产物 */
    val missingCipher: Boolean,
    val minutes: Int?,
    val words: Int?,
    val lastModified: Long
) {
    val fileName: String get() = relPath.substringAfterLast('/')
    val dirName: String get() = relPath.substringBeforeLast('/', "")
}

/** 一次扫描的结果。三个 Boolean 用来区分「没克隆」「克隆了但没这个目录」两种情况。 */
data class PostScan(
    val posts: List<PostItem> = emptyList(),
    val hasRepo: Boolean = false,
    val hasPostsDir: Boolean = false,
    val hasPrivateDir: Boolean = false,
    val error: String? = null
) {
    val published: List<PostItem> get() = posts.filter { !it.draft }
    val drafts: List<PostItem> get() = posts.filter { it.draft }
    val encrypted: List<PostItem> get() = posts.filter { it.encrypted }
    val pinned: List<PostItem> get() = posts.filter { it.pinned }
}

/**
 * 扫描 `src/content/posts` 与 `src/content/private-src`。
 *
 * 约定来自仓库实测：
 * - 普通文章 `posts/<名>.md`，目录 bundle 是 `posts/<目录>/index.md`；
 * - 加密文章：明文在 `private-src/<名>.md`，构建时由 `scripts/encrypt-posts.js`
 *   输出成 `posts/<名>.md`，正文以 `<!-- ENCRYPTED -->` 开头、frontmatter 带 `encrypted: true`；
 * - 置顶字段是 `pin: true`（不是 pinned），草稿是 `draft: true`；
 * - `.obsidian` 之类的隐藏目录不算文章。
 */
object PostIndex {

    private const val TAG = "BlogDeckPost"

    /** 读一篇文章的原始文本（含 frontmatter），编辑器直接编辑它。 */
    suspend fun read(root: File, relPath: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(root, relPath)
            require(file.isFile) { "文件不存在：$relPath" }
            file.readText()
        }
    }

    /** 写回。保留原文件编码（UTF-8）与内容，只做整体覆盖。 */
    suspend fun write(root: File, relPath: String, text: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(root, relPath)
            require(file.isFile) { "文件不存在：$relPath" }
            file.writeText(text)
            Log.i(TAG, "write $relPath ${text.length} chars")
            Unit
        }
    }

    suspend fun scan(root: File): PostScan = withContext(Dispatchers.IO) {
        runCatching {
            val postsDir = File(root, "src/content/posts")
            val privateDir = File(root, "src/content/private-src")
            val hasRepo = File(root, ".git").exists()
            if (!postsDir.isDirectory) {
                return@runCatching PostScan(hasRepo = hasRepo, hasPrivateDir = privateDir.isDirectory)
            }

            val plainSources = privateDir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".md") }
                ?.associateBy { it.name }
                ?: emptyMap()

            val items = mutableListOf<PostItem>()
            postsDir.listFiles()?.sortedBy { it.name }?.forEach { entry ->
                when {
                    entry.isDirectory && !entry.name.startsWith(".") -> {
                        val index = File(entry, "index.md")
                        if (index.isFile) {
                            parse(index, root, isBundle = true, plainSources = plainSources)?.let(items::add)
                        }
                    }

                    entry.isFile && entry.name.endsWith(".md") ->
                        parse(entry, root, isBundle = false, plainSources = plainSources)?.let(items::add)
                }
            }

            // 有明文源但还没生成密文（比如新写完还没构建过）
            val cipherNames = items.map { it.fileName }.toSet()
            plainSources.values.sortedBy { it.name }.forEach { file ->
                if (file.name !in cipherNames) {
                    parse(file, root, isBundle = false, plainSources = plainSources, fromPrivate = true)
                        ?.let(items::add)
                }
            }

            Log.i(
                TAG,
                "scan posts=${items.size} pinned=${items.count { it.pinned }} " +
                    "draft=${items.count { it.draft }} encrypted=${items.count { it.encrypted }} " +
                    "plain=${items.count { it.hasPlainSource }} missingCipher=${items.count { it.missingCipher }}"
            )
            PostScan(
                posts = items,
                hasRepo = hasRepo,
                hasPostsDir = true,
                hasPrivateDir = privateDir.isDirectory
            )
        }.getOrElse { e ->
            Log.w(TAG, "scan failed", e)
            PostScan(error = e.message ?: "扫描失败")
        }
    }

    private fun parse(
        file: File,
        root: File,
        isBundle: Boolean,
        plainSources: Map<String, File>,
        fromPrivate: Boolean = false
    ): PostItem? {
        val text = runCatching { file.readText() }.getOrNull() ?: return null
        val (front, body) = splitFrontmatter(text)
        val fm = parseFrontmatter(front)

        val dir = if (fromPrivate) "src/content/private-src" else {
            file.parentFile.absolutePath.removePrefix(root.absolutePath).trimStart(File.separatorChar)
        }
        val relPath = if (dir.isEmpty()) file.name else "$dir/${file.name}"

        val encrypted = fm.bool("encrypted") || CipherMarker.isCipherBody(body)
        val title = fm.str("title")?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
        val published = fm.str("published")
        return PostItem(
            relPath = relPath,
            title = title,
            published = published,
            publishOrder = orderOf(published),
            draft = fm.bool("draft"),
            encrypted = encrypted,
            pinned = fm.bool("pin"),
            category = fm.str("category")?.takeIf { it.isNotBlank() && it != "null" },
            tags = fm.list("tags"),
            description = fm.str("description")?.takeIf { it.isNotBlank() },
            isBundle = isBundle,
            hasPlainSource = plainSources.containsKey(file.name),
            missingCipher = fromPrivate,
            minutes = fm.int("minutes"),
            words = fm.int("words"),
            lastModified = file.lastModified()
        )
    }

    /** `2026-11-18` → 20261118，用于排序；解析不出来排到最后。 */
    private fun orderOf(published: String?): Int {
        val digits = published?.filter { it.isDigit() } ?: return 0
        return digits.take(8).toIntOrNull() ?: 0
    }

    private fun splitFrontmatter(text: String): Pair<String, String> {
        val normalized = text.replace("\r\n", "\n")
        if (!normalized.startsWith("---\n")) return "" to normalized
        val end = normalized.indexOf("\n---", startIndex = 4)
        if (end < 0) return "" to normalized
        val front = normalized.substring(4, end)
        val rest = normalized.substring(minOf(end + 4, normalized.length))
        return front to rest
    }

    // ---- frontmatter：只认 `key: value` 与 `key:\n  - item` 两种形状 ----

    private class Frontmatter(private val map: Map<String, String>, private val lists: Map<String, List<String>>) {
        fun str(key: String): String? = map[key]?.let { unquote(it) }
        fun bool(key: String): Boolean = str(key)?.equals("true", ignoreCase = true) == true
        fun int(key: String): Int? = str(key)?.toIntOrNull()
        fun list(key: String): List<String> = lists[key].orEmpty()
    }

    private fun unquote(raw: String): String {
        val v = raw.trim()
        return if (v.length >= 2 && ((v.first() == '"' && v.last() == '"') || (v.first() == '\'' && v.last() == '\''))) {
            v.substring(1, v.length - 1)
        } else {
            v
        }
    }

    private fun parseFrontmatter(front: String): Frontmatter {
        val map = mutableMapOf<String, String>()
        val lists = mutableMapOf<String, List<String>>()
        var pendingKey: String? = null
        val buffer = mutableListOf<String>()

        fun flush() {
            val key = pendingKey ?: return
            if (buffer.isNotEmpty()) lists[key] = buffer.map { unquote(it.removePrefix("-").trim()) }
            pendingKey = null
            buffer.clear()
        }

        front.lineSequence().forEach { rawLine ->
            val line = rawLine.trimEnd()
            if (line.isBlank() || line.trimStart().startsWith("#")) return@forEach
            val indented = rawLine.startsWith(" ") || rawLine.startsWith("\t")
            if (indented && line.trimStart().startsWith("-")) {
                buffer.add(line.trim())
                return@forEach
            }
            if (indented) return@forEach
            flush()
            val idx = line.indexOf(':')
            if (idx <= 0) return@forEach
            val key = line.substring(0, idx).trim()
            val value = line.substring(idx + 1).trim()
            if (value.isEmpty()) {
                pendingKey = key
            } else {
                map[key] = value
                // `tags: [a, b]` 行内写法
                if (value.startsWith("[") && value.endsWith("]")) {
                    val inner = value.substring(1, value.length - 1).trim()
                    lists[key] = if (inner.isEmpty()) {
                        emptyList()
                    } else {
                        inner.split(',').map { unquote(it.trim()) }.filter { it.isNotEmpty() }
                    }
                }
            }
        }
        flush()
        return Frontmatter(map, lists)
    }
}