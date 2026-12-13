package top.yxanm.blogdeck.git

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.errors.GitAPIException
import org.eclipse.jgit.api.errors.NoHeadException
import org.eclipse.jgit.lib.PersonIdent
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.lib.EmptyProgressMonitor
import org.eclipse.jgit.transport.CredentialsProvider
import org.eclipse.jgit.transport.PushResult
import org.eclipse.jgit.transport.RefSpec
import org.eclipse.jgit.transport.RemoteRefUpdate
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import java.io.File

/**
 * 仓库快照：界面只依赖这个结构，不直接碰 JGit 对象（JGit 的 Repository 不是线程安全的，
 * 也不该被 Compose 持有）。
 */
/** 一条待提交变更：界面上「M 改了哪个文件」这类信息都从这里来 */
enum class ChangeKind(val label: String, val letter: String) {
    ADDED("新增", "A"),
    MODIFIED("修改", "M"),
    DELETED("删除", "D"),
    UNTRACKED("未跟踪", "?"),
    CONFLICT("冲突", "C")
}

data class ChangeEntry(val path: String, val kind: ChangeKind)

data class RepoSnapshot(
    val path: String,
    val isRepo: Boolean = false,
    val branch: String? = null,
    val remoteUrl: String? = null,
    val entries: List<ChangeEntry> = emptyList(),
    val ahead: Int = 0,
    val behind: Int = 0,
    val lastCommit: String? = null,
    val error: String? = null
) {
    val changes: List<String> get() = entries.map { it.path }
    val isClean: Boolean get() = entries.isEmpty()
}

/**
 * JGit 封装。所有方法都在 IO 线程跑，失败统一转成 Result，不把 JGit 的异常类型漏给 UI。
 *
 * 注意：这里操作的是共享存储（FUSE）上的 .git，性能比 ext4 差很多，
 * 大仓库的 index 读写会明显慢，S3 的实测数据见 docs/spikes/04。
 */
object GitRepo {

    private const val TAG = "BlogDeckGit"

    /** 只读快照，用于仓库页展示。 */
    suspend fun snapshot(workTree: File): RepoSnapshot = withContext(Dispatchers.IO) {
        val path = workTree.absolutePath
        if (!File(workTree, ".git").exists()) {
            return@withContext RepoSnapshot(path = path, isRepo = false)
        }
        runCatching {
            Git.open(workTree).use { git ->
                val repo = git.repository
                // 手机上的仓库是从 Windows 检出复制来的，工作区文件是 CRLF、仓库里存的是 LF。
                // JGit 默认不认 core.autocrlf，会把整棵树都判成 modified；这里在内存里打开它
                // （不写回 .git/config，避免动用户的仓库配置）。
                enableAutocrlf(repo)
                val entries = entriesOf(git, workTree)
                Log.i(TAG, "status entries=${entries.size}")
                RepoSnapshot(
                    path = path,
                    isRepo = true,
                    branch = repo.branch,
                    remoteUrl = repo.config.getString("remote", "origin", "url"),
                    entries = entries,
                    ahead = aheadOf(git),
                    lastCommit = lastCommitTitle(git),
                    error = null
                )
            }
        }.getOrElse { e ->
            RepoSnapshot(path = path, isRepo = true, error = e.friendly())
        }
    }

