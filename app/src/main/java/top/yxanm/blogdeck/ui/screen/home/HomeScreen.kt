package top.yxanm.blogdeck.ui.screen.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import top.yxanm.blogdeck.data.post.PostItem
import top.yxanm.blogdeck.data.prefs.AppConfig
import top.yxanm.blogdeck.ui.components.DeckCard
import top.yxanm.blogdeck.ui.components.DeckDivider
import top.yxanm.blogdeck.ui.components.DeckTopBar
import top.yxanm.blogdeck.ui.components.EmptyState
import top.yxanm.blogdeck.ui.components.PillButton
import top.yxanm.blogdeck.ui.components.SectionHeader
import top.yxanm.blogdeck.ui.components.StatChip
import top.yxanm.blogdeck.ui.theme.DeckTheme
import top.yxanm.blogdeck.ui.theme.Dimens
import top.yxanm.blogdeck.ui.util.rememberPostScan
import top.yxanm.blogdeck.ui.util.rememberRepoSnapshot

@Composable
fun HomeScreen(
    onNewPost: () -> Unit,
    onOpenBuild: () -> Unit,
    onOpenRepo: () -> Unit,
    onOpenPosts: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPost: (String) -> Unit,
    refreshKey: Any = Unit
) {
    val posts = rememberPostScan(refreshKey)
    val repo = rememberRepoSnapshot()
    val scan = posts.scan
    val snapshot = repo.snapshot
    val extra = DeckTheme.extra

    // 档位与上次构建：面板只负责展示，切换入口在设置页与构建页
    val context = LocalContext.current
    val tier = AppConfig.buildTier(context)
    val lastBuild = AppConfig.lastBuild(context)
    val buildLine = buildString {
        append("档位 ").append(tier)
        when {
            lastBuild == null -> append(" · 尚未构建")
            lastBuild.exitCode == 0 -> append(" · 上次成功 · ").append(stampOf(lastBuild.atMillis))
            else -> append(" · 上次失败（退出码 ").append(lastBuild.exitCode).append("）· ")
                .append(stampOf(lastBuild.atMillis))
        }
    }

    val subtitle = when {
        !snapshot.isRepo -> "未连接仓库 · 先去仓库页配置"
        else -> buildString {
            append(snapshot.branch ?: "已连接")
            when {
                snapshot.changes.isNotEmpty() -> append(" · ${snapshot.changes.size} 个待提交")
                snapshot.ahead > 0 -> append(" · 领先远端 ${snapshot.ahead}")
                else -> append(" · 已同步")
            }
            if (scan.hasPostsDir) append(" · ${scan.published.size} 篇已发布")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.screenPadding)
    ) {
        Spacer(Modifier.height(18.dp))
        DeckTopBar(title = "BlogDeck", subtitle = subtitle)

        Spacer(Modifier.height(16.dp))
        DeckCard(padding = 0.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatChip(Icons.Filled.List, scan.published.size.toString(), "文章")
                StatChip(Icons.Filled.Edit, scan.drafts.size.toString(), "草稿")
                StatChip(Icons.Filled.Lock, scan.encrypted.size.toString(), "加密")
                StatChip(
                    Icons.Filled.Warning,
                    if (snapshot.isRepo) snapshot.changes.size.toString() else "—",
                    "待提交"
                )
            }
        }

        Spacer(Modifier.height(Dimens.sectionGap))
        DeckCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "构建状态",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = buildLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary
                    )
                }
                PillButton(text = "开始构建", selected = true, onClick = onOpenBuild)
            }
            Spacer(Modifier.height(10.dp))
            DeckDivider()
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (tier == AppConfig.TIER_NATIVE) {
                    "native 档会在本机跑 sharp 与 pagefind，产物更接近线上但更慢，且未在真机验证。"
                } else {
                    "safe 档会跳过 pagefind 与 sharp，图片原图直出；搜索索引由 Cloudflare CI 生成。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = extra.textSecondary
            )
        }

        Spacer(Modifier.height(Dimens.sectionGap))
        DeploymentCard(refreshKey = refreshKey, onOpenSettings = onOpenSettings)

        Spacer(Modifier.height(Dimens.sectionGap))
        SectionHeader(title = "快捷动作")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(text = "新建文章", onClick = onNewPost)
            PillButton(text = "本地构建", onClick = onOpenBuild)
            PillButton(
                text = "推送",
                enabled = snapshot.isRepo && snapshot.ahead > 0,
                onClick = onOpenRepo
            )
        }

        Spacer(Modifier.height(Dimens.sectionGap))
        SectionHeader(title = "最近编辑", action = "全部", onAction = onOpenPosts)
        Spacer(Modifier.height(8.dp))
        DeckCard(padding = 0.dp) {
            val recent = scan.posts.sortedByDescending { it.lastModified }.take(3)
            if (recent.isEmpty()) {
                EmptyState(
                    icon = Icons.Filled.PlayArrow,
                    title = "还没有文章",
                    description = "克隆仓库后，这里会显示最近修改的几篇"
                )
            } else {
                Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                    recent.forEachIndexed { index, post ->
                        RecentRow(post, onClick = { onOpenPost(post.relPath) })
                        if (index != recent.lastIndex) DeckDivider(startPadding = 40.dp)
                    }
                }
            }
        }

        Spacer(Modifier.height(Dimens.sectionGap))
        DeckCard(onClick = onOpenRepo) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (snapshot.isRepo) "仓库已连接" else "仓库未连接",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = if (snapshot.isRepo) {
                            "${snapshot.remoteUrl?.removePrefix("https://")?.removePrefix("git@")?.removeSuffix(".git") ?: "本地仓库"} · ${snapshot.branch ?: "—"}"
                        } else {
                            "去仓库页填本地目录、远程地址与 PAT"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                PillButton(text = if (snapshot.isRepo) "查看" else "去配置", onClick = onOpenRepo)
            }
        }

        Spacer(Modifier.height(24.dp))
        Text(
            text = "M1 技术验证完成 · S1 / S2 / S3 已通",
            style = MaterialTheme.typography.labelSmall,
            color = extra.textSecondary,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun RecentRow(post: PostItem, onClick: () -> Unit) {
    val extra = DeckTheme.extra
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = iconOf(post),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(20.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = post.title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = post.published ?: post.relPath,
                style = MaterialTheme.typography.labelSmall,
                color = extra.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (post.draft) {
            Text(
                text = "草稿",
                style = MaterialTheme.typography.labelSmall,
                color = extra.textSecondary
            )
        }
    }
}

private fun iconOf(post: PostItem): ImageVector = when {
    post.encrypted -> Icons.Filled.Lock
    post.draft -> Icons.Filled.Edit
    else -> Icons.Filled.Send
}

private fun stampOf(millis: Long): String {
    if (millis <= 0L) return "时间未知"
    val fmt = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
    return fmt.format(java.util.Date(millis))
}