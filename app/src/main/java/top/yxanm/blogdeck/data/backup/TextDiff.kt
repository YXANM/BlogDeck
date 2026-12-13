package top.yxanm.blogdeck.data.backup

/**
 * T4.3②：把备份里的文件当作历史版本，与仓库当前内容做行级 diff。
 *
 * 不用 JGit——备份里的内容不在 Git 对象库里，只能自己比。这边是标准 LCS
 * （最长公共子序列），输出接近 unified diff 的 `@@ -a,b +c,d @@` 形式，带 3 行上下文。
 * 纯文本、纯 Kotlin，可在 JVM 单测里跑。
 */
object TextDiff {

    private const val CONTEXT = 3

    /** 两边都超过这个行数就不做 LCS（DP 表会吃几十 MB），退回「整段替换」 */
    private const val MAX_LCS_LINES = 800

    private data class Op(val kind: Char, val oldLine: Int, val newLine: Int, val text: String)

    fun diff(oldText: String, newText: String, maxLines: Int = 600): String {
        if (oldText == newText) return "（与备份完全一样，没有内容变化）"
        val oldLines = linesOf(oldText)
        val newLines = linesOf(newText)
        if (oldLines.size > MAX_LCS_LINES || newLines.size > MAX_LCS_LINES) {
            return fullReplace(oldLines, newLines, maxLines)
        }

        // LCS 表：lcs[i][j] = a[i..] 与 b[j..] 的最长公共长度
        val n = oldLines.size
        val m = newLines.size
        val lcs = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                lcs[i][j] = if (oldLines[i] == newLines[j]) {
                    lcs[i + 1][j + 1] + 1
                } else {
                    maxOf(lcs[i + 1][j], lcs[i][j + 1])
                }
            }
        }

        val ops = ArrayList<Op>(n + m)
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                oldLines[i] == newLines[j] -> {
                    ops.add(Op(' ', i + 1, j + 1, oldLines[i]))
                    i++
                    j++
                }
                lcs[i + 1][j] >= lcs[i][j + 1] -> {
                    ops.add(Op('-', i + 1, j + 1, oldLines[i]))
                    i++
                }
                else -> {
                    ops.add(Op('+', i + 1, j + 1, newLines[j]))
                    j++
                }
            }
        }
        while (i < n) {
            ops.add(Op('-', i + 1, j + 1, oldLines[i]))
            i++
        }
        while (j < m) {
            ops.add(Op('+', i + 1, j + 1, newLines[j]))
            j++
        }

        // 只保留改动附近 CONTEXT 行，连续片段之间离得近就并成一块
        val keep = BooleanArray(ops.size)
        ops.forEachIndexed { index, op ->
            if (op.kind == ' ') return@forEachIndexed
            val from = (index - CONTEXT).coerceAtLeast(0)
            val to = (index + CONTEXT).coerceAtMost(ops.lastIndex)
            for (k in from..to) keep[k] = true
        }

        val sb = StringBuilder()
        var emitted = 0
        var truncated = false
        var index = 0
        while (index < ops.size) {
            if (!keep[index]) {
                index++
                continue
            }
            var end = index
            while (end + 1 < ops.size && keep[end + 1]) end++
            val hunk = ops.subList(index, end + 1)
            if (emitted >= maxLines) {
                truncated = true
                break
            }
            sb.append(
                "@@ -" + hunk.first().oldLine + "," + hunk.count { it.kind != '+' } +
                    " +" + hunk.first().newLine + "," + hunk.count { it.kind != '-' } + " @@\n"
            )
            for (op in hunk) {
                if (emitted >= maxLines) {
                    truncated = true
                    break
                }
                sb.append(op.kind).append(' ').append(op.text).append('\n')
                emitted++
            }
            if (truncated) break
            index = end + 1
        }
        if (truncated) sb.append("…（只显示前 $maxLines 行）\n")
        return sb.toString().trimEnd('\n')
    }

    /** 末尾那个换行不算一行；中间的空行照旧保留 */
    private fun linesOf(text: String): List<String> =
        text.split('\n').let { if (it.isNotEmpty() && it.last().isEmpty()) it.dropLast(1) else it }

    /** 长文兜底：不做 LCS，旧、新各占一半预算，整段标 - / + */
    private fun fullReplace(oldLines: List<String>, newLines: List<String>, maxLines: Int): String {
        val sb = StringBuilder()
        sb.append("@@ -1,${oldLines.size} +1,${newLines.size} @@\n")
        val half = (maxLines / 2).coerceAtLeast(1)
        var truncated = false
        oldLines.forEachIndexed { index, line ->
            if (index < half) sb.append("- ").append(line).append('\n') else truncated = true
        }
        newLines.forEachIndexed { index, line ->
            if (index < maxLines - half) sb.append("+ ").append(line).append('\n') else truncated = true
        }
        if (truncated) sb.append("…（只显示前 $maxLines 行）\n")
        return sb.toString().trimEnd('\n')
    }
}
