package top.yxanm.blogdeck.git

import kotlinx.coroutines.runBlocking
import org.eclipse.jgit.api.Git
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * T3.4：拉取的三道闸（工作区干净 / 只接受快进 / 分叉就中止）与 diff 的输出形状。
 *
 * 全程用两个临时仓库（一个 bare 当远端、一个当工作区）跑真 JGit，
 * 不碰手机上的真源，也不需要网络和 PAT。
 */
class GitPullDiffTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var remoteDir: File
    private lateinit var workDir: File
    private var branch = "master"

    /** 建 bare 远端 + 工作区，并推第一个提交过去 */
    private fun setup() {
        remoteDir = File(tmp.root, "remote.git")
        Git.init().setBare(true).setDirectory(remoteDir).call().close()

        workDir = File(tmp.root, "work")
        Git.init().setDirectory(workDir).call().use { git ->
            File(workDir, "README.md").writeText("# v1\n")
            git.add().addFilepattern(".").call()
            git.commit().setMessage("v1")
                .setAuthor("t", "t@example.com").setCommitter("t", "t@example.com").call()
            branch = git.repository.branch
            git.push().setRemote(remoteDir.toURI().toString())
                .setRefSpecs(org.eclipse.jgit.transport.RefSpec("refs/heads/$branch:refs/heads/$branch"))
                .call()
        }
    }

    private fun remoteUrl() = remoteDir.toURI().toString()

    /** 模拟「别人在电脑上又推了一个提交」 */
    private fun pushUpstream(content: String) {
        val other = File(tmp.root, "other")
        Git.cloneRepository().setURI(remoteUrl()).setDirectory(other).call().use { git ->
            File(other, "README.md").writeText(content)
            git.add().addFilepattern(".").call()
            git.commit().setMessage("upstream")
                .setAuthor("o", "o@example.com").setCommitter("o", "o@example.com").call()
            git.push().setCredentialsProvider(
                org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider("", "")
            ).call()
        }
    }

    @Test
    fun `拉取快进：远端新提交落到工作区`() = runBlocking {
        setup()
        pushUpstream("# v2 远端更新\n")
        val result = GitRepo.pull(workDir, remoteUrl(), branch, "u", "t")
        assertTrue(result.exceptionOrNull()?.message, result.isSuccess)
        assertTrue(File(workDir, "README.md").readText().contains("v2"))
    }

    @Test
    fun `没有新提交时给「已是最新」`() = runBlocking {
        setup()
        val result = GitRepo.pull(workDir, remoteUrl(), branch, "u", "t")
        assertTrue(result.exceptionOrNull()?.message, result.isSuccess)
        assertTrue(result.getOrThrow().contains("已是最新"))
    }

    @Test
    fun `工作区有改动就中止，且不动文件`() = runBlocking {
        setup()
        pushUpstream("# v2\n")
        val local = File(workDir, "README.md")
        local.writeText("# 本地没提交的改动\n")

        val result = GitRepo.pull(workDir, remoteUrl(), branch, "u", "t")
        assertTrue(result.isFailure)
        val message = result.exceptionOrNull()!!.message.orEmpty()
        assertTrue(message, message.contains("已中止"))
        assertEquals("# 本地没提交的改动\n", local.readText())
    }

    @Test
    fun `本地与远端分叉时中止而不是自动合并`() = runBlocking {
        setup()
        // 本地先提交一个没推的
        Git.open(workDir).use { git ->
            File(workDir, "local.txt").writeText("local\n")
            git.add().addFilepattern(".").call()
            git.commit().setMessage("local only")
                .setAuthor("t", "t@example.com").setCommitter("t", "t@example.com").call()
        }
        // 远端也前进
        pushUpstream("# v2 remote\n")

        val result = GitRepo.pull(workDir, remoteUrl(), branch, "u", "t")
        assertTrue(result.isFailure)
        val message = result.exceptionOrNull()!!.message.orEmpty()
        assertTrue(message, message.contains("分叉") || message.contains("已中止"))
        // 本地那个提交还在，没被 reset 掉
        Git.open(workDir).use { git ->
            assertEquals("local only", git.log().setMaxCount(1).call().first().shortMessage)
        }
    }

    @Test
    fun `diff 给出 unified 形状，删改行带正负号`() = runBlocking {
        setup()
        File(workDir, "README.md").writeText("# v1\n新增一行\n")
        val diff = GitRepo.diff(workDir, "README.md").getOrThrow()
        assertTrue(diff, diff.contains("--- a/README.md"))
        assertTrue(diff, diff.contains("+++ b/README.md"))
        assertTrue(diff, diff.contains("+新增一行"))
    }

    @Test
    fun `未跟踪文件按整篇新增显示`() = runBlocking {
        setup()
        File(workDir, "notes.md").writeText("第一行\n第二行\n")
        val diff = GitRepo.diff(workDir, "notes.md").getOrThrow()
        assertTrue(diff, diff.contains("+ 第一行"))
        assertTrue(diff, diff.contains("+ 第二行"))
    }

    @Test
    fun `变更列表能区分修改与未跟踪`() = runBlocking {
        setup()
        File(workDir, "README.md").writeText("# v1 改了\n")
        File(workDir, "new.md").writeText("新文件\n")

        val entries = GitRepo.snapshot(workDir).entries
        val byPath = entries.associateBy { it.path }
        assertEquals(ChangeKind.MODIFIED, byPath["README.md"]?.kind)
        assertEquals(ChangeKind.UNTRACKED, byPath["new.md"]?.kind)
    }

    @Test
    fun `有冲突改动时切分支中止并保留当前分支`() = runBlocking {
        setup()
        // 建一个分支，把 README 改成另一份内容
        Git.open(workDir).use { git ->
            git.checkout().setCreateBranch(true).setName("other").call()
            File(workDir, "README.md").writeText("# other 分支的内容\n")
            git.add().addFilepattern(".").call()
            git.commit().setMessage("other")
                .setAuthor("t", "t@example.com").setCommitter("t", "t@example.com").call()
            git.checkout().setName(branch).call()
        }
        // 工作区里 README 有未提交改动，切过去会撞上
        File(workDir, "README.md").writeText("# 本地未提交\n")

        val result = GitRepo.checkout(workDir, "other")
        assertTrue(result.isFailure)
        val message = result.exceptionOrNull()!!.message.orEmpty()
        assertTrue(message, message.contains("中止") || message.contains("切换失败"))
        Git.open(workDir).use { git -> assertEquals(branch, git.repository.branch) }
    }
}