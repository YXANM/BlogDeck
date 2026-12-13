package top.yxanm.blogdeck.data.secret

import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 密文落盘格式的纯 JVM 用例：包一层 `v1:` 是为了以后换算法时能认出老数据，
 * 所以「读懂老格式」「坏数据不崩」这两件事必须钉死。
 */
class SecretEnvelopeTest {

    private val iv = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)
    private val data = "hello blogdeck".toByteArray()

    @Test
    fun `wrap 带 v1 前缀且能被 parse 读回原字节`() {
        val payload = SecretFormat.wrap(iv, data)
        assertTrue(payload.startsWith("v1:"))
        assertEquals(3, payload.split(":").size)

        val env = SecretFormat.parse(payload)
        assertEquals(SecretFormat.VERSION, env!!.version)
        assertArrayEquals(iv, env.iv)
        assertArrayEquals(data, env.cipherText)
    }

    @Test
    fun `v1 密文不需要升级`() {
        val env = SecretFormat.parse(SecretFormat.wrap(iv, data))!!
        assertFalse(SecretFormat.needsUpgrade(env))
    }

    @Test
    fun `老格式（无版本前缀）能读懂并标记为待升级`() {
        val enc = Base64.getEncoder()
        val legacy = enc.encodeToString(iv) + ":" + enc.encodeToString(data)

        val env = SecretFormat.parse(legacy)!!
        assertEquals(0, env.version)
        assertArrayEquals(iv, env.iv)
        assertArrayEquals(data, env.cipherText)
        assertTrue(SecretFormat.needsUpgrade(env))
    }

    @Test
    fun `空串与空白一律读不出来`() {
        assertNull(SecretFormat.parse(""))
        assertNull(SecretFormat.parse("   "))
        assertNull(SecretFormat.parse("\n"))
    }

    @Test
    fun `坏数据读不出来而不是抛异常`() {
        assertNull(SecretFormat.parse("v1:只有一段"))
        assertNull(SecretFormat.parse("a:b:c:d"))
        assertNull(SecretFormat.parse("v1:!!!:???"))
        assertNull(SecretFormat.parse("v2:AAAA:BBBB"))
        assertNull(SecretFormat.parse("vX:AAAA:BBBB"))
    }

    @Test
    fun `iv 或密文解码后为空也当作坏数据`() {
        // Base64 合法但解出来是空字节
        assertNull(SecretFormat.parse("v1::QUJD"))
        assertNull(SecretFormat.parse("v1:QUJD:"))
    }

    @Test
    fun `parse 会去掉首尾空白（prefs 里可能被编辑器带换行）`() {
        val payload = SecretFormat.wrap(iv, data)
        val env = SecretFormat.parse("  $payload\n")!!
        assertArrayEquals(data, env.cipherText)
    }

    @Test
    fun `相等性比内容不比引用`() {
        val a = SecretFormat.parse(SecretFormat.wrap(iv, data))!!
        val b = SecretFormat.parse(SecretFormat.wrap(iv.copyOf(), data.copyOf()))!!
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
    }
}