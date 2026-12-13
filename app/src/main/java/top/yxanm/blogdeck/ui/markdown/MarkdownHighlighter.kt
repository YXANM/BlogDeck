package top.yxanm.blogdeck.ui.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/**
 * 高亮用的颜色，从主题里取，避免硬编码和暗色主题打架。
 */
data class MarkdownColors(
    val heading: Color,
    val code: Color,
    val codeBackground: Color,
    val link: Color,
    val quote: Color,
    val frontmatter: Color,
    val fence: Color = quote,
    val fenceBackground: Color = codeBackground
)

/**
 * 马卡龙级别的 Markdown 高亮：只做「看得出来」的那几样，不做语法树。
 *
 * 性能上有两条硬约束，都是 13800 字实测逼出来的：
 * 1. 逐键重算要快。全篇扫描一次约 14ms，掉帧明显，所以只给光标附近
 *    [WINDOW_UP] … [WINDOW_DOWN] 行上色；行的状态（围栏、frontmatter）仍然
 *    从头走到尾，但那一段只读字符、不切字符串、不建 SpanStyle。
 * 2. 不产生垃圾。不用 substring / trimStart，直接在原字符串上比对字符；
 *    窗口外的行一个对象都不建。
 *
 * 另外仍然保留按文本缓存的兜底：同样的文本 + 同样的光标，直接复用上一次结果。
 */
class MarkdownHighlighter(private val colors: MarkdownColors) {

    private var cachedKey: Long = 0
    private var cachedText: String? = null
    private var cached: AnnotatedString? = null

    /** 只上色光标上下这么多行，够盖住一屏还有富余 */
    private val windowUp = 80
    private val windowDown = 160

    fun highlight(
        text: String,
        focusOffset: Int,
        inFence: Boolean = false,
        inFrontmatter: Boolean = false,
        allowFrontmatter: Boolean = true
    ): AnnotatedString {
        var key = (text.length.toLong() shl 32) or (focusOffset.toLong() and 0xffffffffL)
        if (inFence) key = key xor 0x100000000L
        if (inFrontmatter) key = key xor 0x200000000L
        if (!allowFrontmatter) key = key xor 0x400000000L
        if (text === cachedText && key == cachedKey) {
            cached?.let { return it }
        }
        val built = build(text, focusOffset, inFence, inFrontmatter, allowFrontmatter)
        cachedText = text
        cachedKey = key
        cached = built
        return built
    }

    /** 包成 VisualTransformation 给 BasicTextField 用；结果按文本与光标位置缓存 */
    fun asTransform(
        getFocusOffset: () -> Int,
        inFence: Boolean = false,
        inFrontmatter: Boolean = false,
        allowFrontmatter: Boolean = true
    ): VisualTransformation = object : VisualTransformation {
        override fun filter(text: AnnotatedString): TransformedText {
            val styled = highlight(text.text, getFocusOffset(), inFence, inFrontmatter, allowFrontmatter)
            return TransformedText(styled, OffsetMapping.Identity)
        }
    }

