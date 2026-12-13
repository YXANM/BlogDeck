package top.yxanm.blogdeck.ui.screen.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 跨块选区与撤回栈的纯逻辑。
 * 夹具固定用「head 为空 + 三块 + 段间一个空行」，这样字符下标一眼能算出来：
 *   `AAA\n\nBBB\n\nCCC`（3 + 2 + 3 + 2 + 3 = 13 字符）
 */
class DocumentEditsTest {

    private val blocks = listOf(
        BlockText("AAA", 1),
        BlockText("BBB", 1),
        BlockText("CCC", 0)
    )
    private val full = "AAA\n\nBBB\n\nCCC"

    @Test
    fun `块起点按 join 口径算`() {
        assertEquals(listOf(0, 5, 10), DocumentEdits.blockStarts("", blocks))
    }

    @Test
    fun `带 head 的块起点整体后移`() {
        assertEquals(listOf(2, 7, 12), DocumentEdits.blockStarts("\n\n", blocks))
    }

    @Test
    fun `单块区间只覆盖这块正文`() {
        val span = DocumentEdits.spanOf("", blocks, BlockRange(1, 1))!!
        assertEquals(5, span.first)
        assertEquals(7, span.last)
        assertEquals("BBB", DocumentEdits.slice(full, "", blocks, BlockRange(1, 1)))
    }

    @Test
    fun `跨块区间不含块间空行`() {
        assertEquals("AAA\n\nBBB", DocumentEdits.slice(full, "", blocks, BlockRange(0, 1)))
        assertEquals("BBB\n\nCCC", DocumentEdits.slice(full, "", blocks, BlockRange(1, 2)))
        assertEquals(full, DocumentEdits.slice(full, "", blocks, BlockRange(0, 2)))
    }

    @Test
    fun `区间写反了也能选中`() {
        assertEquals("AAA\n\nBBB", DocumentEdits.slice(full, "", blocks, BlockRange(1, 0)))
    }

    @Test
    fun `越界下标会夹到合法范围`() {
        assertEquals(full, DocumentEdits.slice(full, "", blocks, BlockRange(-3, 99)))
        assertNull(DocumentEdits.spanOf("", emptyList(), BlockRange(0, 0)))
    }

    @Test
    fun `删除中间一块只留下一个空行`() {
        assertEquals("AAA\n\nCCC", DocumentEdits.delete(full, "", blocks, BlockRange(1, 1)))
    }

    @Test
    fun `删除首块不留行首空行`() {
        assertEquals("BBB\n\nCCC", DocumentEdits.delete(full, "", blocks, BlockRange(0, 0)))
    }

    @Test
    fun `删除末块不留行尾空行`() {
        assertEquals("AAA\n\nBBB", DocumentEdits.delete(full, "", blocks, BlockRange(2, 2)))
    }

    @Test
    fun `全删只剩接缝里的换行被压成一个空行`() {
        // 三块全删：before 与 after 都是空串，结果为空
        assertEquals("", DocumentEdits.delete(full, "", blocks, BlockRange(0, 2)))
    }

    @Test
    fun `粘贴替换把选区换成新内容`() {
        assertEquals(
            "AAA\n\n新的一段\n\nCCC",
            DocumentEdits.replace(full, "", blocks, BlockRange(1, 1), "新的一段")
        )
    }

    @Test
    fun `替换成空串等价于删除`() {
        assertEquals("AAA\n\nCCC", DocumentEdits.replace(full, "", blocks, BlockRange(1, 1), ""))
    }

    @Test
    fun `首块带 head 时删除仍保住 head`() {
        val doc = "\n\nAAA\n\nBBB"
        val three = listOf(BlockText("AAA", 1), BlockText("BBB", 0))
        assertEquals("\n\nBBB", DocumentEdits.delete(doc, "\n\n", three, BlockRange(0, 0)))
    }

    @Test
    fun `空块选区的复制结果为空串而不是抛异常`() {
        val empty = listOf(BlockText("", 0), BlockText("X", 0))
        assertEquals("", DocumentEdits.slice("X", "", empty, BlockRange(0, 0)))
    }
}

/** 撤回栈：连打一段字算一步、撤回后能重做、基线重置后不可撤回 */
class DocumentHistoryTest {

    @Test
    fun `空栈时撤回重做都返回 null`() {
        val h = DocumentHistory()
        assertFalse(h.canUndo)
        assertFalse(h.canRedo)
        assertNull(h.undo("A"))
        assertNull(h.redo("A"))
    }

    @Test
    fun `记录后可以撤回`() {
        val h = DocumentHistory()
        h.record("A")
        assertTrue(h.canUndo)
        assertEquals("A", h.undo("AB"))
        assertTrue(h.canRedo)
    }

    @Test
    fun `撤回之后能重做回原样`() {
        val h = DocumentHistory()
        h.record("A")
        assertEquals("A", h.undo("AB"))
        assertEquals("AB", h.redo("A"))
        assertFalse(h.canRedo)
    }

    @Test
    fun `连续重复的基线只记一次`() {
        val h = DocumentHistory()
        h.record("A")
        h.record("A")
        h.record("A")
        assertEquals(1, h.undoDepth)
    }

    @Test
    fun `新的编辑会清掉重做栈`() {
        val h = DocumentHistory()
        h.record("A")
        h.undo("AB")
        h.record("A")
        assertFalse(h.canRedo)
    }

    @Test
    fun `超过上限从最老的开始丢`() {
        val h = DocumentHistory(limit = 3)
        listOf("1", "2", "3", "4").forEach { h.record(it) }
        assertEquals(3, h.undoDepth)
        // 栈里只剩 2 / 3 / 4，连撤三次后就没有了
        assertEquals("4", h.undo("current"))
        assertEquals("3", h.undo("4"))
        assertEquals("2", h.undo("3"))
        assertNull(h.undo("2"))
    }

    @Test
    fun `reset 之后两条栈都清空`() {
        val h = DocumentHistory()
        h.record("A")
        h.undo("AB")
        h.reset()
        assertFalse(h.canUndo)
        assertFalse(h.canRedo)
    }
}