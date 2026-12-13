package top.yxanm.blogdeck.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import top.yxanm.blogdeck.data.prefs.AppConfig
import top.yxanm.blogdeck.data.security.AppLock
import top.yxanm.blogdeck.data.security.AppLockSession
import top.yxanm.blogdeck.data.security.DeviceLock
import top.yxanm.blogdeck.ui.components.DeckBackdrop
import top.yxanm.blogdeck.ui.screen.about.AboutScreen
import top.yxanm.blogdeck.ui.screen.build.BuildScreen
import top.yxanm.blogdeck.ui.screen.editor.EditorScreen
import top.yxanm.blogdeck.ui.screen.home.HomeScreen
import top.yxanm.blogdeck.ui.screen.posts.PostsScreen
import top.yxanm.blogdeck.ui.screen.repo.RepoScreen
import top.yxanm.blogdeck.ui.screen.settings.SettingsScreen
import top.yxanm.blogdeck.ui.screen.wizard.NewPostScreen
import top.yxanm.blogdeck.ui.theme.DeckTheme
import top.yxanm.blogdeck.ui.util.findActivity

@Composable
fun DeckApp() {
    val context = LocalContext.current
    var dest by rememberSaveable { mutableStateOf(Dest.HOME) }
    var lastTab by rememberSaveable { mutableStateOf(Dest.HOME) }
    var editingPath by rememberSaveable { mutableStateOf("") }
    // 从哪进的编辑器（面板/列表/构建失败卡）：关闭时退回那一页，而不是笼统回「上个页签」
    var editOrigin by rememberSaveable { mutableStateOf(Dest.POSTS) }
    // 编辑器保存后要让列表/面板重新扫描，用一个自增的版本号戳一下
    var dataVersion by rememberSaveable { mutableStateOf(0) }
    // 关于页点「保存并构建」后，让构建页进来自动跑一次，不用再点一次按钮
    var buildAutoStart by rememberSaveable { mutableStateOf(false) }

    // ---- 应用锁：开关与宽限都从 prefs 读，状态留在内存（旋转不重锁、冷启动重锁） ----
    var lockEnabled by remember { mutableStateOf(AppConfig.appLockEnabled(context)) }
    var lockGrace by remember { mutableStateOf(AppConfig.appLockGrace(context)) }
    var clock by remember { mutableStateOf(System.currentTimeMillis()) }
    var lockNotice by remember { mutableStateOf<String?>(null) }
    var unlockBusy by remember { mutableStateOf(false) }
    val activity = context.findActivity()

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> AppLockSession.markLeft()
                Lifecycle.Event.ON_START -> {
                    // 从系统解锁页或设置页回来都要重算一次：宽限可能改过，可能已经超时
                    clock = System.currentTimeMillis()
                    lockEnabled = AppConfig.appLockEnabled(context)
                    lockGrace = AppConfig.appLockGrace(context)
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // 页签/覆盖页一切换就重读，开关刚改完不用重启也能生效
    LaunchedEffect(dest) {
        lockEnabled = AppConfig.appLockEnabled(context)
        lockGrace = AppConfig.appLockGrace(context)
        clock = System.currentTimeMillis()
    }

    val locked = AppLock.isLocked(
        enabled = lockEnabled,
        lastUnlockAt = AppLockSession.lastUnlockAt,
        leftAt = AppLockSession.leftAt,
        now = clock,
        graceMillis = lockGrace
    )

    // 切页签时记住它，覆盖页关闭后回到离开的那个页签
    fun go(target: Dest) {
        if (target.isTab) lastTab = target
        dest = target
    }

    BackHandler(enabled = !dest.isTab) { dest = lastTab }

    DeckBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                if (dest.isTab) {
                    DeckBottomBar(
                        current = dest,
                        onSelect = { go(it) },
                        onNewPost = { go(Dest.NEW_POST) }
                    )
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                when (dest) {
                    Dest.HOME -> HomeScreen(
                        onNewPost = { go(Dest.NEW_POST) },
                        onOpenBuild = { go(Dest.BUILD) },
                        onOpenRepo = { go(Dest.REPO) },
                        onOpenPosts = { go(Dest.POSTS) },
                        onOpenSettings = { go(Dest.SETTINGS) },
                        onOpenPost = { path ->
                            editingPath = path
                            editOrigin = Dest.HOME
                            go(Dest.EDITOR)
                        },
                        refreshKey = dataVersion
                    )

                    Dest.POSTS -> PostsScreen(
                        onNewPost = { go(Dest.NEW_POST) },
                        onOpenPost = { path ->
                            editingPath = path
                            editOrigin = Dest.POSTS
                            go(Dest.EDITOR)
                        },
                        refreshKey = dataVersion
                    )
                    Dest.REPO -> RepoScreen(onOpenBuild = { go(Dest.BUILD) })
                    Dest.SETTINGS -> SettingsScreen(
                        // 设置页点「现在锁定」：立刻盖锁屏，用来当场验证锁有没有生效
                        onLockNow = {
                            // 开关是设置页直接写 prefs 的，这里必须重读，否则 locked 仍按旧值算
                            lockEnabled = AppConfig.appLockEnabled(context)
                            lockGrace = AppConfig.appLockGrace(context)
                            AppLockSession.forceLock()
                            clock = System.currentTimeMillis()
                        },
                        onOpenAbout = { go(Dest.ABOUT) }
                    )
                    Dest.ABOUT -> AboutScreen(
                        onClose = { go(Dest.SETTINGS) },
                        onSaved = { dataVersion++ },
                        onBuildRequested = {
                            buildAutoStart = true
                            go(Dest.BUILD)
                        }
                    )
                    Dest.NEW_POST -> NewPostScreen(
                        onClose = { go(lastTab) },
                        onCreated = { path ->
                            // 新建完直接进编辑器；dataVersion 让返回列表时重新扫描
                            editingPath = path
                            editOrigin = Dest.POSTS
                            dataVersion++
                            go(Dest.EDITOR)
                        }
                    )
                    Dest.BUILD -> BuildScreen(
                        onClose = {
                            buildAutoStart = false
                            go(lastTab)
                        },
                        // 构建失败卡里点「打开这个文件」：直接进编辑器改
                        onOpenSource = { path ->
                            editingPath = path
                            editOrigin = Dest.BUILD
                            dataVersion++
                            go(Dest.EDITOR)
                        },
                        autoStart = buildAutoStart,
                        onAutoStartConsumed = { buildAutoStart = false }
                    )
                    Dest.EDITOR -> EditorScreen(
                        relPath = editingPath,
                        onClose = { go(editOrigin) },
                        onSaved = { dataVersion++ }
                    )
                }
            }
        }

        // 锁屏盖在整个 Scaffold 之上：页签、FAB、页面内容全部看不见也点不到
        if (locked) {
            AppLockScreen(
                reason = AppLock.reason(
                    enabled = lockEnabled,
                    lastUnlockAt = AppLockSession.lastUnlockAt,
                    leftAt = AppLockSession.leftAt,
                    now = clock,
                    graceMillis = lockGrace
                ),
                notice = lockNotice,
                busy = unlockBusy,
                onUnlock = {
                    if (activity == null) {
                        lockNotice = "拿不到当前界面，无法调起系统解锁"
                    } else {
                        unlockBusy = true
                        lockNotice = null
                        DeviceLock.request(activity) { result ->
                            unlockBusy = false
                            when (result) {
                                is DeviceLock.Result.Success -> {
                                    AppLockSession.markUnlocked()
                                    clock = System.currentTimeMillis()
                                }
                                is DeviceLock.Result.Cancelled ->
                                    lockNotice = "没有通过验证，仍然锁定"
                                is DeviceLock.Result.Unavailable ->
                                    lockNotice = result.reason
                            }
                        }
                    }
                }
            )
        }
    }
}

