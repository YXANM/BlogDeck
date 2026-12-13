package top.yxanm.blogdeck.data.site

import top.yxanm.blogdeck.data.post.PostItem
import java.io.File

/**
 * 链接面板里的「站点页面」（T4.2①）。
 *
 * 两件事都按仓库与站点源码来，不写死列表：
 * - 静态页：`src/pages` 下真有的 `.astro` 才算（跳过 `[slug]` 这类动态路由、首页 `index`、`404`），
 *   以后加 `/friends/` 这种页面不用改 APP
 * - 标签 / 分类：本站把它们做成归档页的查询参数（`/archive/?tag=…`、`/archive/?category=…`），
 *   口径见 `src/utils/url-utils.ts` 的 `getTagUrl` / `getCategoryUrl`——所以不该生成 `/tags/<x>/`
 */
data class SiteLink(
    val title: String,
    val path: String,
    val kind: Kind
) {
    enum class Kind(val label: String) {
        PAGE("页面"),
        TAG("标签"),
        CATEGORY("分类")
    }
}

object SitePages {

    /** 中文站常用的几个页面给个中文名，其余直接用文件名 */
    private val PAGE_TITLES = mapOf(
        "about" to "关于",
        "archive" to "归档",
        "friends" to "友链",
        "links" to "友链",
        "search" to "搜索"
    )

    /** `index` 是首页、`404` 不进正文链接、后面两个是 `.ts` 路由不是页面 */
    private val SKIP = setOf("index", "404", "robots.txt", "rss.xml")

    fun staticNames(root: File): List<String> {
        val files = File(root, "src/pages").listFiles() ?: return emptyList()
        return files
            .filter { it.isFile && it.name.endsWith(".astro") }
            .map { it.name.removeSuffix(".astro") }
            .filter { it.isNotEmpty() && !it.startsWith("[") && it !in SKIP }
            .sortedWith(compareBy({ if (it == "archive") 0 else 1 }, { it }))
    }

    fun pages(config: SiteConfig, names: List<String>): List<SiteLink> =
        names.map { name ->
            SiteLink(
                title = PAGE_TITLES[name] ?: name,
                path = SiteLinks.pagePath(config, name),
                kind = SiteLink.Kind.PAGE
            )
        }

    fun tags(config: SiteConfig, posts: List<PostItem>): List<SiteLink> =
        distinct(posts.flatMap { it.tags }).map { tag ->
            SiteLink(
                title = "标签：$tag",
                path = SiteLinks.archiveFilterPath(config, "tag", tag),
                kind = SiteLink.Kind.TAG
            )
        }

    fun categories(config: SiteConfig, posts: List<PostItem>): List<SiteLink> =
        distinct(posts.mapNotNull { it.category }).map { category ->
            SiteLink(
                title = "分类：$category",
                path = SiteLinks.archiveFilterPath(config, "category", category),
                kind = SiteLink.Kind.CATEGORY
            )
        }

    /** 首页 + 静态页 + 标签 + 分类，顺序就是面板里的顺序 */
    fun of(root: File, config: SiteConfig, posts: List<PostItem>): List<SiteLink> =
        listOf(SiteLink("首页", SiteLinks.pagePath(config), SiteLink.Kind.PAGE)) +
            pages(config, staticNames(root)) +
            tags(config, posts) +
            categories(config, posts)

    /** 去重但不改大小写：`Game` 与 `game` 在站点上是同一个标签 */
    private fun distinct(values: List<String>): List<String> {
        val seen = HashMap<String, String>()
        values.forEach { raw ->
            val value = raw.trim()
            if (value.isEmpty()) return@forEach
            seen.putIfAbsent(value.lowercase(), value)
        }
        return seen.values.sortedBy { it.lowercase() }
    }
}
