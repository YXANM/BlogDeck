package top.yxanm.blogdeck.ui.screen.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yxanm.blogdeck.data.backup.BackupEntry
import top.yxanm.blogdeck.data.backup.BackupFile
import top.yxanm.blogdeck.data.backup.BackupStore
import top.yxanm.blogdeck.data.backup.Inspection
import top.yxanm.blogdeck.data.backup.TextDiff
import top.yxanm.blogdeck.data.build.BuildTier
import top.yxanm.blogdeck.data.cloudflare.CloudflarePages
import top.yxanm.blogdeck.data.prefs.AppConfig
import top.yxanm.blogdeck.data.security.AppLock
import top.yxanm.blogdeck.data.security.AppLockSession
import top.yxanm.blogdeck.data.security.DeviceLock
import top.yxanm.blogdeck.data.setup.SetupChecklist
import top.yxanm.blogdeck.data.setup.SetupFacts
import top.yxanm.blogdeck.data.setup.SetupStep
import top.yxanm.blogdeck.data.site.SiteAboutPage
import top.yxanm.blogdeck.data.site.SitePlayerConfig
import top.yxanm.blogdeck.data.termux.TermuxEnv
import top.yxanm.blogdeck.data.termux.TermuxState
import top.yxanm.blogdeck.ui.components.DeckCard
import top.yxanm.blogdeck.ui.components.DeckDivider
import top.yxanm.blogdeck.ui.components.DeckInputDialog
import top.yxanm.blogdeck.ui.components.DeckRow
import top.yxanm.blogdeck.ui.components.DeckTopBar
import top.yxanm.blogdeck.ui.components.DialogField
import top.yxanm.blogdeck.ui.components.SectionHeader
import top.yxanm.blogdeck.ui.screen.repo.NoticeDialog
import top.yxanm.blogdeck.ui.theme.DeckTheme
import top.yxanm.blogdeck.ui.theme.Dimens
import top.yxanm.blogdeck.ui.util.rememberTermuxStatus
import java.io.File

