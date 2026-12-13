package top.yxanm.blogdeck.ui.screen.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * T4.5①：块尾回车的归位规则（对应 docs/spikes/05 第 3i 节那个「光标上下横跳」缺陷）。
 *
 * 只测纯字符串逻辑：块列表的增删由 EditorScreen 做，这里保证「尾换行去哪」算得对。
 */
class EnterPlanTest {

    private fun plan(text: String, isLast: Boolean, oldBlank: Int = 0) =
        DocumentChunker.planEnter(text, isLast, oldBlank)

    @Test
    fun `末块回车开新块且不带空行`() {
        val p = plan("abc\n", isLast = true) as DocumentChunker.EnterPlan.KeepSelfAndNewBlock
        assertEquals("abc", p.body)
        assertEquals(0, p.blankAfter)
    }

    @Test
    fun `末块连敲两次回车第一块留一个空行`() {
        val p = plan("abc\n\n", isLast = true) as DocumentChunker.EnterPlan.KeepSelfAndNewBlock
        assertEquals("abc", p.body)
        assertEquals(1, p.blankAfter)
    }

    @Test
    fun `中段回车只加空行不开新块`() {
        val p = plan("abc\n", isLast = false, oldBlank = 1) as DocumentChunker.EnterPlan.KeepSelf
        assertEquals("abc", p.body)
        assertEquals(2, p.blankAfter)
    }

    @Test
    fun `空块里回车把空行记到上一块`() {
        val p = plan("\n", isLast = true) as DocumentChunker.EnterPlan.BlankToPrev
        assertEquals(1, p.extraBlank)
    }

    @Test
    fun `空块里连敲三个回车记三个空行`() {
        val p = plan("\n\n\n", isLast = true) as DocumentChunker.EnterPlan.BlankToPrev
        assertEquals(3, p.extraBlank)
    }

    @Test
    fun `普通输入不触发`() {
        assertNull(plan("abc", isLast = true))
        assertNull(plan("abc\ndef", isLast = false))
        assertNull(plan("", isLast = true))
    }

    @Test
    fun `末块连按三次回车落盘是三个换行而不是四个`() {
        // 模拟三下回车：第一下开新块，后两下变成块间空行
        var blocks = mutableListOf("abc" to 0)
        fun pressEnter() {
            val last = blocks.lastIndex
            val text = blocks[last].first + "\n"
            when (val p = DocumentChunker.planEnter(text, isLastBlock = true, oldBlankAfter = blocks[last].second)) {
                is DocumentChunker.EnterPlan.KeepSelfAndNewBlock -> {
                    blocks[last] = p.body to p.blankAfter
                    blocks.add("" to 0)
                }
                is DocumentChunker.EnterPlan.KeepSelf -> blocks[last] = p.body to p.blankAfter
                is DocumentChunker.EnterPlan.BlankToPrev ->
                    if (last > 0) blocks[last - 1] = blocks[last - 1].first to (blocks[last - 1].second + p.extraBlank)
                null -> blocks[last] = text to blocks[last].second
            }
        }
        repeat(3) { pressEnter() }
        val joined = buildString {
            blocks.forEachIndexed { i, (text, blank) ->
                append(text)
                if (i < blocks.lastIndex) {
                    append('\n')
                    repeat(blank) { append('\n') }
                }
            }
        }
        assertEquals("abc\n\n\n", joined)
        // 块数只因为第一下回车 +1，后两下不再虚增
        assertEquals(2, blocks.size)
    }

    @Test
    fun `中段回车后块数与空行都可逆拼回`() {
        // 「abc」+1 个空行+「def」，在 abc 末尾回车 → 两行空行，块数不变
        val p = DocumentChunker.planEnter("abc\n", isLastBlock = false, oldBlankAfter = 1)
            as DocumentChunker.EnterPlan.KeepSelf
        val joined = p.body + "\n" + "\n".repeat(p.blankAfter) + "def"
        assertEquals("abc\n\n\ndef", joined)
    }
}