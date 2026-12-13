package top.yxanm.blogdeck.data.post

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CipherMarkerTest {

    @Test
    fun `老格式无指纹的密文算密文`() {
        assertTrue(CipherMarker.isCipherBody("<!-- ENCRYPTED -->\nABC123\n"))
    }

    @Test
    fun `新格式带 16 位指纹也算密文`() {
        assertTrue(CipherMarker.isCipherBody("<!-- ENCRYPTED:0999ef3804ea1919 -->\nABC123\n"))
    }

    @Test
    fun `普通文章不算密文`() {
        assertFalse(CipherMarker.isCipherBody("# 标题\n\n正文\n"))
        assertFalse(CipherMarker.isCipherBody("<!-- ENCRYPTED --> 这行在正文中间，不算开头\n"))
    }

    @Test
    fun `指纹位数不对时不算密文`() {
        assertFalse(CipherMarker.isCipherBody("<!-- ENCRYPTED:zzz -->\nABC\n"))
    }

    @Test
    fun `剥标记后得到纯密文且首部空白被吃掉`() {
        assertEquals("ABC123", CipherMarker.stripMarker("\n\n<!-- ENCRYPTED:0999ef3804ea1919 -->\n\nABC123\n").trim())
        assertEquals("ABC123", CipherMarker.stripMarker("<!-- ENCRYPTED -->\nABC123\n").trim())
    }

    @Test
    fun `没有标记时原样返回`() {
        assertEquals("# 标题\n", CipherMarker.stripMarker("# 标题\n"))
    }
}