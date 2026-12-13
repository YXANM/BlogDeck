package top.yxanm.blogdeck.data.site

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import top.yxanm.blogdeck.data.post.PostItem
import java.io.File

/**
 * T4.2①：站点页面 / 标签 / 分类链接的口径。
 * 本站没有 `/tags/` 路由，标签与分类都是 `/archive/?tag=…` 这种查询参数（`url-utils.ts`），
 * 所以这里钉的是「跟站点源码一致」，而不是「看起来像 Fuwari」。
 */
class SitePagesTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val rootConfig = SiteConfig("https://example.org", "/", true, "test")
    private val subConfig = SiteConfig("https://example.com", "/blog/", true, "test")

    private fun post(
        title: String = "t",
        tags: List<String> = emptyList(),
        category: String? = null,
        draft: Boolean = false
    ) = PostItem(
        relPath = "src/content/posts/$title.md",
        title = title,
        published = "2026-01-01",
        publishOrder = 0,
        draft = draft,
        encrypted = false,
        pinned = false,
        category = category,
        tags = tags,
        description = null,
        isBundle = false,
        hasPlainSource = false,
        missingCipher = false,
        minutes = null,
        words = null,
        lastModified = 0L
    )

    @Test
    fun `静态页路径跟 base 与结尾斜杠`() {
        assertEquals("/about/", SiteLinks.pagePath(rootConfig, "about"))
        assertEquals("/blog/about/", SiteLinks.pagePath(subConfig, "about"))
        assertEquals("/", SiteLinks.pagePath(rootConfig))
        assertEquals("/blog/", SiteLinks.pagePath(subConfig))
        assertEquals("/", SiteLinks.pagePath(SiteConfig(null, "/", false, null)))
    }

    @Test
    fun `标签与分类走归档查询参数`() {
        assertEquals("/archive/?tag=game", SiteLinks.archiveFilterPath(rootConfig, "tag", "game"))
        assertEquals(
            "/archive/?tag=%E6%B8%B8%E6%88%8F",
            SiteLinks.archiveFilterPath(rootConfig, "tag", "游戏")
        )
        assertEquals(
            "/archive/?category=%E6%97%A5%E5%B8%B8",
            SiteLinks.archiveFilterPath(rootConfig, "category", "日常")
        )
        assertEquals("/blog/archive/?tag=a%20b", SiteLinks.archiveFilterPath(subConfig, "tag", "a b"))
    }

    @Test
    fun `查询参数编码与 encodeURIComponent 一致`() {
        assertEquals("a-b_c.d~e", SiteLinks.encodeQueryComponent("a-b_c.d~e"))
        assertEquals("!*'()", SiteLinks.encodeQueryComponent("!*'()"))
        assertEquals("%2F%3F%23", SiteLinks.encodeQueryComponent("/?#"))
        assertEquals("%E4%B8%AD", SiteLinks.encodeQueryComponent("中"))
    }

    @Test
    fun `静态页从 src pages 里读并跳过动态路由`() {
        val root = tmp.newFolder("repo")
        val pages = File(root, "src/pages")
        pages.mkdirs()
        listOf("index.astro", "about.astro", "archive.astro", "404.astro", "[...page].astro", "rss.xml.ts")
            .forEach { File(pages, it).writeText("") }
        assertEquals(listOf("archive", "about"), SitePages.staticNames(root))
        assertTrue(SitePages.staticNames(File(root, "nope")).isEmpty())
    }

    @Test
    fun `标签去重不分大小写，保留先出现的写法`() {
        val links = SitePages.tags(
            rootConfig,
            listOf(post("a", tags = listOf("Game", "游戏")), post("b", tags = listOf("game", "游戏 ")))
        )
        assertEquals(listOf("标签：Game", "标签：游戏"), links.map { it.title })
        assertEquals(listOf("/archive/?tag=Game", "/archive/?tag=%E6%B8%B8%E6%88%8F"), links.map { it.path })
    }

    @Test
    fun `分类跳过空值`() {
        val links = SitePages.categories(
            rootConfig,
            listOf(post("a", category = "日常"), post("b", category = null), post("c", category = "  "))
        )
        assertEquals(listOf("分类：日常"), links.map { it.title })
    }

    @Test
    fun `总表以首页开头、归档排在关于前`() {
        val root = tmp.newFolder("repo2")
        val pages = File(root, "src/pages")
        pages.mkdirs()
        listOf("about.astro", "archive.astro").forEach { File(pages, it).writeText("") }
        val links = SitePages.of(root, rootConfig, listOf(post("a", tags = listOf("x"), category = "y")))
        assertEquals("首页", links.first().title)
        assertEquals("/", links.first().path)
        assertEquals(listOf("归档", "关于"), links.filter { it.kind == SiteLink.Kind.PAGE }.drop(1).map { it.title })
        assertEquals(SiteLink.Kind.TAG, links[3].kind)
        assertEquals(SiteLink.Kind.CATEGORY, links.last().kind)
    }

    @Test
    fun `复制完整链接要拼域名，没配 site 就返回空`() {
        assertEquals(
            "https://example.org/archive/?tag=game",
            SiteLinks.absoluteUrl(rootConfig, "/archive/?tag=game")
        )
        assertEquals("https://example.org/about/", SiteLinks.absoluteUrl(rootConfig, "about/"))
        assertNull(SiteLinks.absoluteUrl(SiteConfig(null, "/", true, null), "/about/"))
    }
}
