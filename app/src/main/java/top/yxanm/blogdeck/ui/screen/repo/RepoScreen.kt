package top.yxanm.blogdeck.ui.screen.repo

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.yxanm.blogdeck.data.prefs.AppConfig
import top.yxanm.blogdeck.data.backup.BackupStore
import top.yxanm.blogdeck.data.site.SiteLinks
import top.yxanm.blogdeck.data.termux.TermuxState
import top.yxanm.blogdeck.git.ChangeEntry
import top.yxanm.blogdeck.git.ChangeKind
import top.yxanm.blogdeck.git.CommitGate
import top.yxanm.blogdeck.git.GateIssue
import top.yxanm.blogdeck.git.GateReport
import top.yxanm.blogdeck.git.GitRepo
import top.yxanm.blogdeck.ui.components.DeckCard
import top.yxanm.blogdeck.ui.components.DeckDivider
import top.yxanm.blogdeck.ui.components.DeckInputDialog
import top.yxanm.blogdeck.ui.components.DeckRow
import top.yxanm.blogdeck.ui.components.DeckTopBar
import top.yxanm.blogdeck.ui.components.DialogField
import top.yxanm.blogdeck.ui.components.PillButton
import top.yxanm.blogdeck.ui.components.SectionHeader
import top.yxanm.blogdeck.ui.theme.DeckTheme
import top.yxanm.blogdeck.ui.theme.Dimens
import top.yxanm.blogdeck.ui.util.rememberRepoSnapshot
import top.yxanm.blogdeck.ui.util.rememberTermuxStatus
import java.io.File