    private fun build(
        text: String,
        focusOffset: Int,
        startInFence: Boolean,
        startInFrontmatter: Boolean,
        allowFrontmatter: Boolean
    ): AnnotatedString {
        val focusLine = lineIndexAt(text, focusOffset)
        val windowFrom = if (focusLine < 0) 0 else (focusLine - windowUp).coerceAtLeast(0)
        val windowTo = if (focusLine < 0) Int.MAX_VALUE else focusLine + windowDown

        return buildAnnotatedString {
            append(text)

            var lineStart = 0
            var line = 0
            var inFence = startInFence
            var inFrontmatter = startInFrontmatter

            while (lineStart <= text.length) {
                var lineEnd = text.indexOf('\n', lineStart)
                if (lineEnd < 0) lineEnd = text.length

                // 缩进宽度：只数空格 / Tab，不切字符串
                var indent = lineStart
                while (indent < lineEnd) {
                    val c = text[indent]
                    if (c == ' ' || c == '\t') indent++ else break
                }

                val styled = line in windowFrom until windowTo

                when {
                    allowFrontmatter && line == 0 && isFrontmatterDelimiter(text, indent, lineEnd) -> {
                        inFrontmatter = true
                        if (styled) addStyle(SpanStyle(color = colors.frontmatter), lineStart, lineEnd)
                    }

                    inFrontmatter && isFrontmatterDelimiter(text, indent, lineEnd) -> {
                        inFrontmatter = false
                        if (styled) addStyle(SpanStyle(color = colors.frontmatter), lineStart, lineEnd)
                    }

                    inFrontmatter -> if (styled) {
                        addStyle(SpanStyle(color = colors.frontmatter), lineStart, lineEnd)
                    }

                    startsWithFence(text, indent, lineEnd) -> {
                        inFence = !inFence
                        if (styled) {
                            addStyle(
                                SpanStyle(
                                    color = colors.fence,
                                    fontFamily = FontFamily.Monospace,
                                    background = colors.fenceBackground
                                ),
                                indent,
                                lineEnd
                            )
                        }
                    }

                    inFence -> if (styled) {
                        addStyle(
                            SpanStyle(
                                color = colors.fence,
                                fontFamily = FontFamily.Monospace,
                                background = colors.fenceBackground
                            ),
                            lineStart,
                            lineEnd
                        )
                    }

                    else -> if (styled) {
                        val hashes = hashCount(text, indent, lineEnd)
                        if (hashes in 1..6 && indent + hashes < lineEnd && text[indent + hashes] == ' ') {
                            addStyle(
                                SpanStyle(color = colors.heading, fontWeight = FontWeight.SemiBold),
                                indent,
                                lineEnd
                            )
                            markInlineCode(text, indent + hashes, lineEnd)
                        } else if (indent < lineEnd && text[indent] == '>') {
                            addStyle(
                                SpanStyle(color = colors.quote, fontStyle = FontStyle.Italic),
                                indent,
                                lineEnd
                            )
                        } else {
                            markInlineCode(text, lineStart, lineEnd)
                            markBold(text, lineStart, lineEnd)
                            markLinks(text, lineStart, lineEnd)
                        }
                    }
                }

                line++
                if (lineEnd >= text.length) break
                lineStart = lineEnd + 1
            }
        }
    }

    /** 光标所在行号；拿不到（越界）返回 -1，表示整篇都上色 */
    private fun lineIndexAt(text: String, offset: Int): Int {
        if (offset <= 0) return 0
        if (offset > text.length) return -1
        var line = 0
        var i = 0
        while (i < offset) {
            if (text[i] == '\n') line++
            i++
        }
        return line
    }

    private fun isFrontmatterDelimiter(text: String, indent: Int, lineEnd: Int): Boolean =
        indent + 3 == lineEnd && text.startsWith("---", indent)

    private fun startsWithFence(text: String, indent: Int, lineEnd: Int): Boolean =
        indent + 3 <= lineEnd && text.startsWith("```", indent)

    private fun hashCount(text: String, indent: Int, lineEnd: Int): Int {
        var i = indent
        while (i < lineEnd && text[i] == '#' && i - indent < 6) i++
        return i - indent
    }

    /** 行内代码：`code` */
    private fun androidx.compose.ui.text.AnnotatedString.Builder.markInlineCode(
        text: String,
        from: Int,
        to: Int
    ) {
        var i = indexIn(text, "`", from, to)
        while (i >= 0) {
            val close = indexIn(text, "`", i + 1, to)
            if (close < 0) break
            addStyle(
                SpanStyle(
                    color = colors.code,
                    fontFamily = FontFamily.Monospace,
                    background = colors.codeBackground
                ),
                i,
                close + 1
            )
            i = indexIn(text, "`", close + 1, to)
        }
    }

    /** 粗体：**text** */
    private fun androidx.compose.ui.text.AnnotatedString.Builder.markBold(
        text: String,
        from: Int,
        to: Int
    ) {
        var i = indexIn(text, "**", from, to)
        while (i >= 0) {
            val close = indexIn(text, "**", i + 2, to)
            if (close < 0) break
            addStyle(SpanStyle(fontWeight = FontWeight.W900), i, close + 2)
            i = indexIn(text, "**", close + 2, to)
        }
    }

    /** 链接：[文字](地址)，只给地址染色，文字保持原样 */
    private fun androidx.compose.ui.text.AnnotatedString.Builder.markLinks(
        text: String,
        from: Int,
        to: Int
    ) {
        var i = indexIn(text, "](", from, to)
        while (i >= 0) {
            val close = indexIn(text, ")", i + 2, to)
            if (close < 0) break
            addStyle(SpanStyle(color = colors.link), i + 2, close + 1)
            i = indexIn(text, "](", close + 1, to)
        }
    }

    /** 在 [from, to) 范围内找 token，找不到或超出范围返回 -1 */
    private fun indexIn(text: String, token: String, from: Int, to: Int): Int {
        if (from >= to) return -1
        val at = text.indexOf(token, from)
        return if (at < 0 || at >= to) -1 else at
    }
}