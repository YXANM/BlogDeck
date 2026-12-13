package top.yxanm.blogdeck.ui.screen.editor

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * T2.3b：把一篇 Markdown 按空行切成若干「块」，每块一个 BasicTextField。
 *
 * 为什么这么切：Compose 的文本排版是按整段重算的，一万字符的单文本框每敲一个字
 * 就要重排一遍全篇（实测 38–57ms/键，见 docs/spikes/05）。切块后放进 LazyColumn，
 * 编辑某块只重排那一块，滚动也只组合可见块。
 *
 * 约定：
 * - 块的正文不含分隔用的空行；`blankAfter` 记这一块后面原本有几个空行，
 *   拼回去时用 `"\n" + "\n" * blankAfter`，保证没改过的文件逐字节不变。
 * - 首尾的换行（含行首空行）单独存成 head / tail，避免解析时被吃掉。
 * - 块内允许出现空行（用户自己敲出来的），下次重新解析时才会拆成两块。
 */
class Chunk(
    initial: String,
    var blankAfter: Int
) {
    /** LazyColumn 的 key 必须能进 Bundle，所以用自增 Int 而不是对象本身 */
    val id: Int = nextId++

    val state = mutableStateOf(TextFieldValue(initial))
    val focus = FocusRequester()

    /**
     * 合并时被移出列表的块会被置为 true。LazyColumn 重组前，已经组合过的输入框
     * 还可能回调一次（位置已经变了），靠这个标记把迟到的回调丢掉，否则会误删
     * 顶到它位置上的那一块的正文。
     */
    var detached = false

    val text: String get() = state.value.text

    private companion object {
        var nextId = 1
    }
}

/** 每块开头的语法状态，用来给高亮器续上围栏 / frontmatter */
data class ChunkFlags(
    val inFence: Boolean = false,
    val inFrontmatter: Boolean = false
)

data class ParsedChunk(val text: String, val blankAfter: Int)

data class ParsedDocument(
    val head: String,
    val chunks: List<ParsedChunk>,
    val tail: String
)

object DocumentChunker {

    /** 把整篇文本切成块；纯函数，不碰 UI 状态 */
    fun parse(text: String): ParsedDocument {
        // 行首的空行（连续的 \n）整体留作 head
        var start = 0
        while (start < text.length && (text[start] == '\n' || text[start] == ' ' || text[start] == '\t')) {
            start++
        }
        val head = text.substring(0, start)

        // 行尾的换行整体留作 tail
        var end = text.length
        while (end > start && text[end - 1] == '\n') end--
        val tail = text.substring(end)

        val chunks = ArrayList<ParsedChunk>()
        val body = StringBuilder()
        var pendingBlank = 0
        var i = start
        var lineStart = start

        while (i <= end) {
            if (i == end || text[i] == '\n') {
                val line = text.substring(lineStart, i)
                if (line.isBlank()) {
                    if (body.isNotEmpty()) pendingBlank++
                } else {
                    if (pendingBlank > 0 && body.isNotEmpty()) {
                        chunks.add(ParsedChunk(body.toString(), pendingBlank))
                        body.setLength(0)
                        pendingBlank = 0
                    }
                    if (body.isNotEmpty()) body.append('\n')
                    body.append(line)
                }
                lineStart = i + 1
                if (i == end) break
            }
            i++
        }
        if (body.isNotEmpty()) chunks.add(ParsedChunk(body.toString(), pendingBlank))

        return ParsedDocument(head, chunks, tail)
    }

    /** 拼回整篇文本，正常情况下和原文件逐字节一致 */
    fun join(head: String, chunks: List<Chunk>, tail: String): String {
        if (chunks.isEmpty()) return head + tail
        val sb = StringBuilder(head.length + tail.length + 256)
        sb.append(head)
        chunks.forEachIndexed { index, chunk ->
            sb.append(chunk.text)
            if (index < chunks.lastIndex) {
                sb.append('\n')
                repeat(chunk.blankAfter) { sb.append('\n') }
            }
        }
        sb.append(tail)
        return sb.toString()
    }

    /**
     * 只算拼回来会有多长，不真的拼。
     * 编辑器每敲一个键都要更新字数，用 join 拼一遍万字符文本没必要。
     */
    fun lengthOf(head: String, chunks: List<Chunk>, tail: String): Int {
        var n = head.length + tail.length
        chunks.forEachIndexed { index, chunk ->
            n += chunk.text.length
            if (index < chunks.lastIndex) n += 1 + chunk.blankAfter
        }
        return n
    }

    /** 按块顺序推出每块开头的围栏 / frontmatter 状态 */
    fun flagsOf(chunks: List<Chunk>): List<ChunkFlags> {
        val result = ArrayList<ChunkFlags>(chunks.size)
        var inFence = false
        chunks.forEachIndexed { index, chunk ->
            val isFirst = index == 0
            val start = scanBlock(chunk.text, inFence, isFirst)
            result.add(ChunkFlags(start.inFence, start.inFrontmatter))
            inFence = start.endFence
        }
        return result
    }