@Composable
fun SettingsScreen(
    onLockNow: () -> Unit = {},
    onOpenAbout: () -> Unit = {}
) {
    val context = LocalContext.current
    val termux = rememberTermuxStatus()

    var gitUser by remember { mutableStateOf(AppConfig.gitUser(context)) }
    var hasToken by remember { mutableStateOf(AppConfig.hasToken(context)) }
    var hasSecret by remember { mutableStateOf(AppConfig.hasSecretPassword(context)) }
    var cfAccount by remember { mutableStateOf(AppConfig.cloudflareAccountId(context)) }
    var cfProject by remember { mutableStateOf(AppConfig.cloudflareProjectName(context)) }
    var hasCfToken by remember { mutableStateOf(AppConfig.hasCloudflareToken(context)) }
    var cfError by remember { mutableStateOf<String?>(null) }
    var repoPath by remember { mutableStateOf(AppConfig.repoPath(context)) }
    var remoteUrl by remember { mutableStateOf(AppConfig.remote(context)) }
    var tier by remember { mutableStateOf(AppConfig.buildTier(context)) }
    var batteryOk by remember { mutableStateOf(TermuxEnv.isIgnoringBatteryOptimizations(context)) }
    var lockEnabled by remember { mutableStateOf(AppConfig.appLockEnabled(context)) }
    var lockGrace by remember { mutableStateOf(AppConfig.appLockGrace(context)) }

    var showCredDialog by remember { mutableStateOf(false) }
    var showRepoPathDialog by remember { mutableStateOf(false) }
    var showRemoteDialog by remember { mutableStateOf(false) }
    var showCfDialog by remember { mutableStateOf(false) }
    var showCfTokenDialog by remember { mutableStateOf(false) }
    var showSecretDialog by remember { mutableStateOf(false) }
    var showTierDialog by remember { mutableStateOf(false) }
    var showLockDialog by remember { mutableStateOf(false) }
    var showPlayerDialog by remember { mutableStateOf(false) }

    // T3.6 备份
    val scope = rememberCoroutineScope()
    val repoDir = remember(repoPath) { File(repoPath) }
    val playerRead = remember(repoPath) { SitePlayerConfig.read(repoDir) }
    var player by remember(repoPath) { mutableStateOf(playerRead.getOrNull()) }
    var playerError by remember(repoPath) { mutableStateOf(playerRead.exceptionOrNull()?.message) }
    var playerNotice by remember(repoPath) { mutableStateOf<String?>(null) }
    val aboutRead = remember(repoPath) { SiteAboutPage.read(repoDir) }
    val backupDir = remember(repoPath) { BackupStore.dirFor(repoDir) }
    var backups by remember { mutableStateOf(BackupStore.list(backupDir)) }
    var showBackups by remember { mutableStateOf(false) }
    var backupBusy by remember { mutableStateOf<String?>(null) }
    var backupOutcome by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var pendingRestore by remember { mutableStateOf<BackupFile?>(null) }
    var pendingPrivate by remember { mutableStateOf<BackupFile?>(null) }
    // T4.3：备份内的文件列表 / 单文件动作 / diff / 恢复前自检
    var browseBackup by remember { mutableStateOf<BackupFile?>(null) }
    var browseCheck by remember { mutableStateOf<Inspection?>(null) }
    var browseEntries by remember { mutableStateOf<List<BackupEntry>>(emptyList()) }
    var browseLoading by remember { mutableStateOf(false) }
    var entryAction by remember { mutableStateOf<Pair<BackupFile, BackupEntry>?>(null) }
    var pendingEntryRestore by remember { mutableStateOf<Pair<BackupFile, BackupEntry>?>(null) }
    var diffView by remember { mutableStateOf<Triple<BackupFile, BackupEntry, String>?>(null) }
    var restoreCheck by remember { mutableStateOf<Inspection?>(null) }
    val privateDir = remember(repoPath) { File(repoDir, "src/content/private-src") }
    val hasPrivateSource = remember(repoPath, backups) {
        privateDir.listFiles()?.any { it.isFile } == true
    }

    // 上手检查的六项事实：Termux 三项每次重组都重读（跳设置回来立刻刷新），仓库与凭证看状态变量
    val repoReady = remember(repoPath) {
        File(repoDir, ".git").exists() && File(repoDir, "src/content/posts").isDirectory
    }
    val facts = SetupFacts(
        termuxInstalled = TermuxEnv.isInstalled(context),
        runPermission = TermuxEnv.hasRunPermission(context),
        storageAccess = TermuxEnv.hasAllFilesAccess(),
        repoReady = repoReady,
        hasToken = hasToken,
        hasSecret = hasSecret
    )

    fun refreshEnvironment() {
        termux.refresh()
        batteryOk = TermuxEnv.isIgnoringBatteryOptimizations(context)
        hasToken = AppConfig.hasToken(context)
        hasSecret = AppConfig.hasSecretPassword(context)
        cfAccount = AppConfig.cloudflareAccountId(context)
        cfProject = AppConfig.cloudflareProjectName(context)
        hasCfToken = AppConfig.hasCloudflareToken(context)
        backups = BackupStore.list(backupDir)
    }

    fun fix(step: SetupStep) {
        when (step) {
            SetupStep.TERMUX -> TermuxEnv.openTermuxInstall(context)
            SetupStep.RUN_PERMISSION -> TermuxEnv.openAppDetails(context)
            SetupStep.STORAGE -> TermuxEnv.openAllFilesAccess(context)
            SetupStep.REPO -> showRepoPathDialog = true
            SetupStep.TOKEN -> showCredDialog = true
            SetupStep.SECRET -> showSecretDialog = true
        }
    }

    fun runBackup() {
        backupBusy = "备份中"
        backupOutcome = null
        scope.launch {
            val result = BackupStore.create(repoDir, backupDir, AppConfig.secretPassword(context))
            backupBusy = null
            backupOutcome = result.fold(
                onSuccess = { created ->
                    val text = buildString {
                        append("已备份 ${created.files} 个文件 → ${created.zip.name}（${kb(created.zip.length())}）")
                        append("；文本压缩 ${created.deflated} 个 / 媒体直存 ${created.stored} 个")
                        if (created.privateFile != null) {
                            append("；private-src 明文已加密成 ${created.privateFile.name}")
                        } else if (hasPrivateSource) {
                            append("；还没设加密口令，明文包没生成")
                        }
                        append("；目录里现有 ${BackupStore.list(backupDir).size} 份（保留最近 ${BackupStore.KEEP} 份）")
                    }
                    true to text
                },
                onFailure = { false to (it.message ?: "备份失败") }
            )
            backups = BackupStore.list(backupDir)
        }
    }

    fun restoreMain(item: BackupFile) {
        backupBusy = "恢复中"
        backupOutcome = null
        scope.launch {
            val result = BackupStore.restore(item.file, repoDir)
            backupBusy = null
            backupOutcome = result.fold(
                onSuccess = {
                    true to "已用 ${item.name} 解回 ${it.files} 个文件（同名文件被覆盖，其它文件没动）"
                },
                onFailure = { false to (it.message ?: "恢复失败") }
            )
        }
    }

    fun restorePrivateOf(item: BackupFile, pass: String) {
        backupBusy = "恢复明文"
        backupOutcome = null
        scope.launch {
            val result = BackupStore.restorePrivate(BackupStore.privateFileOf(item.file), repoDir, pass)
            backupBusy = null
            backupOutcome = result.fold(
                onSuccess = { true to "已解开 ${it.files} 个明文源文件到 src/content/private-src/" },
                onFailure = { false to (it.message ?: "明文包解不开") }
            )
        }
    }

    /** T4.3①：打开某个备份的文件清单，顺带跑一次自检（③） */
    fun openFiles(item: BackupFile) {
        browseBackup = item
        browseEntries = emptyList()
        browseCheck = null
        browseLoading = true
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                BackupStore.entries(item.file) to
                    BackupStore.inspect(item.file, BackupStore.privateFileOf(item.file))
            }
            browseEntries = loaded.first
            browseCheck = loaded.second
            browseLoading = false
        }
    }

    /** T4.3①：只恢复一个文件 */
    fun restoreOne(item: BackupFile, entry: BackupEntry) {
        backupBusy = "恢复文件"
        backupOutcome = null
        scope.launch {
            val result = BackupStore.restoreEntry(item.file, entry.path, repoDir)
            backupBusy = null
            backupOutcome = result.fold(
                onSuccess = { true to "已从 ${item.name} 恢复 ${entry.path}（只动了这一个文件）" },
                onFailure = { false to (it.message ?: "恢复失败") }
            )
        }
    }

    /** T4.3②：备份里的版本 vs 仓库当前文件 */
    fun openDiff(item: BackupFile, entry: BackupEntry) {
        diffView = Triple(item, entry, "正在读取…")
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                val old = BackupStore.readTextEntry(item.file, entry.path)
                val now = File(repoDir, entry.path)
                when {
                    old == null -> "（这个文件读不出来：超过 512 KB、不是文本，或者是二进制；不适合逐行对比）"
                    !now.isFile -> "（仓库里现在没有这个文件；点下面的按钮会按备份新建它）"
                    else -> TextDiff.diff(old, now.readText())
                }
            }
            val current = diffView
            if (current != null && current.first == item && current.second == entry) {
                diffView = Triple(item, entry, text)
            }
        }
    }

    /** T4.3③：整包恢复前先自检，不通过就不弹确认 */
    fun inspectThenRestore(item: BackupFile) {
        backupBusy = "自检中"
        backupOutcome = null
        scope.launch {
            val check = withContext(Dispatchers.IO) {
                BackupStore.inspect(item.file, BackupStore.privateFileOf(item.file))
            }
            backupBusy = null
            if (!check.ok) {
                backupOutcome = false to ("自检没通过，先别恢复：\n" +
                    check.problems.joinToString("\n") { "· $it" })
            } else {
                restoreCheck = check
                pendingRestore = item
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.screenPadding)
    ) {
        Spacer(Modifier.height(18.dp))
        DeckTopBar(title = "设置", subtitle = "换机后从上往下走一遍")

        Spacer(Modifier.height(16.dp))
        SectionHeader(
            title = "上手检查",
            action = "${SetupChecklist.summary(facts)} · 重检",
            onAction = { refreshEnvironment() }
        )
        Spacer(Modifier.height(8.dp))
        DeckCard(padding = 0.dp) {
            Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                SetupChecklist.evaluate(facts).forEachIndexed { index, item ->
                    if (index > 0) DeckDivider(startPadding = 43.dp)
                    DeckRow(
                        icon = stepIcon(item.step),
                        title = item.step.title,
                        subtitle = item.step.hint,
                        trailing = item.action,
                        onClick = if (item.done) null else ({ fix(item.step) })
                    )
                }
            }
        }

        Spacer(Modifier.height(Dimens.sectionGap))
        SectionHeader(title = "仓库")
        Spacer(Modifier.height(8.dp))
        DeckCard(padding = 0.dp) {
            Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                DeckRow(
                    icon = Icons.Filled.Home,
                    title = "本地目录",
                    subtitle = repoPath,
                    trailing = if (repoReady) "已就位" else "修改",
                    onClick = { showRepoPathDialog = true }
                )
                DeckDivider(startPadding = 43.dp)
                DeckRow(
                    icon = Icons.Filled.Share,
                    title = "远程仓库",
                    subtitle = remoteUrl,
                    trailing = "修改",
                    onClick = { showRemoteDialog = true }
                )
                DeckDivider(startPadding = 43.dp)
                DeckRow(
                    icon = Icons.Filled.Star,
                    title = "正文目录",
                    subtitle = "src/content/posts",
                    trailing = "只读"
                )
            }
        }

        Spacer(Modifier.height(Dimens.sectionGap))
        SectionHeader(title = "站点")
        Spacer(Modifier.height(8.dp))
        DeckCard(padding = 0.dp) {
            Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                DeckRow(
                    icon = Icons.Filled.PlayArrow,
                    title = "网易云播放器",
                    subtitle = playerSubtitle(player, playerError),
                    trailing = if (player != null) "配置" else "重试",
                    onClick = {
                        val read = SitePlayerConfig.read(repoDir)
                        player = read.getOrNull()
                        playerError = read.exceptionOrNull()?.message
                        playerNotice = null
                        if (player != null) showPlayerDialog = true
                    }
                )
                DeckDivider(startPadding = 43.dp)
                DeckRow(
                    icon = Icons.Filled.Info,
                    title = "关于页",
                    subtitle = aboutRead.fold(
                        onSuccess = { "${SiteAboutPage.REL_PATH} · ${it.length} 字符" },
                        onFailure = { "读取失败：${it.message ?: "未知原因"}" }
                    ),
                    trailing = if (aboutRead.isSuccess) "编辑" else "重试",
                    onClick = onOpenAbout
                )
            }
        }
        playerNotice?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = DeckTheme.extra.success
            )
        }
        playerError?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = DeckTheme.extra.danger
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "播放器写回仓库 ${SitePlayerConfig.REL_PATH} 的 musicPlayerConfig；关于页直接编辑 " +
                "${SiteAboutPage.REL_PATH}，保存时校验 frontmatter，构建 + 提交 + 推送后线上才会变。",
            style = MaterialTheme.typography.bodySmall,
            color = DeckTheme.extra.textSecondary
        )

        Spacer(Modifier.height(Dimens.sectionGap))
        SectionHeader(title = "部署")
        Spacer(Modifier.height(8.dp))
        DeckCard(padding = 0.dp) {
            Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                DeckRow(
                    icon = Icons.Filled.Share,
                    title = "Cloudflare Pages",
                    subtitle = if (cfAccount.isBlank() || cfProject.isBlank()) {
                        "未配置：填账号 ID 与项目名，面板才会显示部署状态"
                    } else {
                        "$cfAccount / $cfProject"
                    },
                    trailing = "配置",
                    onClick = {
                        cfError = null
                        showCfDialog = true
                    }
                )
                DeckDivider(startPadding = 43.dp)
                DeckRow(
                    icon = Icons.Filled.Lock,
                    title = "Pages API Token",
                    subtitle = when {
                        hasCfToken -> "只读 Token，只用于查询部署与构建日志"
                        AppConfig.cloudflareTokenUnreadable(context) ->
                            "密文还在但解不开（密钥已失效），重填一次即可"
                        else -> "未保存：需要 Account / Cloudflare Pages / Read"
                    },
                    trailing = when {
                        hasCfToken -> "修改"
                        AppConfig.cloudflareTokenUnreadable(context) -> "需重填"
                        else -> "未保存"
                    },
                    onClick = {
                        cfError = null
                        showCfTokenDialog = true
                    }
                )
            }
        }
        cfError?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = DeckTheme.extra.danger
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "只读接入：Token 只需 Account → Cloudflare Pages → Read；账号 ID 在控制台 Workers & Pages " +
                "概览右侧，项目名就是 Pages 项目本身。查询结果只放内存，不写日志。",
            style = MaterialTheme.typography.bodySmall,
            color = DeckTheme.extra.textSecondary
        )

        Spacer(Modifier.height(Dimens.sectionGap))
        SectionHeader(title = "执行环境")
        Spacer(Modifier.height(8.dp))
        DeckCard(padding = 0.dp) {
            Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                DeckRow(
                    icon = Icons.Filled.Refresh,
                    title = "Termux 状态",
                    subtitle = when (termux.state) {
                        TermuxState.READY -> "命令通道已打通，可以构建"
                        TermuxState.NOT_INSTALLED -> "没装 Termux：构建不可用，编辑与推送照常"
                        TermuxState.NO_RUN_PERMISSION -> "缺 RUN_COMMAND 授权，Termux 会拒绝调用"
                        TermuxState.NO_STORAGE_ACCESS -> "缺所有文件访问，读不到仓库与日志"
                    },
                    trailing = when (termux.state) {
                        TermuxState.READY -> "已就绪"
                        TermuxState.NOT_INSTALLED -> "去安装"
                        TermuxState.NO_RUN_PERMISSION -> "去授权"
                        TermuxState.NO_STORAGE_ACCESS -> "去开启"
                    },
                    onClick = {
                        when (termux.state) {
                            TermuxState.NOT_INSTALLED -> TermuxEnv.openTermuxInstall(context)
                            TermuxState.NO_RUN_PERMISSION -> TermuxEnv.openAppDetails(context)
                            TermuxState.NO_STORAGE_ACCESS -> TermuxEnv.openAllFilesAccess(context)
                            TermuxState.READY -> termux.refresh()
                        }
                    }
                )
                DeckDivider(startPadding = 43.dp)
                DeckRow(
                    icon = Icons.Filled.PlayArrow,
                    title = "构建档位",
                    subtitle = tierDesc(tier),
                    trailing = tier,
                    onClick = { showTierDialog = true }
                )
                DeckDivider(startPadding = 43.dp)
                DeckRow(
                    icon = Icons.Filled.Info,
                    title = "电池优化白名单",
                    subtitle = if (batteryOk) {
                        "已放行，长构建期间不会被省电策略掐掉"
                    } else {
                        "未放行，长构建可能被掐；OriginOS 还要在「后台高耗电」放行"
                    },
                    trailing = if (batteryOk) "已放行" else "去设置",
                    onClick = {
                        TermuxEnv.requestIgnoreBatteryOptimizations(context)
                        batteryOk = TermuxEnv.isIgnoringBatteryOptimizations(context)
                    }
                )
            }
        }

        Spacer(Modifier.height(Dimens.sectionGap))
        SectionHeader(title = "安全")
        Spacer(Modifier.height(8.dp))
        DeckCard(padding = 0.dp) {
            Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                DeckRow(
                    icon = Icons.Filled.Lock,
                    title = "GitHub Token",
                    subtitle = when {
                        hasToken && gitUser.isBlank() -> "细粒度 PAT，仅授予 contents: write"
                        hasToken -> "账号 $gitUser"
                        AppConfig.tokenUnreadable(context) -> "密文还在但解不开（密钥已失效），重填一次即可"
                        gitUser.isBlank() -> "细粒度 PAT，仅授予 contents: write"
                        else -> "账号 $gitUser"
                    },
                    trailing = when {
                        hasToken -> "已保存"
                        AppConfig.tokenUnreadable(context) -> "需重填"
                        else -> "未保存"
                    },
                    onClick = { showCredDialog = true }
                )
                DeckDivider(startPadding = 43.dp)
                DeckRow(
                    icon = Icons.Filled.Lock,
                    title = "加密口令",
                    subtitle = if (hasSecret) {
                        "私密备份明文包用它加密；本地解密预览共用这一份"
                    } else if (AppConfig.secretPasswordUnreadable(context)) {
                        "密文还在但解不开（密钥已失效），旧 .bdk 得重输原口令"
                    } else {
                        "未设置：private-src 明文包不会生成"
                    },
                    trailing = when {
                        hasSecret -> "修改"
                        AppConfig.secretPasswordUnreadable(context) -> "需重填"
                        else -> "设置"
                    },
                    onClick = {
                        pendingPrivate = null
                        showSecretDialog = true
                    }
                )
                DeckDivider(startPadding = 43.dp)
                DeckRow(
                    icon = Icons.Filled.Lock,
                    title = "应用锁",
                    subtitle = when {
                        !DeviceLock.available(context) -> DeviceLock.describe(context)
                        lockEnabled -> "冷启动与离开 ${AppLock.graceLabel(lockGrace)} 以上都要解锁 · ${DeviceLock.describe(context)}"
                        else -> "未开启 · 打开后每次冷启动都要指纹/密码"
                    },
                    trailing = if (lockEnabled) "已开启" else "设置",
                    onClick = { showLockDialog = true }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "凭证用 Android Keystore 派生的 AES-GCM 密钥加密后落盘，不写明文、不进日志；" +
                "密钥随卸载销毁，卸载后旧密文读不出来（会提示重新填写）。",
            style = MaterialTheme.typography.bodySmall,
            color = DeckTheme.extra.textSecondary
        )

        Spacer(Modifier.height(Dimens.sectionGap))
        SectionHeader(title = "备份")
        Spacer(Modifier.height(8.dp))
        DeckCard(padding = 0.dp) {
            Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                DeckRow(
                    icon = Icons.Filled.Refresh,
                    title = "立即备份",
                    subtitle = if (backupBusy != null) {
                        "$backupBusy…"
                    } else {
                        backupDir.absolutePath
                    },
                    trailing = "执行",
                    onClick = { if (backupBusy == null) runBackup() }
                )
                DeckDivider(startPadding = 43.dp)
                DeckRow(
                    icon = Icons.Filled.Info,
                    title = "最近备份",
                    subtitle = backups.firstOrNull()?.let {
                        "${backups.size} 份 · 最新 ${it.name}（${kb(it.sizeBytes)}）"
                    } ?: "还没有备份",
                    trailing = "查看",
                    onClick = {
                        backups = BackupStore.list(backupDir)
                        showBackups = true
                    }
                )
            }
        }
        backupOutcome?.let { (ok, message) ->
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = if (ok) DeckTheme.extra.success else DeckTheme.extra.danger
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "主 zip 排除 node_modules / dist / .git / .astro；文本 deflate、图片视频直存。" +
                "备份列表里点「文件」可以先自检、再挑单个文件对比或恢复（对比是备份版本 vs 仓库当前文件）。" +
                "private-src 明文用「加密口令」单独加密，备份目录保留最近 ${BackupStore.KEEP} 份（推送前也会自动备份一次）。",
            style = MaterialTheme.typography.bodySmall,
            color = DeckTheme.extra.textSecondary
        )

        Spacer(Modifier.height(Dimens.sectionGap))
        SectionHeader(title = "关于")
        Spacer(Modifier.height(8.dp))
        DeckCard(padding = 0.dp) {
            Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                DeckRow(
                    icon = Icons.Filled.Info,
                    title = "BlogDeck",
                    subtitle = "top.yxanm.blogdeck",
                    trailing = "1.0 (1)"
                )
                DeckDivider(startPadding = 43.dp)
                DeckRow(
                    icon = Icons.Filled.Info,
                    title = "开发进度",
                    subtitle = "M5 · 三期开发",
                    trailing = "T5.3"
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }

    if (showRepoPathDialog) {
        DeckInputDialog(
            title = "本地仓库目录",
            fields = listOf(DialogField("绝对路径", repoPath)),
            confirmText = "保存",
            hint = "必须落在共享存储里，且满足「所有文件访问」权限；改了之后仓库页要重新读取。",
            onDismiss = { showRepoPathDialog = false },
            onConfirm = { values ->
                val path = values.firstOrNull()?.trim().orEmpty()
                if (path.isNotEmpty()) {
                    AppConfig.setRepoPath(context, path)
                    repoPath = AppConfig.repoPath(context)
                }
                showRepoPathDialog = false
            }
        )
    }

    if (showRemoteDialog) {
        DeckInputDialog(
            title = "远程仓库",
            fields = listOf(
                DialogField("HTTPS 地址", remoteUrl),
                DialogField("分支", AppConfig.branch(context))
            ),
            confirmText = "保存",
            hint = "本地 .git 里配的是 SSH 地址，推拉时由 APP 用这里的 HTTPS 地址，不改真源配置。",
            onDismiss = { showRemoteDialog = false },
            onConfirm = { values ->
                val url = values.getOrNull(0)?.trim().orEmpty()
                val branch = values.getOrNull(1)?.trim().orEmpty()
                if (url.isNotEmpty()) {
                    AppConfig.setRemote(context, url)
                    remoteUrl = AppConfig.remote(context)
                }
                if (branch.isNotEmpty()) AppConfig.setBranch(context, branch)
                showRemoteDialog = false
            }
        )
    }

    if (showCfDialog) {
        DeckInputDialog(
            title = "Cloudflare Pages",
            fields = listOf(
                DialogField("账号 ID（32 位十六进制）", cfAccount),
                DialogField("Pages 项目名", cfProject)
            ),
            confirmText = "保存",
            hint = cfError ?: "账号 ID 可直接粘控制台 URL；项目名用小写字母、数字与连字符。",
            onDismiss = {
                showCfDialog = false
                cfError = null
            },
            onConfirm = { values ->
                val account = CloudflarePages.normalizeAccountId(values.getOrNull(0).orEmpty())
                val project = CloudflarePages.normalizeProjectName(values.getOrNull(1).orEmpty())
                when {
                    account == null -> cfError = "账号 ID 应是 32 位十六进制；可直接粘控制台 URL"
                    project == null -> cfError = "项目名只能用小写字母、数字与连字符（不能有空格）"
                    else -> {
                        AppConfig.setCloudflareAccountId(context, account)
                        AppConfig.setCloudflareProjectName(context, project)
                        cfAccount = account
                        cfProject = project
                        cfError = null
                        showCfDialog = false
                    }
                }
            }
        )
    }

    if (showCfTokenDialog) {
        DeckInputDialog(
            title = "Pages API Token",
            fields = listOf(DialogField("Token（只存密文）", "", secret = true)),
            confirmText = "保存",
            hint = "Cloudflare 控制台 → My Profile → API Tokens → Create Token；" +
                "权限只给 Account / Cloudflare Pages / Read，别给 Write。",
            onDismiss = { showCfTokenDialog = false },
            onConfirm = { values ->
                val token = values.firstOrNull()?.trim().orEmpty()
                if (token.isNotEmpty()) {
                    AppConfig.saveCloudflareToken(context, token)
                    hasCfToken = AppConfig.hasCloudflareToken(context)
                }
                showCfTokenDialog = false
            }
        )
    }

    if (showPlayerDialog) {
        player?.let { current ->
            PlayerDialog(
                current = current,
                onDismiss = { showPlayerDialog = false },
                onSave = { desired ->
                    val result = SitePlayerConfig.write(repoDir, desired)
                    val writeError = result.exceptionOrNull()?.message
                    if (writeError != null) {
                        writeError
                    } else {
                        val read = SitePlayerConfig.read(repoDir)
                        val readError = read.exceptionOrNull()?.message
                        if (readError != null) {
                            readError
                        } else {
                            player = read.getOrNull()
                            playerError = null
                            playerNotice = "已写入 ${SitePlayerConfig.REL_PATH}；构建 + 提交 + 推送后线上生效"
                            null
                        }
                    }
                }
            )
        }
    }

    if (showCredDialog) {
        DeckInputDialog(
            title = "GitHub 凭据",
            fields = listOf(
                DialogField("GitHub 用户名", gitUser),
                DialogField("PAT（只存密文）", "", secret = true)
            ),
            confirmText = "保存",
            hint = "PAT 建议用 fine-grained，只勾选该仓库的 Contents: Read and write。保存后写入 Keystore 加密的密文，明文不落盘。",
            onDismiss = { showCredDialog = false },
            onConfirm = { values ->
                val user = values.getOrNull(0)?.trim().orEmpty()
                val token = values.getOrNull(1)?.trim().orEmpty()
                if (user.isNotEmpty()) AppConfig.setGitUser(context, user)
                if (token.isNotEmpty()) AppConfig.saveToken(context, token)
                gitUser = AppConfig.gitUser(context)
                hasToken = AppConfig.hasToken(context)
                showCredDialog = false
            }
        )
    }

    if (showSecretDialog) {
        DeckInputDialog(
            title = "加密口令",
            fields = listOf(DialogField("口令（至少 6 位）", "", secret = true)),
            confirmText = "保存",
            hint = "一份口令管两件事：加密 private-src 明文包、本地解密预览。用 PBKDF2(10 万次) + AES-GCM，" +
                "口令只存 Keystore 密文，忘了就解不开明文包。",
            onDismiss = {
                showSecretDialog = false
                pendingPrivate = null
            },
            onConfirm = { values ->
                val pass = values.firstOrNull()?.trim().orEmpty()
                showSecretDialog = false
                if (pass.length >= 6) {
                    AppConfig.saveSecretPassword(context, pass)
                    hasSecret = true
                    val waiting = pendingPrivate
                    pendingPrivate = null
                    if (waiting != null) restorePrivateOf(waiting, pass)
                } else {
                    backupOutcome = false to "口令至少 6 位，没有保存"
                }
            }
        )
    }

    if (showTierDialog) {
        TierDialog(
            current = tier,
            onDismiss = { showTierDialog = false },
            onPick = {
                AppConfig.setBuildTier(context, it)
                tier = AppConfig.buildTier(context)
                showTierDialog = false
            }
        )
    }

    if (showLockDialog) {
        LockDialog(
            available = DeviceLock.available(context),
            describe = DeviceLock.describe(context),
            enabled = lockEnabled,
            grace = lockGrace,
            onToggle = { on ->
                AppConfig.setAppLockEnabled(context, on)
                lockEnabled = AppConfig.appLockEnabled(context)
                // 刚打开锁不该立刻把自己关在门外
                if (on) AppLockSession.markUnlocked()
                else AppLockSession.lastUnlockAt = 0L
            },
            onGrace = { ms ->
                AppConfig.setAppLockGrace(context, ms)
                lockGrace = AppConfig.appLockGrace(context)
            },
            onLockNow = {
                showLockDialog = false
                onLockNow()
            },
            onDismiss = { showLockDialog = false }
        )
    }

    if (showBackups) {
        BackupSheet(
            backups = backups,
            onDismiss = { showBackups = false },
            onRestore = { item ->
                showBackups = false
                inspectThenRestore(item)
            },
            onOpenFiles = { item ->
                showBackups = false
                openFiles(item)
            },
            onRestorePrivate = { item ->
                showBackups = false
                val pass = AppConfig.secretPassword(context)
                if (pass == null) {
                    pendingPrivate = item
                    showSecretDialog = true
                } else {
                    restorePrivateOf(item, pass)
                }
            }
        )
    }

    pendingRestore?.let { item ->
        NoticeDialog(
            title = "用这份备份覆盖回去？",
            body = buildString {
                restoreCheck?.let { check ->
                    append("自检通过：${check.entries} 个文件 · ${kb(check.bytes)}")
                    if (check.privateOk == true) append(" · 明文包完整")
                    append('\n')
                }
                append(item.name)
                append("\n\n会用备份内容覆盖仓库里的同名文件；备份里没有的文件不会被删除。")
                append("恢复后仓库会多出「待提交」改动，确认内容再提交。")
            },
            confirmText = "恢复",
            onDismiss = {
                pendingRestore = null
                restoreCheck = null
            },
            onConfirm = {
                pendingRestore = null
                restoreCheck = null
                if (backupBusy == null) restoreMain(item)
            }
        )
    }

    browseBackup?.let { item ->
        BackupFilesSheet(
            backup = item,
            inspection = browseCheck,
            entries = browseEntries,
            loading = browseLoading,
            onDismiss = { browseBackup = null },
            onPick = { entry -> entryAction = item to entry }
        )
    }

    entryAction?.let { (item, entry) ->
        AlertDialog(
            onDismissRequest = { entryAction = null },
            title = {
                Text(entry.path.substringAfterLast('/'), style = MaterialTheme.typography.titleMedium)
            },
            text = {
                Text(
                    "${entry.path}\n\n备份里 ${kb(entry.sizeBytes)}。对比只读；恢复会用备份覆盖仓库里的同名文件，不动别的文件。",
                    style = MaterialTheme.typography.bodySmall,
                    color = DeckTheme.extra.textSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    entryAction = null
                    openDiff(item, entry)
                }) { Text("对比") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { entryAction = null }) { Text("取消") }
                    TextButton(onClick = {
                        entryAction = null
                        pendingEntryRestore = item to entry
                    }) {
                        Text("恢复", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        )
    }

    pendingEntryRestore?.let { (item, entry) ->
        NoticeDialog(
            title = "只恢复这一个文件？",
            body = "${entry.path}\n\n会用 ${item.name} 里的版本覆盖仓库里的同名文件；" +
                "这是单文件操作，别的文件不会被改动。恢复后记得重新构建、提交并推送。",
            confirmText = "恢复此文件",
            onDismiss = { pendingEntryRestore = null },
            onConfirm = {
                pendingEntryRestore = null
                if (backupBusy == null) restoreOne(item, entry)
            }
        )
    }

    diffView?.let { (item, entry, text) ->
        BackupDiffSheet(
            backupName = item.name,
            path = entry.path,
            diff = text,
            onRestore = {
                diffView = null
                pendingEntryRestore = item to entry
            },
            onDismiss = { diffView = null }
        )
    }
}

private fun stepIcon(step: SetupStep): ImageVector = when (step) {
    SetupStep.TERMUX, SetupStep.RUN_PERMISSION -> Icons.Filled.PlayArrow
    SetupStep.STORAGE, SetupStep.REPO -> Icons.Filled.Home
    SetupStep.TOKEN, SetupStep.SECRET -> Icons.Filled.Lock
}

private fun tierDesc(tier: String): String = BuildTier.note(tier)

/**
 * 档位选择。手机上只有 safe 能跑：native 要 sharp + pagefind，两者都没有 android 二进制
 * （sharp 只发 darwin/linux/win32/wasm32，pagefind 只发 darwin/linux/windows），真机上
 * native 在 astro build 就 `Could not find Sharp.` 退出 3。所以 native / wasm 都置灰，
 * 并把原因写在副标题里，不给「点得动但必然失败」的选项。
 */
@Composable
private fun TierDialog(current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val extra = DeckTheme.extra
    val options = BuildTier.options
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("构建档位", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                options.forEach { option ->
                    val enabled = option.selectable
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = enabled) { onPick(option.id) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = option.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (enabled) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    extra.textSecondary
                                }
                            )
                            Text(
                                text = option.note,
                                style = MaterialTheme.typography.bodySmall,
                                color = extra.textSecondary
                            )
                        }
                        if (option.id == current) {
                            Text(
                                text = "当前",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                Text(
                    text = "档位会写进下一次构建的命令（BLOGDECK_TIER）。完整的 sharp + pagefind 流水线交给 Cloudflare CI，手机上只跑 safe。",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}


/**
 * 应用锁设置。设备没有锁屏密码/指纹时只读展示原因，不给「打开」的机会 ——
 * 打开了却解不开等于把自己锁在外面。
 */
@Composable
private fun LockDialog(
    available: Boolean,
    describe: String,
    enabled: Boolean,
    grace: Long,
    onToggle: (Boolean) -> Unit,
    onGrace: (Long) -> Unit,
    onLockNow: () -> Unit,
    onDismiss: () -> Unit
) {
    val extra = DeckTheme.extra
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("应用锁", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (enabled) "已开启" else "未开启",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = describe,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (available) extra.textSecondary else extra.danger
                        )
                    }
                    Switch(
                        checked = enabled,
                        enabled = available,
                        onCheckedChange = onToggle
                    )
                }
                Text(
                    text = "离开多久之后回来要重新解锁",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary,
                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                )
                AppLock.GRACE_OPTIONS.forEach { ms ->
                    val on = ms == grace
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = enabled && available) { onGrace(ms) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = AppLock.graceLabel(ms),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (enabled && available) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                extra.textSecondary
                            },
                            modifier = Modifier.weight(1f)
                        )
                        if (on) {
                            Text(
                                text = "当前",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                Text(
                    text = "解锁走系统指纹/人脸/设备密码，BlogDeck 自己不留任何口令；" +
                        "进程被系统回收后再打开也会重新要求解锁。",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        },
        confirmButton = {
            if (enabled && available) {
                TextButton(onClick = onLockNow) { Text("现在锁定") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

private fun playerSubtitle(
    player: SitePlayerConfig.PlayerConfig?,
    error: String?
): String = when {
    player != null -> buildString {
        append(if (player.enabled) "已开启" else "已关闭")
        append(" · 歌单 ")
        append(player.playlistId.ifBlank { "未填写" })
        append(" · ")
        append(if (player.autoPlay) "自动播放" else "不自动播放")
    }
    error != null -> "读取失败：$error"
    else -> "未读取"
}

/**
 * T5.2：播放器配置弹窗。
 * 写回的是仓库里的 `src/config.ts`，不写 SharedPreferences；保存成功才关窗。
 */
@Composable
private fun PlayerDialog(
    current: SitePlayerConfig.PlayerConfig,
    onDismiss: () -> Unit,
    onSave: (SitePlayerConfig.PlayerConfig) -> String?
) {
    var enabled by remember { mutableStateOf(current.enabled) }
    var playlistId by remember { mutableStateOf(current.playlistId) }
    var autoPlay by remember { mutableStateOf(current.autoPlay) }
    var error by remember { mutableStateOf<String?>(null) }
    val extra = DeckTheme.extra

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("网易云播放器", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "在侧栏显示播放器",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (enabled) "访客能看到播放器卡片" else "站点构建后不再渲染播放器",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = {
                            enabled = it
                            error = null
                        }
                    )
                }

                OutlinedTextField(
                    value = playlistId,
                    onValueChange = {
                        playlistId = it
                        error = null
                    },
                    label = { Text("网易云歌单 ID") },
                    placeholder = { Text("18528691361 或歌单链接") },
                    singleLine = true,
                    isError = error != null,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "可直接粘 https://music.163.com/#/playlist?id=…，保存时会提取 id。",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "进入页面自动播放",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "浏览器通常会拦截自动播放，默认关闭",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary
                        )
                    }
                    Switch(
                        checked = autoPlay,
                        enabled = enabled,
                        onCheckedChange = { autoPlay = it }
                    )
                }

                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.danger
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val normalized = SitePlayerConfig.normalizePlaylistId(playlistId)
                    when {
                        playlistId.isNotBlank() && normalized == null -> {
                            error = "歌单 ID 应是 5–20 位数字；可直接粘歌单链接"
                        }
                        enabled && normalized == null -> {
                            error = "显示播放器时必须填一个有效的歌单 ID"
                        }
                        else -> {
                            val desired = SitePlayerConfig.PlayerConfig(
                                enabled = enabled,
                                playlistId = normalized ?: "",
                                autoPlay = enabled && autoPlay
                            )
                            val writeError = onSave(desired)
                            if (writeError == null) onDismiss() else error = writeError
                        }
                    }
                }
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