@Composable
fun RepoScreen(onOpenBuild: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val termux = rememberTermuxStatus()
    val repo = rememberRepoSnapshot()

    val termuxLabel = when (termux.state) {
        TermuxState.READY -> "已就绪"
        TermuxState.NOT_INSTALLED -> "未安装"
        TermuxState.NO_RUN_PERMISSION -> "缺调用权限"
        TermuxState.NO_STORAGE_ACCESS -> "缺文件访问"
    }

    fun openCloudflarePanel() {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(SiteLinks.CLOUDFLARE_PANEL))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    val remote = remember { AppConfig.remote(context) }
    val branch = remember { AppConfig.branch(context) }
    var gitUser by remember { mutableStateOf(AppConfig.gitUser(context)) }
    var hasToken by remember { mutableStateOf(AppConfig.hasToken(context)) }

    var busy by remember { mutableStateOf<String?>(null) }
    var outcome by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var showCommitDialog by remember { mutableStateOf(false) }
    var showCloneDialog by remember { mutableStateOf(false) }
    var showAllChanges by remember { mutableStateOf(false) }

    // T3.4 面板状态
    var diffTarget by remember { mutableStateOf<ChangeEntry?>(null) }
    var diffText by remember { mutableStateOf<String?>(null) }
    var showBranches by remember { mutableStateOf(false) }
    var branches by remember { mutableStateOf<List<String>>(emptyList()) }
    var branchesLoading by remember { mutableStateOf(false) }
    var pendingCheckout by remember { mutableStateOf<String?>(null) }
    var confirmPull by remember { mutableStateOf(false) }

    // T3.5 门禁状态
    var commitBlocked by remember { mutableStateOf<GateReport?>(null) }
    var pushWarned by remember { mutableStateOf<GateReport?>(null) }
    var commitWarns by remember { mutableStateOf<List<GateIssue>>(emptyList()) }

    val snapshot = repo.snapshot
    val workTree = remember { File(AppConfig.repoPath(context)) }
    val clean = snapshot.isClean
    val commitGate = remember(snapshot.entries) { CommitGate.commit(snapshot.entries) }
    val lastBuild = remember(snapshot.entries) { AppConfig.lastBuild(context) }

    fun doCheckout(name: String) {
        pendingCheckout = null
        busy = "切换分支"
        outcome = null
        scope.launch {
            val result = GitRepo.checkout(workTree, name)
            busy = null
            outcome = result.isSuccess to
                (result.getOrNull() ?: result.exceptionOrNull()?.message.orEmpty())
            if (result.isSuccess) AppConfig.setBranch(context, name)
            repo.refresh()
        }
    }

    fun doPush(token: String) {
        busy = "备份并推送"
        outcome = null
        scope.launch {
            // 架构文档第 10 节：推送前自动打一份备份；备份失败不拦推送，只在结果里说明
            val backup = BackupStore.create(
                workTree,
                BackupStore.dirFor(workTree),
                AppConfig.backupPassword(context)
            )
            busy = "推送中"
            val result = GitRepo.push(
                workTree = workTree,
                httpsUrl = remote,
                branch = snapshot.branch ?: branch,
                user = gitUser,
                token = token
            )
            busy = null
            val note = backup.fold(
                onSuccess = { " · 已备份 ${it.zip.name}" },
                onFailure = { " · 备份失败（${it.message ?: "未知原因"}），已继续推送" }
            )
            outcome = result.isSuccess to
                (result.getOrNull() ?: result.exceptionOrNull()?.message.orEmpty()) + note
            repo.refresh()
        }
    }

    /** 点「推送」先算软门禁：要读 HEAD 时间，所以得进协程 */
    fun checkThenPush() {
        val token = AppConfig.token(context)
        if (gitUser.isBlank() || token == null) {
            outcome = false to "先到设置里填 GitHub 账号与 PAT"
            return
        }
        busy = "检查构建状态"
        scope.launch {
            val head = GitRepo.headTime(workTree)
            busy = null
            val gate = CommitGate.push(AppConfig.lastBuild(context), head)
            if (gate.warns.isEmpty()) doPush(token) else pushWarned = gate
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.screenPadding)
    ) {
        Spacer(Modifier.height(18.dp))
        DeckTopBar(
            title = "仓库",
            subtitle = when {
                busy != null -> "$busy…"
                !snapshot.isRepo -> "未找到本地仓库"
                snapshot.error != null -> "读取失败"
                else -> snapshot.branch?.let {
                    val state = when {
                        !clean -> "${snapshot.entries.size} 个待提交"
                        snapshot.ahead > 0 -> "领先远端 ${snapshot.ahead} 个提交"
                        snapshot.behind > 0 -> "落后远端 ${snapshot.behind} 个提交"
                        else -> "已同步"
                    }
                    "$it · $state"
                } ?: "已连接"
            }
        )

        Spacer(Modifier.height(14.dp))
        DeckCard(padding = 0.dp) {
            Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                DeckRow(
                    icon = Icons.Filled.Star,
                    title = "远程地址",
                    subtitle = remote.removePrefix("https://").removeSuffix(".git"),
                    trailing = if (hasToken) "HTTPS" else "缺令牌"
                )
                DeckDivider(startPadding = 43.dp)
                DeckRow(
                    icon = Icons.Filled.PlayArrow,
                    title = "Cloudflare 面板",
                    subtitle = "推送后看 Pages 部署状态",
                    trailing = "打开",
                    onClick = { openCloudflarePanel() }
                )
                DeckDivider(startPadding = 43.dp)
                DeckRow(
                    icon = Icons.Filled.Refresh,
                    title = "当前分支",
                    subtitle = snapshot.remoteUrl?.let { "原配置 $it" } ?: "本地 HEAD",
                    trailing = snapshot.branch ?: branch,
                    onClick = if (snapshot.isRepo) {
                        {
                            showBranches = true
                            branchesLoading = true
                            scope.launch {
                                val result = GitRepo.branches(workTree)
                                branches = result.getOrNull()?.second ?: emptyList()
                                branchesLoading = false
                            }
                        }
                    } else {
                        null
                    }
                )
                DeckDivider(startPadding = 43.dp)
                DeckRow(
                    icon = Icons.Filled.DateRange,
                    title = "提交历史",
                    subtitle = snapshot.lastCommit ?: "还没有提交",
                    trailing = if (snapshot.ahead > 0) "领先 ${snapshot.ahead}" else null
                )
            }
        }

        Spacer(Modifier.height(Dimens.sectionGap))
        SectionHeader(
            title = "待提交变更",
            action = if (snapshot.entries.size > 6) "全部 ${snapshot.entries.size}" else null,
            onAction = { showAllChanges = true }
        )
        Spacer(Modifier.height(8.dp))
        when {
            !snapshot.isRepo -> EmptyHint("还没克隆到这个路径：${snapshot.path}")
            snapshot.error != null -> EmptyHint(snapshot.error)
            clean -> EmptyHint("工作区干净，没有要提交的改动")
            else -> DeckCard(padding = 0.dp) {
                Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                    snapshot.entries.take(6).forEachIndexed { index, entry ->
                        if (index > 0) DeckDivider(startPadding = 43.dp)
                        ChangeRow(entry) {
                            diffText = null
                            diffTarget = entry
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(Dimens.sectionGap))
        SectionHeader(title = "仓库操作")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(
                text = if (snapshot.isRepo) "重新读取" else "克隆",
                selected = !snapshot.isRepo,
                enabled = busy == null,
                onClick = {
                    if (snapshot.isRepo) repo.refresh() else showCloneDialog = true
                }
            )
            PillButton(
                text = "拉取",
                enabled = busy == null && snapshot.isRepo && hasToken && clean,
                onClick = { confirmPull = true }
            )
            PillButton(
                text = "提交",
                enabled = busy == null && snapshot.isRepo && !clean,
                onClick = {
                    val gate = CommitGate.commit(snapshot.entries)
                    if (gate.blocked) {
                        commitBlocked = gate
                    } else {
                        commitWarns = gate.warns
                        showCommitDialog = true
                    }
                }
            )
            PillButton(
                text = "推送",
                enabled = busy == null && snapshot.isRepo && snapshot.ahead > 0 && hasToken,
                selected = snapshot.ahead > 0 && hasToken,
                onClick = { checkThenPush() }
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = when {
                !snapshot.isRepo -> "克隆目标是 ${snapshot.path}，目录非空时 JGit 会直接报错，不会覆盖。"
                !hasToken -> "拉取/推送要用 PAT：设置 → 安全 → GitHub Token。提交是纯本地的，不需要联网。"
                !clean -> "工作区有改动时拉取会先被拦下（避免半截合并）：先提交或撤销，再拉。"
                else -> "拉取只接受快进：本地与远端分叉就中止并说明，不做自动合并。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = DeckTheme.extra.textSecondary
        )

        outcome?.let { (ok, message) ->
            Spacer(Modifier.height(10.dp))
            val extra = DeckTheme.extra
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (ok) extra.successSoft else extra.dangerSoft,
                        RoundedCornerShape(Dimens.cardRadius)
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Column {
                    Text(
                        text = if (ok) "完成" else "失败",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (ok) extra.success else extra.danger
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary
                    )
                    // 推送成功后才有部署可看；提交/拉取的完成横幅不出现这颗按钮
                    if (ok && message.startsWith("已推送")) {
                        Spacer(Modifier.height(8.dp))
                        PillButton(
                            text = "打开 Cloudflare 面板",
                            onClick = { openCloudflarePanel() }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(Dimens.sectionGap))
        SectionHeader(title = "执行环境")
        Spacer(Modifier.height(8.dp))
        DeckCard(padding = 0.dp) {
            Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                DeckRow(
                    icon = Icons.Filled.Refresh,
                    title = "Termux",
                    subtitle = "npm / pnpm / astro 的执行后端",
                    trailing = termuxLabel,
                    onClick = onOpenBuild
                )
                DeckDivider(startPadding = 43.dp)
                DeckRow(
                    icon = Icons.Filled.PlayArrow,
                    title = "本地构建与日志",
                    subtitle = "档位 safe · 跳过 pagefind 与 sharp",
                    trailing = "进入",
                    onClick = onOpenBuild
                )
            }
        }

        Spacer(Modifier.height(Dimens.sectionGap))
        val extraColors = DeckTheme.extra
        DeckCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "提交门禁",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = when {
                            !snapshot.isRepo -> "还没有仓库，先克隆"
                            commitGate.blocked ->
                                "有 ${commitGate.blocks.size} 项会被拦下：${commitGate.blocks.first().title}"
                            commitGate.warns.isNotEmpty() -> "可以提交 · ${commitGate.warns.size} 条提醒"
                            else -> "没有阻断项：明文私密源、构建产物、密钥都不在待提交列表里"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            !snapshot.isRepo -> extraColors.textSecondary
                            commitGate.blocked -> extraColors.danger
                            else -> extraColors.success
                        }
                    )
                }
                PillButton(
                    text = if (commitGate.blocked) "已拦截" else "通过",
                    enabled = false,
                    selected = !commitGate.blocked && snapshot.isRepo,
                    onClick = {}
                )
            }

            if (commitGate.issues.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                commitGate.issues.take(3).forEach { issue ->
                    Text(
                        text = "· ${issue.title}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (issue.level == top.yxanm.blogdeck.git.GateLevel.BLOCK) {
                            extraColors.danger
                        } else {
                            extraColors.warning
                        }
                    )
                    Spacer(Modifier.height(3.dp))
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = when {
                    lastBuild == null -> "上次构建：本机还没跑过（推送时会提醒一次，不拦）"
                    lastBuild.ok -> "上次构建：成功 · ${clock(lastBuild.atMillis)}"
                    else -> "上次构建：失败（exit ${lastBuild.exitCode}）· ${clock(lastBuild.atMillis)}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (lastBuild != null && lastBuild.ok) extraColors.success else extraColors.textSecondary
            )
        }

        Spacer(Modifier.height(24.dp))
    }

    diffTarget?.let { entry ->
        LaunchedEffect(entry.path) {
            diffText = null
            val result = GitRepo.diff(workTree, entry.path)
            diffText = result.getOrNull()
                ?: "读取失败：${result.exceptionOrNull()?.message.orEmpty()}"
        }
        DiffSheet(
            path = entry.path,
            kind = entry.kind,
            diff = diffText,
            onDismiss = {
                diffTarget = null
                diffText = null
            }
        )
    }

    if (showCommitDialog) {
        DeckInputDialog(
            title = "提交改动",
            fields = listOf(DialogField("提交说明", "chore: 手机端更新")),
            confirmText = "提交",
            hint = buildString {
                append("会先 add -A 再 commit，${snapshot.entries.size} 个文件进同一个提交。")
                if (commitWarns.isNotEmpty()) {
                    append("\n\n提醒（不影响提交）：\n")
                    commitWarns.forEach { append("· ${it.title}\n") }
                }
            },
            onDismiss = { showCommitDialog = false },
            onConfirm = { values ->
                showCommitDialog = false
                val message = values.firstOrNull()?.trim().orEmpty().ifBlank { "chore: 手机端更新" }
                busy = "提交中"
                outcome = null
                scope.launch {
                    val result = GitRepo.commitAll(
                        workTree = workTree,
                        message = message,
                        authorName = gitUser.ifBlank { "BlogDeck" },
                        authorEmail = if (gitUser.isBlank()) {
                            "blogdeck@localhost"
                        } else {
                            "$gitUser@users.noreply.github.com"
                        }
                    )
                    busy = null
                    outcome = result.isSuccess to
                        (result.getOrNull() ?: result.exceptionOrNull()?.message.orEmpty())
                    repo.refresh()
                }
            }
        )
    }

    if (showAllChanges) {
        NoticeDialog(
            title = "待提交 ${snapshot.entries.size} 个文件",
            body = snapshot.entries.joinToString("\n") { "${it.kind.letter}  ${it.path}" },
            confirmText = "好",
            onDismiss = { showAllChanges = false }
        )
    }

    // 硬校验：拦下就不给提交
    commitBlocked?.let { gate ->
        NoticeDialog(
            title = "提交被拦下（${gate.blocks.size} 项）",
            body = gate.body() + "\n\n先把上面这些处理掉再提交——这类内容一旦推上去就收不回来了。",
            confirmText = "知道了",
            onDismiss = { commitBlocked = null },
            onConfirm = { commitBlocked = null }
        )
    }

    // 软门禁：只提醒，明确点「仍然推送」才推
    pushWarned?.let { gate ->
        NoticeDialog(
            title = "构建状态有提醒",
            body = gate.body() + "\n\n仍然推送的话，云端会重新构建一次。",
            confirmText = "仍然推送",
            onDismiss = { pushWarned = null },
            onConfirm = {
                val token = AppConfig.token(context)
                if (token == null) outcome = false to "先在设置里保存 PAT" else doPush(token)
            }
        )
    }

    if (showBranches) {
        BranchSheet(
            current = snapshot.branch,
            branches = branches,
            loading = branchesLoading,
            onDismiss = { showBranches = false },
            onPick = { name ->
                showBranches = false
                if (!clean) pendingCheckout = name else doCheckout(name)
            }
        )
    }

    pendingCheckout?.let { name ->
        NoticeDialog(
            title = "带着改动切到 $name？",
            body = "工作区还有 ${snapshot.entries.size} 个未提交改动，切换会一起带过去。" +
                "如果这些文件和 $name 冲突，Git 会拒绝切换、当前分支不变。",
            confirmText = "切换",
            onDismiss = { pendingCheckout = null },
            onConfirm = { doCheckout(name) }
        )
    }

    if (confirmPull) {
        NoticeDialog(
            title = "拉取 ${snapshot.branch ?: branch}",
            body = "先 fetch，再只接受快进合并。工作区现在是干净的；如果远端与本地分叉，会中止并说明原因，文件不会被改动。",
            confirmText = "拉取",
            onDismiss = { confirmPull = false },
            onConfirm = {
                val token = AppConfig.token(context)
                if (token == null) {
                    outcome = false to "先在设置里保存 PAT"
                    return@NoticeDialog
                }
                busy = "拉取中"
                outcome = null
                scope.launch {
                    val result = GitRepo.pull(
                        workTree = workTree,
                        httpsUrl = remote,
                        branch = snapshot.branch ?: branch,
                        user = gitUser,
                        token = token
                    )
                    busy = null
                    outcome = result.isSuccess to
                        (result.getOrNull() ?: result.exceptionOrNull()?.message.orEmpty())
                    repo.refresh()
                }
            }
        )
    }

    if (showCloneDialog) {
        DeckInputDialog(
            title = "克隆仓库",
            fields = listOf(
                DialogField("HTTPS 地址", remote),
                DialogField("分支", branch),
                DialogField("目标目录", snapshot.path)
            ),
            confirmText = "开始克隆",
            hint = "目标目录必须为空或不存在。公开仓库可以不填令牌；私有仓库请先在设置里保存 PAT。",
            onDismiss = { showCloneDialog = false },
            onConfirm = { values ->
                showCloneDialog = false
                val url = values.getOrNull(0)?.trim().orEmpty()
                val targetBranch = values.getOrNull(1)?.trim().orEmpty().ifBlank { branch }
                val targetPath = values.getOrNull(2)?.trim().orEmpty().ifBlank { snapshot.path }
                AppConfig.setRemote(context, url)
                AppConfig.setBranch(context, targetBranch)
                AppConfig.setRepoPath(context, targetPath)
                busy = "克隆中"
                outcome = null
                scope.launch {
                    val result = GitRepo.clone(
                        httpsUrl = url,
                        target = File(targetPath),
                        branch = targetBranch,
                        user = gitUser,
                        token = AppConfig.token(context).orEmpty()
                    )
                    busy = null
                    outcome = result.isSuccess to
                        (result.getOrNull() ?: result.exceptionOrNull()?.message.orEmpty())
                    repo.refresh()
                }
            }
        )
    }
}

@Composable
private fun EmptyHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = DeckTheme.extra.textSecondary)
}

private fun clock(millis: Long): String {
    if (millis <= 0L) return "时间未知"
    val fmt = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
    return fmt.format(java.util.Date(millis))
}

@Composable
private fun ChangeRow(entry: ChangeEntry, onClick: () -> Unit) {
    val extra = DeckTheme.extra
    val tint = when (entry.kind) {
        ChangeKind.ADDED, ChangeKind.UNTRACKED -> extra.success
        ChangeKind.DELETED -> extra.danger
        ChangeKind.CONFLICT -> extra.warning
        ChangeKind.MODIFIED -> MaterialTheme.colorScheme.primary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = Dimens.listRowHeight)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = entry.kind.letter,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
            color = tint,
            modifier = Modifier.padding(end = 12.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.path,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = entry.kind.label,
                style = MaterialTheme.typography.bodySmall,
                color = extra.textSecondary
            )
        }
        PillButton(text = "diff", onClick = onClick)
    }
}