    /** 暂存全部改动并提交；工作区干净时返回失败，由界面提示「没有可提交的改动」。 */
    suspend fun commitAll(
        workTree: File,
        message: String,
        authorName: String,
        authorEmail: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            Git.open(workTree).use { git ->
                enableAutocrlf(git.repository)
                val changes = realChanges(git, workTree)
                if (changes.isEmpty()) {
                    throw IllegalStateException("工作区没有改动，不需要提交")
                }
                // addFilepattern(".") 只补新文件与修改；删除必须走 setUpdate
                git.add().addFilepattern(".").call()
                git.add().setUpdate(true).addFilepattern(".").call()

                val ident = PersonIdent(authorName, authorEmail)
                val commit = git.commit()
                    .setMessage(message)
                    .setAuthor(ident)
                    .setCommitter(ident)
                    .call()

                val short = commit.name.take(7)
                "已提交 ${changes.size} 个文件 · $short ${message.lineSequence().first()}"
            }
        }
    }

    /**
     * 推到 HTTPS 远端。仓库里原本配的是 SSH（git@github.com:...），JGit 没有私钥可用，
     * 所以这里显式把 URL 换成 HTTPS + PAT，不改真源的 .git/config。
     */
    suspend fun push(
        workTree: File,
        httpsUrl: String,
        branch: String,
        user: String,
        token: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            Git.open(workTree).use { git ->
                val results: Iterable<PushResult> = git.push()
                    .setRemote(httpsUrl)
                    .setCredentialsProvider(credentials(user, token))
                    .setRefSpecs(RefSpec("HEAD:refs/heads/$branch"))
                    .setTimeout(90)
                    .call()

                val updates = results.flatMap { it.remoteUpdates }
                val rejected = updates.filter {
                    it.status != RemoteRefUpdate.Status.OK &&
                        it.status != RemoteRefUpdate.Status.UP_TO_DATE
                }
                if (rejected.isNotEmpty()) {
                    throw IllegalStateException(
                        "推送被拒：" + rejected.joinToString("；") { "${it.remoteName} ${it.status} ${it.message.orEmpty()}" }
                    )
                }
                val head = updates.firstOrNull()?.newObjectId?.name()?.take(7)
                // 推送用的 refspec 不会更新 refs/remotes/origin/*，不补这一步「领先远端」会一直挂着
                updates.filter { it.status == RemoteRefUpdate.Status.OK }.forEach {
                    markRemoteTracking(git.repository, it.remoteName, it.newObjectId)
                }
                if (updates.all { it.status == RemoteRefUpdate.Status.UP_TO_DATE }) {
                    "远端已是最新（$branch）"
                } else {
                    "已推送 $branch · ${head ?: "完成"}"
                }
            }
        }
    }

    /** 克隆到空目录。目录非空时 JGit 会直接报错，不覆盖已有仓库。 */
    suspend fun clone(
        httpsUrl: String,
        target: File,
        branch: String,
        user: String,
        token: String,
        onMessage: (String) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            target.mkdirs()
            onMessage("克隆 $httpsUrl → ${target.absolutePath}")
            Log.i(TAG, "clone start url=$httpsUrl target=${target.absolutePath} branch=$branch")
            val started = System.currentTimeMillis()
            Git.cloneRepository()
                .setURI(httpsUrl)
                .setDirectory(target)
                .setBranch(branch)
                .setCredentialsProvider(credentials(user, token))
                .setTimeout(120)
                .setProgressMonitor(object : EmptyProgressMonitor() {
                    // 排障用：clone 卡住时看 logcat 就知道停在哪个阶段
                    override fun beginTask(title: String?, totalWork: Int) {
                        Log.i(TAG, "clone task: $title total=$totalWork")
                    }

                    override fun update(completed: Int) {
                        if (completed % 50 == 0) Log.i(TAG, "clone progress $completed")
                    }
                })
                .call()
                .use { }
            val seconds = (System.currentTimeMillis() - started) / 1000
            Log.i(TAG, "clone done in ${seconds}s")
            onMessage("克隆完成，用时 ${seconds}s")
            "克隆完成，用时 ${seconds}s"
        }.onFailure { Log.w(TAG, "clone failed", it) }
    }

    private fun credentials(user: String, token: String): CredentialsProvider =
        UsernamePasswordCredentialsProvider(user, token)

    // ---- T3.4：变更分类、单文件 diff、拉取、分支 ----

    /**
     * 逐条变更 + 类型。`realChanges` 只给路径（它要拿去做 add/commit 的判空），
     * 这里再补上 A/M/D/?/C，界面才好按类型上色。
     */
    private fun entriesOf(git: Git, workTree: File): List<ChangeEntry> {
        val status = git.status().call()
        val result = ArrayList<ChangeEntry>()
        status.added.forEach { result.add(ChangeEntry(it, ChangeKind.ADDED)) }
        status.changed.forEach { result.add(ChangeEntry(it, ChangeKind.MODIFIED)) }
        verifyModified(git.repository, workTree, status.modified)
            .forEach { result.add(ChangeEntry(it, ChangeKind.MODIFIED)) }
        status.removed.forEach { result.add(ChangeEntry(it, ChangeKind.DELETED)) }
        status.missing.forEach { result.add(ChangeEntry(it, ChangeKind.DELETED)) }
        status.untracked.forEach { result.add(ChangeEntry(it, ChangeKind.UNTRACKED)) }
        status.conflicting.forEach { result.add(ChangeEntry(it, ChangeKind.CONFLICT)) }
        return result.distinctBy { it.path }.sortedBy { it.path }
    }

    /**
     * 单个文件的 unified diff（工作区 vs 上次提交）。
     *
     * JGit 的 `DiffCommand` 只比「索引 vs 工作区」，对未跟踪文件什么都不输出，
     * 所以未跟踪文件走「整篇标 +」的兜底；纯删除的文件它反而给得很全（整篇标 -）。
     */
    suspend fun diff(workTree: File, path: String, maxLines: Int = 800): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                Git.open(workTree).use { git ->
                    val repo = git.repository
                    enableAutocrlf(repo)
                    val tracked = repo.resolve("HEAD:$path") != null
                    val file = File(workTree, path)
                    if (!tracked) {
                        if (!file.isFile) return@runCatching "（文件已不存在）"
                        if (file.length() > 512 * 1024) return@runCatching "（新文件 ${file.length() / 1024} KB，太大不显示）"
                        val text = runCatching { file.readText() }.getOrElse { "（二进制文件，不显示内容）" }
                        return@runCatching withCap(text.lineSequence().map { "+ $it" }, maxLines)
                    }
                    val out = java.io.ByteArrayOutputStream()
                    git.diff()
                        .setPathFilter(org.eclipse.jgit.treewalk.filter.PathFilter.create(path))
                        .setOutputStream(out)
                        .call()
                    val text = out.toString("UTF-8")
                    if (text.isBlank()) {
                        "（与上次提交只差换行符或空白，Git 认为没有内容变化）"
                    } else {
                        withCap(text.lineSequence(), maxLines)
                    }
                }
            }.onFailure { Log.w(TAG, "diff failed $path", it) }
        }

    private fun withCap(lines: Sequence<String>, maxLines: Int): String {
        val sb = StringBuilder()
        var n = 0
        var truncated = false
        for (line in lines) {
            if (n >= maxLines) {
                truncated = true
                break
            }
            sb.append(line).append('\n')
            n++
        }
        if (truncated) sb.append("…（只显示前 $maxLines 行）")
        return sb.toString().trimEnd('\n')
    }

    /**
     * 拉取。三道闸：工作区必须干净（否则中止，一个文件都不动）、走 HTTPS + PAT、
     * 只接受快进（手机端不做自动合并，分叉就明确报「已中止」）。
     */
    suspend fun pull(
        workTree: File,
        httpsUrl: String,
        branch: String,
        user: String,
        token: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            Git.open(workTree).use { git ->
                val repo = git.repository
                enableAutocrlf(repo)
                val dirty = realChanges(git, workTree)
                if (dirty.isNotEmpty()) {
                    throw IllegalStateException(
                        "工作区有 ${dirty.size} 个未提交改动（${dirty.first()}…），拉取已中止：先把改动提交或撤销"
                    )
                }
                git.fetch()
                    .setRemote(httpsUrl)
                    .setRefSpecs(RefSpec("+refs/heads/$branch:refs/remotes/origin/$branch"))
                    .setCredentialsProvider(credentials(user, token))
                    .setTimeout(90)
                    .call()

                val remote = repo.resolve("refs/remotes/origin/$branch")
                    ?: throw IllegalStateException("远端没有分支 $branch")
                val local = repo.resolve("refs/heads/$branch")
                if (local != null && local == remote) return@runCatching "远端已是最新（$branch）"

                val result = git.merge()
                    .include(remote)
                    .setFastForward(org.eclipse.jgit.api.MergeCommand.FastForwardMode.FF_ONLY)
                    .setCommit(false)
                    .call()
                when (result.mergeStatus) {
                    org.eclipse.jgit.api.MergeResult.MergeStatus.FAST_FORWARD,
                    org.eclipse.jgit.api.MergeResult.MergeStatus.ALREADY_UP_TO_DATE ->
                        "已更新到 ${remote.name.take(7)} · $branch"
                    org.eclipse.jgit.api.MergeResult.MergeStatus.CONFLICTING -> {
                        // FF_ONLY 下基本到不了这里，真到这一步立刻回滚，不留半个合并
                        runCatching { git.reset().setMode(org.eclipse.jgit.api.ResetCommand.ResetType.HARD).call() }
                        throw IllegalStateException("拉取产生冲突，已中止并回滚到本地 HEAD；请到电脑上合并")
                    }
                    else -> throw IllegalStateException(
                        "本地与远端已分叉（${result.mergeStatus}），拉取已中止：工作区没有被改动，需要手动合并"
                    )
                }
            }
        }.onFailure { Log.w(TAG, "pull failed", it) }
    }

    /** 本地分支列表 + 当前分支 */
    suspend fun branches(workTree: File): Result<Pair<String?, List<String>>> =
        withContext(Dispatchers.IO) {
            runCatching {
                Git.open(workTree).use { git ->
                    val current = git.repository.branch
                    val names = git.branchList().call()
                        .map { org.eclipse.jgit.lib.Repository.shortenRefName(it.name) }
                        .sorted()
                    current to names
                }
            }
        }

    /** 切换分支。有未提交改动且与目标分支冲突时 JGit 会抛 CheckoutConflictException，这里翻成人话。 */
    suspend fun checkout(workTree: File, name: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            Git.open(workTree).use { git ->
                enableAutocrlf(git.repository)
                git.checkout().setName(name).call()
                "已切到 $name（${realChanges(git, workTree).size} 个待提交随工作区带过来）"
            }
        }.recoverCatching { e ->
            throw IllegalStateException(
                when (e) {
                    is org.eclipse.jgit.api.errors.CheckoutConflictException ->
                        "切换已中止：有未提交改动与 $name 冲突，当前分支没有变。先提交或撤销再来"
                    else -> "切换失败：${e.message ?: e.javaClass.simpleName}"
                }
            )
        }
    }

    /** 当前 HEAD 的提交时间（毫秒）。推送软门禁用它判断「构建之后是不是又提交了」 */
    suspend fun headTime(workTree: File): Long? = withContext(Dispatchers.IO) {
        runCatching {
            Git.open(workTree).use { git ->
                git.log().setMaxCount(1).call().firstOrNull()?.commitTime?.toLong()?.times(1000)
            }
        }.getOrNull()
    }

    /** 推送成功后把 refs/remotes/origin/<branch> 指向新提交，让「领先远端」归零。 */
    private fun markRemoteTracking(repo: Repository, remoteName: String, newId: org.eclipse.jgit.lib.ObjectId?) {
        if (newId == null) return
        val branch = remoteName?.removePrefix("refs/heads/") ?: return
        val ref = "refs/remotes/origin/$branch"
        runCatching {
            val update = repo.updateRef(ref)
            update.setNewObjectId(newId)
            update.setForceUpdate(true)
            update.update()
            Log.i(TAG, "remote-tracking $ref -> ${newId.name().take(7)}")
        }.onFailure { Log.w(TAG, "remote-tracking update failed", it) }
    }

    /**
     * 工作区里「真正需要提交」的路径。
     *
     * JGit 的 status 比 add 的 clean filter 更严格：只差换行符（CRLF ↔ LF）的文件，
     * add 之后 blob 不变（不算改动），但 status 会报 modified。所以这里对每个疑似 modified
     * 的文件自己算一遍 blob id（原始内容 + CRLF 归一化两种都试）跟索引比对，只有真的不同才算。
     */
    private fun realChanges(git: Git, workTree: File): List<String> {
        val status = git.status().call()
        val realMissing = verifyModified(git.repository, workTree, status.modified)
        return (
            status.added + status.changed + realMissing + status.removed +
                status.missing + status.untracked + status.conflicting
            ).toSortedSet().toList()
    }

    private fun verifyModified(
        repo: Repository,
        workTree: File,
        suspects: Collection<String>
    ): List<String> {
        if (suspects.isEmpty()) return emptyList()
        val cache = runCatching { repo.readDirCache() }.getOrNull() ?: return suspects.toList()
        val digest = java.security.MessageDigest.getInstance("SHA-1")
        return suspects.filter { rel ->
            val entry = cache.getEntry(rel) ?: return@filter true
            val file = File(workTree, rel)
            if (!file.isFile || file.length() > 8L * 1024 * 1024) return@filter true
            val content = runCatching { file.readBytes() }.getOrNull() ?: return@filter true
            val variants = mutableListOf(content)
            if (content.any { it == 0x0D.toByte() }) {
                val text = runCatching { content.toString(Charsets.UTF_8) }.getOrNull()
                if (text != null) variants.add(text.replace("\r\n", "\n").toByteArray(Charsets.UTF_8))
            }
            val entryName = entry.objectId.name()
            variants.none { bytes ->
                digest.reset()
                digest.update("blob ${bytes.size}\u0000".toByteArray(Charsets.UTF_8))
                digest.update(bytes)
                org.eclipse.jgit.lib.ObjectId.fromRaw(digest.digest()).name() == entryName
            }
        }
    }

    /**
     * 内存里打开 core.autocrlf，不 save()，所以不会改到磁盘上的 .git/config。
     */
    private fun enableAutocrlf(repo: Repository) {
        runCatching { repo.config.setString("core", null, "autocrlf", "true") }
    }

    private fun aheadOf(git: Git): Int = runCatching {
        val repo: Repository = git.repository
        val branch = repo.branch ?: return@runCatching 0
        val local = repo.resolve("refs/heads/$branch") ?: return@runCatching 0
        val remote = repo.resolve("refs/remotes/origin/$branch") ?: return@runCatching 0
        RevWalk(repo).use { walk ->
            walk.markStart(walk.parseCommit(local))
            walk.markUninteresting(walk.parseCommit(remote))
            walk.count()
        }
    }.getOrDefault(0)

    private fun lastCommitTitle(git: Git): String? = runCatching {
        git.log().setMaxCount(1).call().firstOrNull()?.let { commit ->
            "${commit.name.take(7)} ${commit.shortMessage}"
        }
    }.getOrNull()

    private fun Throwable.friendly(): String = when (this) {
        is NoHeadException -> "仓库还没有任何提交"
        is GitAPIException -> message ?: "Git 操作失败"
        else -> message ?: this::class.java.simpleName
    }
}