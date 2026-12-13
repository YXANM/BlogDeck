package top.yxanm.blogdeck.data.post

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * T4.1② 的核对口径：只比 `private-src` 顶层与 `posts` 顶层里带标记的那批，
 * 而且名字必须一一对应（脚本按源文件名写产物）。
 */
class CipherAuditTest {

    private fun tempRoot(): File = Files.createTempDirectory("audit").toFile().also {
        File(it, CipherAudit.SRC_DIR).mkdirs()
        File(it, CipherAudit.POSTS_DIR).mkdirs()
    }

    private fun source(root: File, name: String, body: String = "正文") {
        File(root, "${CipherAudit.SRC_DIR}/$name").writeText(
            """
            ---
            title: $name
            published: 2026-10-25
            encrypted: true
            password: "12345"
            ---

            $body
            """.trimIndent()
        )
    }

    private fun cipher(root: File, name: String) {
        File(root, "${CipherAudit.POSTS_DIR}/$name").writeText(
            """
            ---
            title: $name
            published: 2026-10-25
            encrypted: true
            ---

            <!-- ENCRYPTED:0123456789abcdef -->
            AAAAAAAAAAAAAAAAAAAAAAAAAAAA
            """.trimIndent()
        )
    }

    private fun plainPost(root: File, name: String) {
        File(root, "${CipherAudit.POSTS_DIR}/$name").writeText(
            """
            ---
            title: $name
            published: 2026-10-25
            ---

            # 普通文章

            正文里只是提到 `<!-- ENCRYPTED -->` 这个标记。
            """.trimIndent()
        )
    }

    @Test
    fun `源与密文一一对上`() {
        val root = tempRoot()
        source(root, "a.md")
        cipher(root, "a.md")
        val report = CipherAudit.scan(root)
        assertTrue(report.ok)
        assertEquals(listOf("a.md"), report.sources)
        assertEquals(listOf("a.md"), report.ciphers)
    }

    @Test
    fun `源在但产物没生成要点名`() {
        val root = tempRoot()
        source(root, "a.md")
        source(root, "b.md")
        cipher(root, "a.md")
        val report = CipherAudit.scan(root)
        assertFalse(report.ok)
        assertEquals(listOf("b.md"), report.missing)
        assertTrue(report.orphan.isEmpty())
        assertTrue(report.summary.contains("缺密文 1 篇"))
    }

    @Test
    fun `密文在但源没了算残留`() {
        val root = tempRoot()
        cipher(root, "gone.md")
        val report = CipherAudit.scan(root)
        assertFalse(report.ok)
        assertEquals(listOf("gone.md"), report.orphan)
        assertTrue(report.summary.contains("残留 1 篇"))
    }

    @Test
    fun `空仓库既不一致也不该出卡`() {
        val report = CipherAudit.scan(tempRoot())
        assertTrue(report.ok)
        assertFalse(report.hasAny)
    }

    @Test
    fun `普通文章里提到标记不算密文产物`() {
        val root = tempRoot()
        plainPost(root, "note.md")
        source(root, "note.md")
        val report = CipherAudit.scan(root)
        assertEquals(emptyList<String>(), report.ciphers)
        assertEquals(listOf("note.md"), report.missing)
    }

    @Test
    fun `目录不存在时按空仓库处理`() {
        val report = CipherAudit.scan(File("/definitely/not/here"))
        assertTrue(report.ok)
        assertFalse(report.hasAny)
    }

    @Test
    fun `非 md 文件不参与对账`() {
        val root = tempRoot()
        source(root, "a.md")
        cipher(root, "a.md")
        File(root, "${CipherAudit.SRC_DIR}/cover.png").writeText("x")
        assertTrue(CipherAudit.scan(root).ok)
    }
}
