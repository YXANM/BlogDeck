package top.yxanm.blogdeck.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** T4.3②：备份 vs 当前的行级 diff */
class TextDiffTest {

    @Test
    fun `完全一样时直接说明`() {
        assertEquals("（与备份完全一样，没有内容变化）", TextDiff.diff("a\nb\n", "a\nb\n"))
    }

    @Test
    fun `改一行输出减号与加号`() {
        val result = TextDiff.diff("第一行\n旧内容\n第三行\n", "第一行\n新内容\n第三行\n")
        assertTrue(result, result.contains("- 旧内容"))
        assertTrue(result, result.contains("+ 新内容"))
        assertTrue(result, result.contains("@@ -1,3 +1,3 @@"))
        assertTrue(result, result.contains("  第一行"))
    }

    @Test
    fun `新增一行只出加号`() {
        val result = TextDiff.diff("a\nc\n", "a\nb\nc\n")
        assertTrue(result, result.contains("+ b"))
        assertFalse(result, result.contains("- "))
    }

    @Test
    fun `只保留改动附近的上下文`() {
        val old = (1..21).joinToString("\n") { "line $it" } + "\n"
        val new = old.replace("line 11", "line ELEVEN")
        val result = TextDiff.diff(old, new)
        assertTrue(result, result.contains("line 11"))
        assertTrue(result, result.contains("line ELEVEN"))
        assertTrue(result, result.contains("line 8"))
        assertTrue(result, result.contains("line 14"))
        assertFalse(result, result.contains("line 1\n"))
        assertFalse(result, result.contains("line 21"))
    }

    @Test
    fun `中文与空行也能比`() {
        val result = TextDiff.diff("标题\n\n正文一\n", "标题\n\n正文二\n\n结尾\n")
        assertTrue(result, result.contains("- 正文一"))
        assertTrue(result, result.contains("+ 正文二"))
        assertTrue(result, result.contains("+ 结尾"))
    }

    @Test
    fun `超过行数上限会截断并说明`() {
        val old = (1..80).joinToString("\n") { "old $it" }
        val new = (1..80).joinToString("\n") { "new $it" }
        val result = TextDiff.diff(old, new, maxLines = 6)
        assertTrue(result, result.contains("只显示前 6 行"))
    }

    @Test
    fun `超长文件退回整段替换`() {
        val old = (1..900).joinToString("\n") { "old $it" }
        val new = (1..900).joinToString("\n") { "new $it" }
        val result = TextDiff.diff(old, new, maxLines = 20)
        assertTrue(result, result.startsWith("@@ -1,900 +1,900 @@"))
        assertTrue(result, result.contains("- old 1"))
        assertTrue(result, result.contains("+ new 1"))
    }
}
