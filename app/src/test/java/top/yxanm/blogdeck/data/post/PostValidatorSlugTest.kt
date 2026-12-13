package top.yxanm.blogdeck.data.post

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * T4.2④：以前 knownPosts 按原始文件名建索引，`zz Upper Case.md` 会被误报「链接不存在」；
 * 现在统一按 Astro slug 建索引，并顺带发现两篇文件抢同一个 slug。
 */
class PostValidatorSlugTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun repo(): File {
        val root = tmp.newFolder("repo")
        File(root, "src/content/posts").mkdirs()
        return root
    }

    private fun post(root: File, rel: String, body: String = "正文") {
        val f = File(root, "src/content/posts/$rel")
        f.parentFile?.mkdirs()
        f.writeText("---\ntitle: ${f.name}\npublished: 2026-12-01\n---\n\n$body\n")
    }

    private fun validate(root: File, relPath: String, body: String) =
        PostValidator.validate(
            "---\ntitle: 测试\npublished: 2026-12-01\n---\n\n$body\n",
            "src/content/posts/$relPath",
            root
        )

    @Test
    fun `两篇文件算出同一 slug 时点名两个文件`() {
        val root = repo()
        // 用「点号被 astro 删掉」造冲突：Windows 上 Game.md 与 game.md 其实是同一个文件
        post(root, "a.b.md")
        post(root, "ab.md")
        val issues = validate(root, "a.b.md", "正文")
        val slugIssues = issues.filter { it.key == "slug" }
        assertEquals(1, slugIssues.size)
        assertTrue(slugIssues.first().message.contains("ab"))
        assertTrue(slugIssues.first().message.contains("a.b.md"))
        assertTrue(slugIssues.first().message.contains("ab.md"))
    }

    @Test
    fun `大写文件名不再被误判成链接不存在`() {
        val root = repo()
        post(root, "zz Upper Case.md")
        val issues = validate(root, "note.md", "[过去](/posts/zz-upper-case/)")
        assertFalse(issues.any { it.message.contains("不存在") })
    }

    @Test
    fun `目录式文章与同名 md 抢同一个 slug 也算冲突`() {
        val root = repo()
        post(root, "guide/index.md")
        post(root, "guide.md")
        val issues = validate(root, "guide.md", "正文")
        val slugIssues = issues.filter { it.key == "slug" }
        assertEquals(1, slugIssues.size)
        assertTrue(slugIssues.first().message.contains("guide/index.md") || slugIssues.first().message.contains("guide/"))
    }

    @Test
    fun `没有冲突时不报 slug 问题`() {
        val root = repo()
        post(root, "a.md")
        post(root, "b.md")
        assertTrue(validate(root, "a.md", "正文").none { it.key == "slug" })
    }
}