/** 全屏锁屏页：不显示任何仓库/文章内容，只留一个解锁入口 */
@Composable
private fun AppLockScreen(
    reason: String,
    notice: String?,
    busy: Boolean,
    onUnlock: () -> Unit
) {
    val extra = DeckTheme.extra
    val colorScheme = MaterialTheme.colorScheme
    Surface(modifier = Modifier.fillMaxSize(), color = colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(extra.accentSoft, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = "BlogDeck 已锁定",
                style = MaterialTheme.typography.headlineSmall,
                color = colorScheme.onSurface
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = reason.ifBlank { "应用锁已开启" },
                style = MaterialTheme.typography.bodyMedium,
                color = extra.textSecondary
            )
            Spacer(Modifier.height(24.dp))
            Surface(
                onClick = { if (!busy) onUnlock() },
                shape = RoundedCornerShape(14.dp),
                color = colorScheme.primary
            ) {
                Text(
                    text = if (busy) "等待系统验证…" else "解锁",
                    style = MaterialTheme.typography.titleMedium,
                    color = colorScheme.onPrimary,
                    modifier = Modifier.padding(horizontal = 44.dp, vertical = 14.dp)
                )
            }
            notice?.let {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.danger
                )
            }
        }
    }
}

/**
 * 底部导航：四个页签 + 中间凸起的圆形新建按钮。
 * 中间留空一格给 FAB，视觉上等价于把「＋」做成第五个槽位。
 */
@Composable
private fun DeckBottomBar(
    current: Dest,
    onSelect: (Dest) -> Unit,
    onNewPost: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Box(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
        Surface(color = scheme.surface, shadowElevation = 10.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TabItem(Dest.HOME, current, onSelect, Modifier.weight(1f))
                TabItem(Dest.POSTS, current, onSelect, Modifier.weight(1f))
                Spacer(Modifier.width(68.dp))
                TabItem(Dest.REPO, current, onSelect, Modifier.weight(1f))
                TabItem(Dest.SETTINGS, current, onSelect, Modifier.weight(1f))
            }
        }

        FloatingActionButton(
            onClick = onNewPost,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-20).dp)
                .size(56.dp),
            shape = CircleShape,
            containerColor = scheme.primary,
            contentColor = scheme.onPrimary,
            elevation = FloatingActionButtonDefaults.elevation(
                defaultElevation = 6.dp,
                pressedElevation = 10.dp
            )
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = "新建文章",
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun TabItem(
    dest: Dest,
    current: Dest,
    onSelect: (Dest) -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = dest == current
    val tint = if (selected) MaterialTheme.colorScheme.primary else DeckTheme.extra.textSecondary
    TabContent(
        modifier = modifier.clickable { onSelect(dest) },
        icon = dest.icon,
        label = dest.label.orEmpty(),
        tint = tint,
        bold = selected
    )
}

@Composable
private fun TabContent(
    modifier: Modifier,
    icon: ImageVector?,
    label: String,
    tint: Color,
    bold: Boolean
) {
    Column(
        modifier = modifier.padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Medium,
            color = tint
        )
    }
}


