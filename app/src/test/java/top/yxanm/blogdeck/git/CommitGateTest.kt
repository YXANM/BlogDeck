package top.yxanm.blogdeck.git

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** T3.5 提交硬校验 / 推送软门禁的红线清单 */
class CommitGateTest {

    private fun entry(path: String, kind: ChangeKind = ChangeKind.MODIFIED) = ChangeEntry(path, kind)

    // ---- 提交硬校验：必须拦 ----

    @Test
    fun `private-src 明文待提交就拦下`() {
        val report = CommitGate.commit(
            listOf(
                entry("src/content/posts/game.md"),
                entry("src/content/private-src/game.md", ChangeKind.UNTRACKED)
            )
        )
        assertTrue(report.blocked)
        assertEquals(1, report.blocks.size)
        assertTrue(report.blocks.first().title.contains("明文私密源"))
        // 提示里要点名到文件，别只说「有问题」
        assertTrue(report.blocks.first().detail.contains("src/content/private-src/game.md"))
    }

    @Test
    fun `private-src 的删除不算泄露，不该拦`() {
        val report = CommitGate.commit(
            listOf(entry("src/content/private-src/game.md", ChangeKind.DELETED))
        )
        assertFalse(report.blocked)
    }

    @Test
    fun `构建产物和依赖进提交也要拦`() {
        val report = CommitGate.commit(
            listOf(
                entry("dist/index.html", ChangeKind.UNTRACKED),
                entry("node_modules/foo/index.js", ChangeKind.UNTRACKED),
                entry(".astro/types.d.ts", ChangeKind.UNTRACKED)
            )
        )
        assertTrue(report.blocked)
        assertTrue(report.blocks.any { it.title.contains("构建产物") })
    }

    @Test
    fun `密钥与环境变量文件要拦`() {
        val report = CommitGate.commit(
            listOf(entry(".env", ChangeKind.UNTRACKED), entry("keys/release.jks", ChangeKind.UNTRACKED))
        )
        assertTrue(report.blocked)
        assertTrue(report.blocks.any { it.title.contains("密钥") })
    }

    @Test
    fun `env example 是模板文件，不拦`() {
        val report = CommitGate.commit(listOf(entry(".env.example", ChangeKind.UNTRACKED)))
        assertFalse(report.blocked)
    }

    @Test
    fun `未解决的冲突要拦`() {
        val report = CommitGate.commit(listOf(entry("src/content/posts/a.md", ChangeKind.CONFLICT)))
        assertTrue(report.blocked)
        assertTrue(report.blocks.any { it.title.contains("冲突") })
    }

    @Test
    fun `同一份报告里多条红线一起列出来`() {
        val report = CommitGate.commit(
            listOf(
                entry("src/content/private-src/x.md", ChangeKind.ADDED),
                entry("dist/a.html", ChangeKind.UNTRACKED),
                entry(".env", ChangeKind.UNTRACKED)
            )
        )
        assertEquals(3, report.blocks.size)
        assertTrue(report.body().contains("private-src"))
        assertTrue(report.body().contains("dist/"))
        assertTrue(report.body().contains(".env"))
    }

    // ---- 提交硬校验：不该拦 ----

    @Test
    fun `正常的文章改动不拦`() {
        val report = CommitGate.commit(
            listOf(
                entry("src/content/posts/第一篇博客.md"),
                entry("src/content/posts/新文章.md", ChangeKind.ADDED),
                entry("package.json"),
                entry("astro.config.mjs")
            )
        )
        assertFalse(report.blocked)
        assertTrue(report.warns.isEmpty())
    }

    @Test
    fun `工作区干净时什么都没`() {
        val report = CommitGate.commit(emptyList())
        assertFalse(report.blocked)
        assertTrue(report.issues.isEmpty())
    }

    @Test
    fun `两个以上编辑器状态文件只给提醒，不拦`() {
        val report = CommitGate.commit(
            listOf(
                entry("src/content/posts/.obsidian/workspace.json"),
                entry("src/content/posts/.obsidian/hotkeys.json", ChangeKind.UNTRACKED)
            )
        )
        assertFalse(report.blocked)
        assertEquals(1, report.warns.size)
        assertTrue(report.warns.first().title.contains("编辑器状态"))
    }

    @Test
    fun `文件特别多时提一句`() {
        val entries = (1..40).map { entry("src/content/posts/p$it.md") }
        val report = CommitGate.commit(entries)
        assertFalse(report.blocked)
        assertTrue(report.warns.any { it.title.contains("40") })
    }

    // ---- 推送软门禁 ----

    @Test
    fun `没构建过就推送要给提醒`() {
        val report = CommitGate.push(lastBuild = null, headTimeMillis = 1000L)
        assertEquals(1, report.warns.size)
        assertTrue(report.warns.first().title.contains("没在本机跑过构建"))
        assertFalse(report.blocked)
    }

    @Test
    fun `上次构建失败要提醒`() {
        val report = CommitGate.push(BuildRecord(exitCode = 1, atMillis = 2000L), headTimeMillis = 1000L)
        assertTrue(report.warns.any { it.title.contains("exit 1") })
    }

    @Test
    fun `构建之后又提交了要提醒`() {
        val report = CommitGate.push(BuildRecord(exitCode = 0, atMillis = 2000L), headTimeMillis = 5000L)
        assertTrue(report.warns.any { it.title.contains("构建之后又提交") })
    }

    @Test
    fun `构建成功且就是当前提交，直接放行`() {
        val report = CommitGate.push(BuildRecord(exitCode = 0, atMillis = 5000L), headTimeMillis = 4000L)
        assertTrue(report.warns.isEmpty())
        assertFalse(report.blocked)
    }

    @Test
    fun `读不到 HEAD 时间时不做「构建之后又提交」的判断`() {
        val report = CommitGate.push(BuildRecord(exitCode = 0, atMillis = 5000L), headTimeMillis = null)
        assertTrue(report.warns.isEmpty())
    }
}