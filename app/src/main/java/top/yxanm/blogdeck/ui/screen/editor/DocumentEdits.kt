package top.yxanm.blogdeck.ui.screen.editor

/**
 * T4.5③：编辑器里那些「跨块」的编辑动作与撤回栈。
 *
 * 编辑器把文章切成一块块独立的输入框（见 [DocumentChunker]），所以系统自带的
 * 选中、拖拽手柄、剪贴板都只在单块内生效——跨段复制一整节、把几段一起删掉，
 * 在手机上原本做不了。这里用「块区间」当选区：按块下标闭区间选中若干块，
 * 再把区间换算成整篇文本里的字符区间，复制 / 剪切 / 删除 / 粘贴替换都落到
 * 同一份拼接文本上，最后重新解析回块。
 *
 * 纯函数 + 纯 Kotlin 集合，不碰 Compose 状态，便于单测（见 DocumentEditsTest）。
 */

/** 一块的正文与它后面的空行数；与 [DocumentChunker.join] 的拼接口径一致 */
data class BlockText(val text: String, val blankAfter: Int)

/** 块区间：`start` / `end` 都是块下标，闭区间；顺序反了会自动归一 */
data class BlockRange(val start: Int, val end: Int) {

    val first: Int get() = minOf(start, end)
    val last: Int get() = maxOf(start, end)

    fun clamp(size: Int): BlockRange? {
        if (size <= 0) return null
        return BlockRange(first.coerceIn(0, size - 1), last.coerceIn(0, size - 1))
    }

    val blockCount: Int get() = last - first + 1
}

object DocumentEdits {

    /** 每块正文在整篇文本里的起始下标；长度与 blocks 一致 */
    fun blockStarts(head: String, blocks: List<BlockText>): List<Int> {
        val starts = ArrayList<Int>(blocks.size)
        var at = head.length
        blocks.forEachIndexed { index, block ->
            starts.add(at)
            at += block.text.length
            if (index < blocks.lastIndex) at += 1 + block.blankAfter
        }
        return starts
    }

    /**
     * 块区间对应的字符区间 `[from, to)`。
     * 选中的是「第一块的第一个字」到「最后一块的最后一个字」，不含块间空行。
     */
    fun spanOf(head: String, blocks: List<BlockText>, range: BlockRange): IntRange? {
        val r = range.clamp(blocks.size) ?: return null
        val starts = blockStarts(head, blocks)
        val from = starts[r.first]
        val to = starts[r.last] + blocks[r.last].text.length
        // 全选空块时 from == to，仍返回一个空区间，交给调用方判断
        return from until maxOf(to, from)
    }

    /** 选区内容（不含块间空行，与 [spanOf] 口径一致） */
    fun slice(text: String, head: String, blocks: List<BlockText>, range: BlockRange): String {
        val span = spanOf(head, blocks, range) ?: return ""
        if (span.isEmpty()) return ""
        return text.substring(span.first, span.last + 1)
    }

    /** 删除选区；连带把因此空出来的多余空行收一下，避免留下三四个连续空行 */
    fun delete(text: String, head: String, blocks: List<BlockText>, range: BlockRange): String {
        val span = spanOf(head, blocks, range) ?: return text
        val before = text.substring(0, span.first)
        val after = text.substring(span.last + 1)
        return tidyBlank(before, after)
    }

    /** 用剪贴板内容替换选区 */
    fun replace(
        text: String,
        head: String,
        blocks: List<BlockText>,
        range: BlockRange,
        insert: String
    ): String {
        val span = spanOf(head, blocks, range) ?: return text
        val before = text.substring(0, span.first)
        val after = text.substring(span.last + 1)
        if (insert.isEmpty()) return tidyBlank(before, after)
        val merged = before + insert + after
        return merged
    }

    /**
     * 删完一段后收拾接缝处的空行：
     * - 删的是第一块（前面没内容）→ 后面的分隔空行一起吃掉，不留行首空行；
     * - 删的是最后一块 → 前面的分隔空行一起吃掉；
     * - 删中间 → 两侧本来各带分隔换行，接缝处超过两个换行就压成两个（正好一个空行）。
     * 文件开头本来就是空行的情况（head）例外：那几行不属于任何一块，删块时原样保留。
     */
    private fun tidyBlank(before: String, after: String): String {
        val left = before.trimEnd('\n')
        val right = after.trimStart('\n')
        val trailing = before.length - left.length
        val leading = after.length - right.length
        if (left.isEmpty()) {
            // before 只有换行：那是文件开头的 head，保留；否则（真空）连着分隔换行一起丢
            return (if (before.isEmpty()) "" else before) + right
        }
        if (right.isEmpty()) return left
        if (trailing + leading <= 2) return before + after
        return left + "\n\n" + right
    }
}

/**
 * 撤回 / 重做栈。存的是整篇文本的快照——编辑器本身就是「整篇文本 ↔ 块列表」
 * 的双向映射，存快照比存 patch 简单，也不会在块合并、选区删除这些结构性操作上出错。
 *
 * 一次「输入停顿」记一步：调用方在编辑开始时把编辑前的文本交进来（[record]），
 * 停顿后再落栈，连打二十个字也只算一步。
 */
class DocumentHistory(private val limit: Int = 60) {

    private val past = ArrayDeque<String>()
    private val future = ArrayDeque<String>()

    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()
    val undoDepth: Int get() = past.size
    val redoDepth: Int get() = future.size

    /** 打开文件 / 保存后重新对齐基线：把历史清空，避免撤回到别的文件内容上 */
    fun reset() {
        past.clear()
        future.clear()
    }

    fun record(before: String) {
        if (past.lastOrNull() == before) return
        past.addLast(before)
        while (past.size > limit) past.removeFirst()
        future.clear()
    }

    /** 返回应当恢复的文本；没有可撤回时返回 null */
    fun undo(current: String): String? {
        val previous = past.removeLastOrNull() ?: return null
        future.addLast(current)
        return previous
    }

    fun redo(current: String): String? {
        val next = future.removeLastOrNull() ?: return null
        past.addLast(current)
        return next
    }
}