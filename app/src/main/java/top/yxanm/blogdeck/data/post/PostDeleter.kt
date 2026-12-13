package top.yxanm.blogdeck.data.post

import java.io.File

/**
 * T4.5②：删除一篇文章。
 *
 * 一篇「文章」在仓库里可能有两个落点：`src/content/posts/<名>.md`（线上用的密文或普通文章）
 * 和 `src/content/private-src/<名>.md`（加密文章的明文源）。只删一个的话，
 * 加密文章下次构建会从明文源又生成一份密文，看起来像「删不掉」，所以这里成对处理。
 *
 * 目录式文章（`<目录>/index.md`）删整个目录，避免留下没有 index 的孤儿目录。
 */
object PostDeleter {

    const val POSTS_PREFIX = "src/content/posts/"
    const val PRIVATE_PREFIX = "src/content/private-src/"

    /** 算出这篇对应的所有落点（相对仓库根），按「先本体、后配对」排序 */
    fun targetsOf(relPath: String, isBundle: Boolean = relPath.endsWith("/index.md")): List<String> {
        val out = LinkedHashSet<String>()
        if (isBundle) {
            val dir = relPath.removeSuffix("/index.md")
            out.add(dir)
            val name = dir.substringAfterLast('/')
            out.add(PRIVATE_PREFIX + name)
        } else {
            out.add(relPath)
            val name = relPath.substringAfterLast('/')
            when {
                relPath.startsWith(POSTS_PREFIX) -> out.add(PRIVATE_PREFIX + name)
                relPath.startsWith(PRIVATE_PREFIX) -> out.add(POSTS_PREFIX + name)
            }
        }
        return out.toList()
    }

    /** 真的删，返回删掉的相对路径；不存在的落点会被跳过 */
    fun delete(repoRoot: File, relPath: String, isBundle: Boolean = relPath.endsWith("/index.md")): List<String> {
        val removed = ArrayList<String>(2)
        targetsOf(relPath, isBundle).forEach { rel ->
            val target = File(repoRoot, rel)
            if (!target.exists()) return@forEach
            val ok = if (target.isDirectory) target.deleteRecursively() else target.delete()
            if (ok) removed.add(rel)
        }
        return removed
    }
}