    private data class BlockScan(
        val inFence: Boolean,
        val inFrontmatter: Boolean,
        val endFence: Boolean
    )

    private fun scanBlock(text: String, fenceAtStart: Boolean, isFirst: Boolean): BlockScan {
        var inFence = fenceAtStart
        var inFrontmatter = false
        var lineStart = 0
        var line = 0
        while (lineStart <= text.length) {
            var lineEnd = text.indexOf('\n', lineStart)
            if (lineEnd < 0) lineEnd = text.length
            var j = lineStart
            while (j < lineEnd && (text[j] == ' ' || text[j] == '\t')) j++
            val isDelimiter = j + 3 == lineEnd && text.startsWith("---", j)
            if (isFirst) {
                if (line == 0 && isDelimiter) inFrontmatter = true
                else if (inFrontmatter && isDelimiter) inFrontmatter = false
            }
            if (j + 3 <= lineEnd && text.startsWith("```", j)) inFence = !inFence
            line++
            if (lineEnd >= text.length) break
            lineStart = lineEnd + 1
        }
        // 第一块返回的是「块开头」的 frontmatter 状态（供上色用）；
        // 块首行就是围栏时，块内首行本身要算上围栏切换，这里回传起始值即可
        return BlockScan(inFence = fenceAtStart, inFrontmatter = false, endFence = inFence)
    }

    /**
     * 块里敲出了空行（段落分隔）就切开：返回 `(前段, 中间空行数, 后段)`，没有可切的位置返回 null。
     *
     * 不切的话这块会一直「横跨两段」，段落间距要等下次打开文件才出现（用户会以为没生效）。
     */
    fun splitOnBlank(text: String): Triple<String, Int, String>? {
        if (text.indexOf('\n') < 0) return null
        val lines = text.split('\n')
        var i = 1
        while (i < lines.size) {
            if (lines[i].isBlank()) {
                var j = i
                while (j < lines.size && lines[j].isBlank()) j++
                // 末尾那一个空字符串只是「行尾换行」的产物，不算空行
                val blank = if (j == lines.size) j - i - 1 else j - i
                val before = lines.subList(0, i).joinToString("\n")
                if (blank >= 1 && before.isNotBlank()) {
                    return Triple(before, blank, lines.subList(j, lines.size).joinToString("\n"))
                }
                i = j
            } else {
                i++
            }
        }
        return null
    }

    /**
     * 回车落到「块尾」时该怎么处理。
     *
     * 老实现在块尾回车只会把 `\n` 写进块内文本：块内于是多出一行空行，
     * 光标在同一块的下一行与块间空隙之间来回跳，字数与块数各 +1，
     * 而 `join` 又会把块尾换行和 `blankAfter` 各算一遍（见 docs/spikes/05 3i）。
     *
     * 这里把「尾部换行」显式拆出来，让它只体现为块间空行或新块：
     * - `KeepSelfAndNewBlock`：末块回车 → 自己去掉尾换行，后面新开一个空块，光标落到新块
     * - `KeepSelf`：中段回车 → 尾换行记进自己 `blankAfter`，不新增块
     * - `BlankToPrev`：空块里回车 → 空行记到上一块头上，块数不变
     *
     * 文本不以换行结尾（普通输入、退格）时返回 null，交给原有逻辑。
     */
    sealed interface EnterPlan {
        data class KeepSelfAndNewBlock(val body: String, val blankAfter: Int) : EnterPlan
        data class KeepSelf(val body: String, val blankAfter: Int) : EnterPlan
        data class BlankToPrev(val extraBlank: Int) : EnterPlan
    }

    fun planEnter(text: String, isLastBlock: Boolean, oldBlankAfter: Int): EnterPlan? {
        if (!text.endsWith("\n")) return null
        var end = text.length
        var newlines = 0
        while (end > 0 && text[end - 1] == '\n') {
            end--
            newlines++
        }
        val body = text.substring(0, end)
        if (body.isEmpty()) return EnterPlan.BlankToPrev(newlines)
        return if (isLastBlock) {
            // 末块没有「块间空行」可记，多出来的换行只能开新块承载：第一个 \n 是换行，其余是空行
            EnterPlan.KeepSelfAndNewBlock(body, (newlines - 1).coerceAtLeast(0))
        } else {
            EnterPlan.KeepSelf(body, oldBlankAfter + newlines)
        }
    }

    /** 重新按原文建块（打开文件、撤销改动时用） */
    fun chunksOf(parsed: ParsedDocument): List<Chunk> =
        parsed.chunks.map { Chunk(it.text, it.blankAfter) }.ifEmpty { listOf(Chunk("", 0)) }

    /** 换上新的块内容，并把光标放到 caret 处 */
    fun setText(chunk: Chunk, newText: String, caret: Int = newText.length) {
        chunk.state.value = TextFieldValue(newText, TextRange(caret.coerceIn(0, newText.length)))
    }
}