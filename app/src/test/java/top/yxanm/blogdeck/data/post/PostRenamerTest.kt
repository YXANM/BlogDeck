package top.yxanm.blogdeck.data.post

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * T4.2③：改名要成对改、并且把旧链接一起改写。
 * 这里只测纯逻辑与临时目录，真机只验「改完点开旧链接还是同一篇」。
 */
class PostRenamerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun repo(): File {
        val root = tmp.newFolder("repo")
        File(root, "src/content/posts").mkdirs()
        File(root, "src/content/private-src").mkdirs()
        return root
    }

    private fun file(root: File, rel: String, text: String = "正文") {
        val f = File(root, rel)
        f.parentFile?.mkdirs()
        f.writeText(text)
    }

    @Test
    fun `普通文章改名时 posts 与 private-src 一起改`() {
        val root = repo()
        file(root, "src/content/posts/game.md")
        file(root, "src/content/private-src/game.md")
        val outcome = PostRenamer.rename(root, "src/content/posts/game.md", false, "games")
        assertNull(outcome.error)
        assertEquals(
            listOf("src/content/posts/games.md", "src/content/private-src/games.md"),
            outcome.renamed
        )
        assertFalse(File(root, "src/content/posts/game.md").exists())
        assertTrue(File(root, "src/content/private-src/games.md").isFile)
        assertEquals("game", outcome.oldSlug)
        assertEquals("games", outcome.newSlug)
    }

    @Test
    fun `目录式文章改整个目录`() {
        val root = repo()
        file(root, "src/content/posts/guide/index.md")
        file(root, "src/content/private-src/guide/index.md")
        val outcome = PostRenamer.rename(root, "src/content/posts/guide/index.md", true, "guides")
        assertNull(outcome.error)
        assertTrue(File(root, "src/content/posts/guides/index.md").isFile)
        assertTrue(File(root, "src/content/private-src/guides/index.md").isFile)
        assertFalse(File(root, "src/content/posts/guide").exists())
    }

    @Test
    fun `其它文章里的旧链接会被改写，绝对地址也算`() {
        val root = repo()
        file(root, "src/content/posts/game.md")
        val other = "src/content/posts/note.md"
        file(
            root, other,
            """
            看这里 [好游](/posts/game/) 和 [旧写法](/posts/game) 以及 [外链](https://example.com/posts/game/)。
            图片不算：[图](/posts/game.png)
            """.trimIndent()
        )
        val outcome = PostRenamer.rename(root, "src/content/posts/game.md", false, "games")
        assertNull(outcome.error)
        assertEquals(1, outcome.rewritten.size)
        assertEquals(other, outcome.rewritten.first().relPath)
        assertEquals(3, outcome.rewritten.first().count)
        val text = File(root, other).readText()
        assertTrue(text.contains("[好游](/posts/games/)"))
        assertTrue(text.contains("[旧写法](/posts/games)"))
        assertTrue(text.contains("https://example.com/posts/games/"))
        assertTrue(text.contains("/posts/game.png"))
    }

    @Test
    fun `自己正文里的自链接也会被改写`() {
        val root = repo()
        file(root, "src/content/posts/game.md", "# 好游\n\n[self](/posts/game/)\n")
        val outcome = PostRenamer.rename(root, "src/content/posts/game.md", false, "games")
        assertEquals(1, outcome.linkCount)
        assertTrue(File(root, "src/content/posts/games.md").readText().contains("(/posts/games/)"))
    }

    @Test
    fun `围栏代码块里的示例链接不动`() {
        val root = repo()
        file(root, "src/content/posts/game.md")
        file(
            root, "src/content/posts/doc.md",
            """
            ```md
            [示例](/posts/game/)
            ```

            正文 [真链接](/posts/game/)
            """.trimIndent()
        )
        val outcome = PostRenamer.rename(root, "src/content/posts/game.md", false, "games")
        assertEquals(1, outcome.linkCount)
        val text = File(root, "src/content/posts/doc.md").readText()
        assertTrue(text.contains("```md\n[示例](/posts/game/)\n```"))
        assertTrue(text.contains("[真链接](/posts/games/)"))
    }

    @Test
    fun `slug 没变时只移动文件不改写链接`() {
        val root = repo()
        file(root, "src/content/posts/Game.md")
        file(root, "src/content/posts/note.md", "[x](/posts/game/)")
        val outcome = PostRenamer.rename(root, "src/content/posts/Game.md", false, "game")
        assertNull(outcome.error)
        assertEquals(0, outcome.linkCount)
        assertEquals("[x](/posts/game/)", File(root, "src/content/posts/note.md").readText())
    }

    @Test
    fun `目标已存在时不改任何文件`() {
        val root = repo()
        file(root, "src/content/posts/game.md")
        file(root, "src/content/posts/games.md")
        val outcome = PostRenamer.rename(root, "src/content/posts/game.md", false, "games")
        assertNotNull(outcome.error)
        assertTrue(outcome.error!!.contains("同名"))
        assertTrue(File(root, "src/content/posts/game.md").isFile)
        assertEquals("正文", File(root, "src/content/posts/games.md").readText())
    }

    @Test
    fun `名字没变与非法名字都拒绝`() {
        val root = repo()
        file(root, "src/content/posts/game.md")
        assertEquals("名字没变", PostRenamer.rename(root, "src/content/posts/game.md", false, "game").error)
        listOf("", "  ", "a/b", ".hidden", "game.md/").forEach { bad ->
            assertNotNull("应拒绝：$bad", PostRenamer.rename(root, "src/content/posts/game.md", false, bad).error)
        }
        assertNull(PostRenamer.normalizeName("   "))
        assertEquals("好游", PostRenamer.normalizeName(" 好游 "))
        assertEquals("game", PostRenamer.normalizeName("game.md"))
    }

    @Test
    fun `只存在 posts 那份时也能改名`() {
        val root = repo()
        file(root, "src/content/posts/solo.md")
        val outcome = PostRenamer.rename(root, "src/content/posts/solo.md", false, "solo2")
        assertNull(outcome.error)
        assertEquals(listOf("src/content/posts/solo2.md"), outcome.renamed)
    }

    @Test
    fun `plan 会同时给出 posts 与 private-src 两个落点`() {
        val moves = PostRenamer.plan("src/content/posts/game.md", false, "games")
        assertEquals(
            listOf(
                "src/content/posts/game.md" to "src/content/posts/games.md",
                "src/content/private-src/game.md" to "src/content/private-src/games.md"
            ),
            moves
        )
        assertNull(PostRenamer.plan("src/content/posts/game.md", false, "a/b"))
        assertTrue(PostRenamer.plan("src/content/posts/game.md", false, "game")!!.isEmpty())
    }

    @Test
    fun `改写成空 slug 的名字被拒绝`() {
        val root = repo()
        file(root, "src/content/posts/game.md")
        val outcome = PostRenamer.rename(root, "src/content/posts/game.md", false, "（）")
        assertNotNull(outcome.error)
        assertTrue(outcome.error!!.contains("slug"))
        assertTrue(File(root, "src/content/posts/game.md").isFile)
    }
}
