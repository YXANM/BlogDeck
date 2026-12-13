package top.yxanm.blogdeck.data.post

import java.io.File

/**
 * 构建后的密文核对（T4.1②）。
 *
 * `scripts/encrypt-posts.js` 遇到「正文为空 / 没有密码 / 缺 frontmatter」只会打一行
 * `⚠️ …跳过` 就 continue，构建整体仍然是成功的：站点照常上线，只是这篇不见了。
 * 所以构建结束后要拿仓库自己核对一遍：
 *
 * - 源：`src/content/private-src/` 顶层的 `.md`（脚本本身不递归）
 * - 密文：`src/content/posts/` 顶层的 `.md`，正文以 `<!-- ENCRYPTED` 开头
 *
 * 两边按**同名文件**对：脚本写产物时沿用源文件名，名字对不上就等于没生成。
 */
object CipherAudit {

    const val SRC_DIR = "src/content/private-src"
    const val POSTS_DIR = "src/content/posts"

    /**
     * @param sources 私有源篇名（不含目录）
     * @param ciphers 带密文标记的产物篇名
     * @param missing 有源、产物里没有同名密文 —— 这篇线上不会出现
     * @param orphan  有密文、源已经没了 —— 脚本清理阶段没跑到，或上次构建半路失败
     */
    data class Report(
        val sources: List<String>,
        val ciphers: List<String>,
        val missing: List<String>,
        val orphan: List<String>
    ) {
        /** 两边对得上（空仓库也算对得上） */
        val ok: Boolean get() = missing.isEmpty() && orphan.isEmpty()

        /** 仓库里压根没有加密文章：这种时候整张卡都不该出现 */
        val hasAny: Boolean get() = sources.isNotEmpty() || ciphers.isNotEmpty()

        /** 一句话结论，卡片正文直接用它 */
        val summary: String
            get() = when {
                !hasAny -> "仓库里没有加密文章。"
                ok -> "私有源 ${sources.size} 篇，密文产物 ${ciphers.size} 篇，一一对上。"
                else -> buildString {
                    append("私有源 ${sources.size} 篇，密文产物 ${ciphers.size} 篇。")
                    if (missing.isNotEmpty()) append(" 缺密文 ${missing.size} 篇。")
                    if (orphan.isNotEmpty()) append(" 残留 ${orphan.size} 篇。")
                }
            }
    }

    /** 扫仓库；目录不存在时按「没有加密文章」处理，不抛异常 */
    fun scan(repoRoot: File): Report {
        val sources = mdNames(File(repoRoot, SRC_DIR))
        val ciphers = mdNames(File(repoRoot, POSTS_DIR)).filter { isCipher(File(repoRoot, "$POSTS_DIR/$it")) }
        return classify(sources, ciphers)
    }

    /** 纯逻辑部分：名字集合对账 */
    fun classify(sources: List<String>, ciphers: List<String>): Report {
        val src = sources.distinct().sorted()
        val out = ciphers.distinct().sorted()
        return Report(
            sources = src,
            ciphers = out,
            missing = src.filterNot { it in out },
            orphan = out.filterNot { it in src }
        )
    }

    /** 正文（跳 frontmatter）是不是以密文标记开头，判定与编辑器里那条提醒同一套规则 */
    fun isCipher(file: File): Boolean = runCatching {
        CipherMarker.isCipherBody(PostValidator.bodyOf(file.readText()))
    }.getOrDefault(false)

    private fun mdNames(dir: File): List<String> =
        dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".md", ignoreCase = true) }
            ?.map { it.name }
            ?: emptyList()
}
