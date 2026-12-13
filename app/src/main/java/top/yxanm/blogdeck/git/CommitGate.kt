package top.yxanm.blogdeck.git

/** 一条门禁结论：BLOCK 直接拦下，WARN 只要求用户确认一次 */
enum class GateLevel { BLOCK, WARN }

data class GateIssue(val level: GateLevel, val title: String, val detail: String)

data class GateReport(val issues: List<GateIssue> = emptyList()) {
    val blocks: List<GateIssue> get() = issues.filter { it.level == GateLevel.BLOCK }
    val warns: List<GateIssue> get() = issues.filter { it.level == GateLevel.WARN }
    val blocked: Boolean get() = blocks.isNotEmpty()

    /** 弹窗正文：一条问题两行（标题 + 说明） */
    fun body(): String = issues.joinToString("\n\n") { "${it.title}\n${it.detail}" }
}

/** 一次构建的结果。时间取日志文件的 mtime，所以「在别的页面跑完的构建」也算数。 */
data class BuildRecord(val exitCode: Int, val atMillis: Long) {
    val ok: Boolean get() = exitCode == 0
}

/**
 * 提交硬校验 + 推送软门禁（T3.5）。
 *
 * 全是纯函数：输入是仓库快照里的变更列表和上一次构建记录，输出是结论，
 * 不碰磁盘也不碰 JGit，方便在 JVM 单测里把每条红线都过一遍。
 *
 * 硬校验的定位是「第二道防线」——`.gitignore` 已经挡住 `private-src/`、`dist/`、`node_modules/`，
 * 这里防的是「.gitignore 被改坏 / 文件被 `git add -f` 强加进来」这种真会泄密的情况。
 */
object CommitGate {

    private const val PRIVATE_SRC = "private-src/"

    private val ARTIFACT_PREFIXES = listOf("dist/", "node_modules/", ".astro/")

    private val NOISE_PREFIXES = listOf(
        "src/content/posts/.obsidian/",
        ".obsidian/",
        ".idea/"
    )

    private const val MANY_FILES = 40

    /** 提交前：有阻断项就不许提交 */
    fun commit(entries: List<ChangeEntry>): GateReport {
        val issues = ArrayList<GateIssue>()
        // 删除不算泄露：文件已经从工作区消失，提交只会把仓库里的旧内容删掉
        val living = entries.filter { it.kind != ChangeKind.DELETED }
        val paths = living.map { it.path.normalized() }

        val privateLeaks = living.filter { it.path.normalized().isPrivateSource() }
        if (privateLeaks.isNotEmpty()) {
            issues += GateIssue(
                GateLevel.BLOCK,
                "明文私密源在待提交列表里（${privateLeaks.size} 个）",
                privateLeaks.joinToString("、") { it.path } +
                    " —— 这些文件里有 password，推上去等于公开。检查 .gitignore 里的 " +
                    "`src/content/private-src/` 是否被改掉，或文件是不是被 `git add -f` 强加过。"
            )
        }

        val artifacts = paths.filter { p -> ARTIFACT_PREFIXES.any { p.startsWith(it) } }
        if (artifacts.isNotEmpty()) {
            issues += GateIssue(
                GateLevel.BLOCK,
                "构建产物 / 依赖进了待提交列表（${artifacts.size} 个）",
                artifacts.take(5).joinToString("、") +
                    (if (artifacts.size > 5) " 等" else "") +
                    " —— dist、node_modules、.astro 不该入库：它们由云端重新构建，提交上去只会把仓库撑大。"
            )
        }

        val secrets = paths.filter { it.isSecretFile() }
        if (secrets.isNotEmpty()) {
            issues += GateIssue(
                GateLevel.BLOCK,
                "密钥 / 环境变量文件（${secrets.size} 个）",
                secrets.joinToString("、") + " —— 这类文件里通常有 token，绝不能进提交。"
            )
        }

        val conflicts = entries.filter { it.kind == ChangeKind.CONFLICT }
        if (conflicts.isNotEmpty()) {
            issues += GateIssue(
                GateLevel.BLOCK,
                "有未解决的冲突（${conflicts.size} 个）",
                conflicts.joinToString("、") { it.path } +
                    " —— 冲突文件提交上去会是半成品，先在电脑上合并好再同步过来。"
            )
        }

        val noise = paths.filter { p -> NOISE_PREFIXES.any { p.startsWith(it) } }
        if (noise.size >= 2) {
            issues += GateIssue(
                GateLevel.WARN,
                "有 ${noise.size} 个编辑器状态文件",
                "例如 ${noise.first()} —— 它们只是 Obsidian / IDEA 的窗口状态，提交会让 diff 变吵，可以考虑加进 .gitignore。"
            )
        }

        if (entries.size >= MANY_FILES) {
            issues += GateIssue(
                GateLevel.WARN,
                "一次提交 ${entries.size} 个文件",
                "文件偏多，提交说明最好写清这次到底改了什么。"
            )
        }

        return GateReport(issues)
    }

    /** 推送前：不拦，只提醒（软门禁） */
    fun push(lastBuild: BuildRecord?, headTimeMillis: Long?): GateReport {
        val issues = ArrayList<GateIssue>()
        if (lastBuild == null) {
            issues += GateIssue(
                GateLevel.WARN,
                "还没在本机跑过构建",
                "推送会触发云端重新构建；本机没验过的改动，出问题就只能看线上报错了。"
            )
        } else if (!lastBuild.ok) {
            issues += GateIssue(
                GateLevel.WARN,
                "最近一次构建失败（exit ${lastBuild.exitCode}）",
                "同一份代码在云端大概率也会失败。可以先去构建页看失败行，修完再推。"
            )
        } else if (headTimeMillis != null && headTimeMillis > lastBuild.atMillis) {
            issues += GateIssue(
                GateLevel.WARN,
                "构建之后又提交了新改动",
                "上次成功构建的不是现在这个提交，线上产物可能对不上。"
            )
        }
        return GateReport(issues)
    }

    private fun String.normalized(): String =
        removePrefix("./").removePrefix("/").replace('\\', '/')

    private fun String.isPrivateSource(): Boolean =
        startsWith(PRIVATE_SRC) || contains("/$PRIVATE_SRC")

    private fun String.isSecretFile(): Boolean {
        val name = substringAfterLast('/')
        if (name.startsWith(".env") && name != ".env.example") return true
        return name.endsWith(".keystore") || name.endsWith(".jks") || name == "id_rsa"
    }
}