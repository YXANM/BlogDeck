package top.yxanm.blogdeck.data.post

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T4.1③ 的解密口径。两条向量是用 Node 的 `crypto`（与站点 WebCrypto 同参数）生成的，
 * 固定 salt/iv，等于把「APP 解出来的必须和浏览器加密的完全一致」钉在单测里。
 */
class CipherTextTest {

    /** 口令 12345，明文 `<p>Hello <strong>BlogDeck</strong> 你好</p>` */
    private val asciiVector =
        "ABEiM0RVZneImaq7zN3u/wABAgMEBQYHCAkKC9+kssCixakBAgZvx3hfdG/r9fVwcW6ZBOwpDVEHbcYN" +
            "JnW42qh8SqlpLNtASYEQln+qcAWBjLyorWxeULI="

    /** 口令「中文密码」，明文 `<p>密码里有中文</p>`：验证口令按 UTF-8 取字节 */
    private val cjkVector =
        "ABEiM0RVZneImaq7zN3u/wABAgMEBQYHCAkKC+1nOYoJgAbzsBxbdU9RFWWPhVd2Pxc/SNXTVhSD5lHN" +
            "WUMTK6Obqj+m"

    @Test
    fun `解开浏览器加密的正文`() {
        val result = CipherText.decrypt(asciiVector, "12345")
        assertTrue(result is CipherText.Attempt.Ok)
        assertEquals("<p>Hello <strong>BlogDeck</strong> 你好</p>", (result as CipherText.Attempt.Ok).html)
    }

    @Test
    fun `中文口令按 UTF-8 取字节`() {
        val result = CipherText.decrypt(cjkVector, "中文密码")
        assertTrue(result is CipherText.Attempt.Ok)
        assertEquals("<p>密码里有中文</p>", (result as CipherText.Attempt.Ok).html)
    }

    @Test
    fun `口令不对时说清楚是口令问题`() {
        val result = CipherText.decrypt(asciiVector, "123456")
        assertTrue(result is CipherText.Attempt.Failed)
        assertTrue((result as CipherText.Attempt.Failed).reason.contains("口令不对"))
    }

    @Test
    fun `不是 base64 时说文件被改过`() {
        val result = CipherText.decrypt("这不是base64!!!", "12345")
        assertTrue((result as CipherText.Attempt.Failed).reason.contains("base64"))
    }

    @Test
    fun `太短时说文件被截断`() {
        val result = CipherText.decrypt("AAAA", "12345")
        assertTrue((result as CipherText.Attempt.Failed).reason.contains("长度"))
    }

    @Test
    fun `从密文产物里取出 base64`() {
        val file = """
            ---
            title: 好游推荐
            encrypted: true
            ---

            <!-- ENCRYPTED:0123456789abcdef -->
            $asciiVector
        """.trimIndent()
        assertEquals(asciiVector, CipherText.payloadOf(file))
    }

    @Test
    fun `折行的 base64 也能取出来`() {
        val file = """
            ---
            title: 好游推荐
            encrypted: true
            ---

            <!-- ENCRYPTED -->
            ${asciiVector.take(40)}
            ${asciiVector.drop(40)}
        """.trimIndent()
        assertEquals(asciiVector, CipherText.payloadOf(file))
    }

    @Test
    fun `普通文章没有可解的密文`() {
        val file = """
            ---
            title: 普通
            ---

            # 正文

            这里只是提到 <!-- ENCRYPTED --> 这个词。
        """.trimIndent()
        assertNull(CipherText.payloadOf(file))
    }
}
