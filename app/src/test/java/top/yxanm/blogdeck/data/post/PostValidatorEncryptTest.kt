package top.yxanm.blogdeck.data.post

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T4.1① 的保存前把关：加密文章的空正文与弱密码以前只在构建日志里出现
 * （`⚠️ 正文为空，跳过` / 静默放过），现在要在编辑器保存时就被拦下来。
 */
class PostValidatorEncryptTest {

    private fun plain(body: String, extraFm: String = "password: \"12345\"") = """
        ---
        title: 好游推荐
        published: 2026-10-25
        encrypted: true
        $extraFm
        ---

        $body
    """.trimIndent()

    private fun errors(text: String, relPath: String) =
        PostValidator.validate(text, relPath).filter { it.level == IssueLevel.Error }

    private val plainPath = "src/content/private-src/game.md"
    private val postPath = "src/content/posts/plain.md"

    @Test
    fun `私有源正文为空是错误`() {
        val issues = errors(plain(""), plainPath)
        assertTrue(issues.any { it.message.contains("正文是空的") })
    }

    @Test
    fun `私有源正文正常且密码合规时没有错误`() {
        assertTrue(errors(plain("真正的正文"), plainPath).isEmpty())
    }

    @Test
    fun `密码短于四位是错误`() {
        val issues = errors(plain("正文", "password: \"123\""), plainPath)
        assertTrue(issues.any { it.message.contains("至少 4 位") })
    }

    @Test
    fun `没有 password 是错误`() {
        val text = """
            ---
            title: 好游推荐
            published: 2026-10-25
            encrypted: true
            ---

            正文
        """.trimIndent()
        val issues = errors(text, plainPath)
        assertTrue(issues.any { it.message.contains("必须有 password") })
    }

    @Test
    fun `密码带空格是错误`() {
        val issues = errors(plain("正文", "password: \"12 345\""), plainPath)
        assertTrue(issues.any { it.message.contains("空格") })
    }

    @Test
    fun `普通文章空正文只是提醒，不拦保存`() {
        val text = """
            ---
            title: 空文
            published: 2026-12-12
            ---

            
        """.trimIndent()
        val all = PostValidator.validate(text, postPath)
        assertTrue(all.none { it.level == IssueLevel.Error && it.message.contains("正文是空的") })
        assertTrue(all.any { it.level == IssueLevel.Warning && it.message.contains("正文是空的") })
    }

    @Test
    fun `密文产物不会被当成空正文`() {
        val text = """
            ---
            title: 好游推荐
            published: 2026-10-25
            encrypted: true
            ---

            <!-- ENCRYPTED:0123456789abcdef -->
            AAAAAAAAAAAAAAAAAAAAAAAAAAAA
        """.trimIndent()
        assertTrue(errors(text, "src/content/posts/game.md").isEmpty())
    }

    @Test
    fun `新建向导的密码下限与校验器同源`() {
        // 两处各写一个 4 会漂移，这里钉住常量本身
        assertTrue(PostValidator.MIN_PASSWORD == 4)
    }
}
