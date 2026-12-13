package top.yxanm.blogdeck.data.site

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import top.yxanm.blogdeck.data.post.IssueLevel
import java.io.File

class SiteAboutPageTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val sample = """
        # 关于

        大家好，我是云兮安梦。

        ## 网名演变史

        - 第一代：安仲恺
        - 第二代：刀光下的惬意
    """.trimIndent()

    private fun repoWithAbout(text: String): File {
        val root = tmp.newFolder("repo")
        File(root, "src/content/spec").mkdirs()
        File(root, SiteAboutPage.REL_PATH).writeText(text)
        return root
    }

    @Test
    fun `读取关于页并统计正文字符`() {
        val root = repoWithAbout(sample)
        val text = SiteAboutPage.read(root).getOrThrow()
        assertEquals(sample, text)
        val stats = SiteAboutPage.inspect(text)
        assertFalse(stats.hasFrontmatter)
        assertEquals(0, stats.fieldCount)
        assertEquals(sample.length, stats.bodyChars)
        assertTrue(SiteAboutPage.validate(text).none { it.level == IssueLevel.Error })
    }

    @Test
    fun `空 frontmatter 合法且字段数为零`() {
        val text = "---\n---\n# 关于\n"
        val stats = SiteAboutPage.inspect(text)
        assertTrue(stats.hasFrontmatter)
        assertEquals(0, stats.fieldCount)
        assertEquals("# 关于\n".length, stats.bodyChars)
        assertTrue(SiteAboutPage.validate(text).none { it.level == IssueLevel.Error })
    }

    @Test
    fun `有字段时只提醒不会渲染`() {
        val text = "---\ntitle: 关于\nlang: zh_CN\n---\n# 关于\n"
        val stats = SiteAboutPage.inspect(text)
        assertTrue(stats.hasFrontmatter)
        assertEquals(2, stats.fieldCount)
        val issues = SiteAboutPage.validate(text)
        assertTrue(issues.none { it.level == IssueLevel.Error })
        assertTrue(issues.any { it.message.contains("不会渲染") })
    }

    @Test
    fun `frontmatter 没闭合是硬错误`() {
        val issues = SiteAboutPage.validate("---\ntitle: 关于\n# 关于\n")
        assertTrue(issues.any { it.level == IssueLevel.Error && it.message.contains("没有闭合") })
    }

    @Test
    fun `顶层行缺冒号是硬错误`() {
        val issues = SiteAboutPage.validate("---\ntitle 关于\n---\n# 关于\n")
        assertTrue(issues.any { it.level == IssueLevel.Error && it.message.contains("不是 key: value") })
    }

    @Test
    fun `重复字段是硬错误`() {
        val issues = SiteAboutPage.validate("---\ntitle: a\ntitle: b\n---\n# 关于\n")
        assertTrue(issues.any { it.level == IssueLevel.Error && it.message.contains("字段重复") })
    }

    @Test
    fun `字段前出现缩进行是硬错误`() {
        val issues = SiteAboutPage.validate("---\n  title: a\n---\n# 关于\n")
        assertTrue(issues.any { it.level == IssueLevel.Error && it.message.contains("上面还没有字段名") })
    }

    @Test
    fun `Tab 缩进是硬错误`() {
        val issues = SiteAboutPage.validate("---\ntitle: a\n\t- b\n---\n# 关于\n")
        assertTrue(issues.any { it.level == IssueLevel.Error && it.message.contains("Tab") })
    }

    @Test
    fun `正文为空只提醒`() {
        val issues = SiteAboutPage.validate("---\ntitle: a\n---\n")
        assertTrue(issues.none { it.level == IssueLevel.Error })
        assertTrue(issues.any { it.level == IssueLevel.Warning && it.message.contains("正文是空的") })
    }

    @Test
    fun `正文里的分隔线不会被误认成 frontmatter`() {
        val text = "# 关于\n\n---\n\n下面是正文。\n"
        val stats = SiteAboutPage.inspect(text)
        assertFalse(stats.hasFrontmatter)
        assertTrue(SiteAboutPage.validate(text).none { it.level == IssueLevel.Error })
    }

    @Test
    fun `写回保留内容且不留下临时文件`() {
        val root = repoWithAbout(sample)
        val next = sample + "\n\n新增一行。\n"
        SiteAboutPage.write(root, next).getOrThrow()

        val file = File(root, SiteAboutPage.REL_PATH)
        assertEquals(next, file.readText())
        assertFalse(File(file.parentFile, "${file.name}.bdk-tmp").exists())
    }

    @Test
    fun `非法 frontmatter 拒绝写盘`() {
        val root = repoWithAbout(sample)
        val result = SiteAboutPage.write(root, "---\ntitle: 关于\n# 没闭合\n")
        assertTrue(result.isFailure)
        assertEquals(sample, File(root, SiteAboutPage.REL_PATH).readText())
    }

    @Test
    fun `文件不存在时读取和写入都失败`() {
        val root = tmp.newFolder("empty")
        assertTrue(SiteAboutPage.read(root).isFailure)
        assertTrue(SiteAboutPage.write(root, sample).isFailure)
    }
}
