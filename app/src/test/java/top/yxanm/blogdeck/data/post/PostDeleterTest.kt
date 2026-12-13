package top.yxanm.blogdeck.data.post

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** T4.5②：删除文章时该动哪些文件（成对删明文源 / 密文，目录式文章删整目录） */
class PostDeleterTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `普通文章只删自己`() {
        assertEquals(
            listOf("src/content/posts/hello.md", "src/content/private-src/hello.md"),
            PostDeleter.targetsOf("src/content/posts/hello.md")
        )
    }

    @Test
    fun `从明文源进删除也要带上密文`() {
        assertEquals(
            listOf("src/content/private-src/game.md", "src/content/posts/game.md"),
            PostDeleter.targetsOf("src/content/private-src/game.md")
        )
    }

    @Test
    fun `目录式文章删整个目录`() {
        assertEquals(
            listOf("src/content/posts/travel", "src/content/private-src/travel"),
            PostDeleter.targetsOf("src/content/posts/travel/index.md")
        )
    }

    @Test
    fun `仓库里不存在的落点会被跳过`() {
        val root = tmp.newFolder("repo")
        File(root, "src/content/posts").mkdirs()
        File(root, "src/content/private-src").mkdirs()
        val post = File(root, "src/content/posts/solo.md")
        post.writeText("x")

        val removed = PostDeleter.delete(root, "src/content/posts/solo.md")

        assertEquals(listOf("src/content/posts/solo.md"), removed)
        assertTrue(!post.exists())
    }

    @Test
    fun `成对存在的明文源一起删掉`() {
        val root = tmp.newFolder("repo2")
        File(root, "src/content/posts").mkdirs()
        File(root, "src/content/private-src").mkdirs()
        val cipher = File(root, "src/content/posts/secret.md").apply { writeText("cipher") }
        val plain = File(root, "src/content/private-src/secret.md").apply { writeText("plain") }

        val removed = PostDeleter.delete(root, "src/content/posts/secret.md")

        assertEquals(2, removed.size)
        assertTrue(!cipher.exists() && !plain.exists())
    }
}