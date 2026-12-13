package top.yxanm.blogdeck.data.site

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import top.yxanm.blogdeck.data.post.PostValidator
import java.io.File

/**
 * T3.3：站点口径解析 + 站内链接生成 + 链接体检。
 * 全是纯逻辑，不跑真机；真机只验「插进去的链接构建后能打开」。
 */
class SiteLinksTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val configText = """
        export default defineConfig({
        	site: "https://example.com",
        	base: "/",
        	trailingSlash: "always",
        });
    """.trimIndent()

    @Test
    fun `从 astro config 读 base 与结尾斜杠`() {
        val config = SiteLinks.parse(configText)
        assertEquals("/", config.base)
        assertEquals("https://example.com", config.site)
        assertTrue(config.trailingSlash)
        assertEquals("astro.config.mjs", config.from)
    }

    @Test
    fun `base 缺省当成根，子路径自动补斜杠`() {
        assertEquals("/", SiteLinks.normalizeBase(null))
        assertEquals("/", SiteLinks.normalizeBase("/"))
        assertEquals("/blog/", SiteLinks.normalizeBase("/blog"))
        assertEquals("/blog/", SiteLinks.normalizeBase("blog/"))
        assertEquals("/a/b/", SiteLinks.normalizeBase("a/b/"))

        val noBase = SiteLinks.parse("export default defineConfig({ trailingSlash: \"never\" })")
        assertEquals("/", noBase.base)
        assertFalse(noBase.trailingSlash)
        assertNull(noBase.site)
    }

    @Test
    fun `slug 取文件名或 bundle 目录名，并按 Astro 规则归一化`() {
        assertEquals("zz-img", SiteLinks.slugOf("src/content/posts/zz-img.md", false))
        assertEquals("guide", SiteLinks.slugOf("src/content/posts/guide/index.md", true))
        assertEquals("别偷看", SiteLinks.slugOf("src/content/posts/别偷看.md", false))
        assertEquals("deepseek-harness-预览版的安装和使用",
            SiteLinks.slugOf("src/content/posts/deepseek harness （预览版）的安装和使用/index.md", true))
        assertEquals("动态-demo", SiteLinks.slugOf("src/content/posts/动态 demo.md", false))
    }

    /** 7 个探针文章真机构建后的 dist/posts 目录名，逐条对应 */
    @Test
    fun `Astro 归一化：小写、空格转横线、标点删掉、下划线保留`() {
        assertEquals("zz-upper-case", SiteLinks.astroSlug("zz Upper Case"))
        assertEquals("zz-中文问号", SiteLinks.astroSlug("zz 中文？问号"))
        assertEquals("zz括号", SiteLinks.astroSlug("zz（括号）"))
        assertEquals("zzamp-符号", SiteLinks.astroSlug("zz&amp 符号"))
        assertEquals("zzplus-1", SiteLinks.astroSlug("zz+plus 1"))
        assertEquals("zzdot1", SiteLinks.astroSlug("zz.dot.1"))
        assertEquals("zz_under-score", SiteLinks.astroSlug("zz_under score"))
        assertEquals("deepseek-harness-预览版的安装和使用",
            SiteLinks.astroSlug("deepseek harness （预览版）的安装和使用"))
    }

    @Test
    fun `站内路径带 base 和结尾斜杠`() {
        val config = SiteLinks.parse(configText)
        assertEquals("/posts/zz-img/", SiteLinks.postPath(config, "src/content/posts/zz-img.md", false))
        // 中文按字节编码，浏览器与 GitHub Pages 都能解
        assertEquals("/posts/%E5%88%AB%E5%81%B7%E7%9C%8B/",
            SiteLinks.postPath(config, "src/content/posts/别偷看.md", false))
        // 带空格的名字先生成 `动态-demo` 再编码
        assertEquals("/posts/%E5%8A%A8%E6%80%81-demo/",
            SiteLinks.postPath(config, "src/content/posts/动态 demo.md", false))

        val sub = SiteLinks.parse("base: \"/blog\", trailingSlash: \"never\"")
        assertEquals("/blog/posts/zz-img", SiteLinks.postPath(sub, "src/content/posts/zz-img.md", false))
    }

    @Test
    fun `编码只放行 unreserved，空格与括号都转义`() {
        assertEquals("a-b_c.d~e", SiteLinks.encodeSegment("a-b_c.d~e"))
        assertEquals("a%20b", SiteLinks.encodeSegment("a b"))
        assertEquals("%EF%BC%88x%EF%BC%89", SiteLinks.encodeSegment("（x）"))
        assertEquals("别偷看", SiteLinks.decodeSegment(SiteLinks.encodeSegment("别偷看")))
    }

    @Test
    fun `markdown 链接里的方括号会被换成全角`() {
        assertEquals("[a［b］](/posts/x/)", SiteLinks.markdownLink("a[b]", "/posts/x/"))
    }

    @Test
    fun `正文链接扫描跳过图片围栏注释与外链`() {
        val body = """
            [a](/posts/a/)
            ![img](/images/x.png)
            ```md
            [fake](/posts/fake/)
            ```
            [//]: # ([hidden](/posts/hidden/))
            [out](https://example.com/x) [mail](mailto:a@b.c) [anchor](#top)
            [b](/posts/b/) 和同一行的 [c](/posts/c/)
        """.trimIndent()
        assertEquals(
            listOf("/posts/a/", "/posts/b/", "/posts/c/"),
            SiteLinks.linksIn(body)
        )
    }

    @Test
    fun `只认站内文章链接，其它返回 null`() {
        val config = SiteLinks.parse(configText)
        assertEquals("zz-img", SiteLinks.slugOfLink(config, "/posts/zz-img/"))
        assertEquals("别偷看", SiteLinks.slugOfLink(config, "/posts/%E5%88%AB%E5%81%B7%E7%9C%8B/#sec"))
        assertNull(SiteLinks.slugOfLink(config, "/images/x.png"))
        assertNull(SiteLinks.slugOfLink(config, "https://example.com/posts/x/"))
        assertNull(SiteLinks.slugOfLink(config, "/posts/"))

        val sub = SiteLinks.parse("base: \"/blog\"")
        assertEquals("x", SiteLinks.slugOfLink(sub, "/blog/posts/x/"))
        assertNull(SiteLinks.slugOfLink(sub, "/posts/x/"))
    }

    @Test
    fun `链接体检：不存在、指向草稿、少结尾斜杠`() {
        val root = tmp.newFolder("repo")
        File(root, "astro.config.mjs").writeText(configText)
        val posts = File(root, "src/content/posts").apply { mkdirs() }
        File(posts, "ok.md").writeText("---\ntitle: 好文\npublished: 2026-01-01\ntags: []\n---\n\n正文\n")
        File(posts, "draft.md").writeText("---\ntitle: 草稿\npublished: 2026-01-01\ntags: []\ndraft: true\n---\n\n正文\n")

        fun issues(body: String) = PostValidator
            .validate("---\ntitle: 我\npublished: 2026-01-01\ntags: []\n---\n\n$body\n", "src/content/posts/me.md", root)
            .map { it.message }

        assertTrue(issues("[好](/posts/ok/)").isEmpty())

        val missing = issues("[没](/posts/gone/)")
        assertTrue(missing.any { it.contains("不存在") })

        val draft = issues("[草](/posts/draft/)")
        assertTrue(draft.any { it.contains("草稿") })

        val slash = issues("[好](/posts/ok)")
        assertTrue(slash.any { it.contains("少了 /") })
    }
}