package top.yxanm.blogdeck.data.termux

import java.io.File
import java.io.RandomAccessFile

/**
 * 增量读日志文件。
 *
 * 为什么不直接 `File.readText()`：构建期间日志在长，全量读会让开销随行数线性增长，
 * 而且每轮都会重复解析已经处理过的内容。这里记录字节偏移，只读新增部分。
 *
 * 另一个细节：不按字节随意切分——先读到最后一个换行符为止再解码，
 * 否则多字节中文可能被截断在半路上，出现乱码。
 */
class LogTail(private val path: String) {

    private var offset = 0L
    private var carry = ByteArray(0)

    fun reset() {
        offset = 0L
        carry = ByteArray(0)
    }

    /** 返回自上次调用以来新增的完整行；没有新内容时返回空列表 */
    fun drain(): List<String> {
        val file = File(path)
        if (!file.exists()) return emptyList()

        // 文件比记录的偏移短，说明被重写或截断了，从头再来
        if (file.length() < offset) reset()
        if (file.length() == offset) return emptyList()

        val fresh = try {
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(offset)
                val size = (raf.length() - offset).coerceAtMost(MAX_CHUNK).toInt()
                val buf = ByteArray(size)
                val read = raf.read(buf)
                offset += read.coerceAtLeast(0)
                if (read > 0) buf.copyOf(read) else ByteArray(0)
            }
        } catch (e: Exception) {
            return emptyList()
        }
        if (fresh.isEmpty()) return emptyList()

        val all = carry + fresh
        val lastNewline = all.indexOfLast { it == '\n'.code.toByte() }
        if (lastNewline < 0) {
            carry = all
            return emptyList()
        }

        val text = String(all, 0, lastNewline, Charsets.UTF_8)
        carry = all.copyOfRange(lastNewline + 1, all.size)
        return text.split('\n').map { it.trimEnd('\r') }
    }

    private companion object {
        const val MAX_CHUNK = 512 * 1024L
    }
}