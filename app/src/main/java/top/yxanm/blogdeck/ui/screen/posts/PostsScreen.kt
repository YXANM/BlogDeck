package top.yxanm.blogdeck.ui.screen.posts

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yxanm.blogdeck.data.post.PostDeleter
import top.yxanm.blogdeck.data.post.PostItem
import top.yxanm.blogdeck.data.post.PostRenamer
import top.yxanm.blogdeck.data.prefs.AppConfig
import top.yxanm.blogdeck.ui.components.DeckCard
import top.yxanm.blogdeck.ui.components.DeckConfirmDialog
import top.yxanm.blogdeck.ui.components.DeckDivider
import top.yxanm.blogdeck.ui.components.DeckInputDialog
import top.yxanm.blogdeck.ui.components.DeckTopBar
import top.yxanm.blogdeck.ui.components.DialogField
import top.yxanm.blogdeck.ui.components.EmptyState
import top.yxanm.blogdeck.ui.components.PillButton
import top.yxanm.blogdeck.ui.components.SectionHeader
import top.yxanm.blogdeck.ui.theme.DeckTheme
import top.yxanm.blogdeck.ui.theme.Dimens
import top.yxanm.blogdeck.ui.util.rememberPostScan
import java.io.File

private val filters = listOf("全部", "置顶", "草稿", "加密")

@Composable
fun PostsScreen(onNewPost: () -> Unit, onOpenPost: (String) -> Unit, refreshKey: Any = Unit) {
    var selectedFilter by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    val holder = rememberPostScan(refreshKey)
    val scan = holder.scan
    val extra = DeckTheme.extra
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    /** T4.5②：长按行先选「重命名 / 删除」，T4.2③ 加了改名入口 */
    var pendingAction by remember { mutableStateOf<PostItem?>(null) }
    var pendingRename by remember { mutableStateOf<PostItem?>(null) }
    var pendingDelete by remember { mutableStateOf<PostItem?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    val keyword = query.trim()
    val matched = scan.posts
        .filter { post ->
            when (selectedFilter) {
                1 -> post.pinned
                2 -> post.draft
                3 -> post.encrypted
                else -> true
            }
        }
        .filter { post ->
            keyword.isEmpty() ||
                post.title.contains(keyword, ignoreCase = true) ||
                post.relPath.contains(keyword, ignoreCase = true) ||
                post.tags.any { it.contains(keyword, ignoreCase = true) }
        }
        .sortedWith(compareByDescending<PostItem> { it.pinned }.thenByDescending { it.publishOrder })

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.screenPadding)
    ) {
        Spacer(Modifier.height(18.dp))
        DeckTopBar(
            title = "文章",
            subtitle = when {
                holder.loading -> "正在扫描…"
                scan.hasPostsDir -> "${scan.posts.size} 篇 · posts${if (scan.hasPrivateDir) " + private-src" else ""}"
                scan.hasRepo -> "仓库里没有 src/content/posts"
                else -> "未连接仓库"
            }
        )

        Spacer(Modifier.height(14.dp))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(Dimens.inputRadius),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(Dimens.hairline, extra.divider)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = extra.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "搜索标题、标签、路径",
                            style = MaterialTheme.typography.bodyMedium,
                            color = extra.textSecondary
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Filled.Clear,
                        contentDescription = "清空",
                        tint = extra.textSecondary,
                        modifier = Modifier
                            .size(18.dp)
                            .background(extra.divider, RoundedCornerShape(999.dp))
                            .padding(2.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            filters.forEachIndexed { index, label ->
                PillButton(
                    text = label,
                    selected = index == selectedFilter,
                    onClick = { selectedFilter = index }
                )
            }
        }

        Spacer(Modifier.height(Dimens.sectionGap))
        notice?.let { text ->
            DeckCard {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(10.dp))
        }
        when {
            holder.loading && scan.posts.isEmpty() -> DeckCard {
                EmptyState(
                    icon = Icons.Filled.List,
                    title = "正在读取文章…",
                    description = "扫描 src/content/posts 与 private-src"
                )
            }

            !scan.hasPostsDir -> DeckCard {
                EmptyState(
                    icon = Icons.Filled.List,
                    title = "还没找到文章目录",
                    description = if (scan.hasRepo) "这个仓库里没有 src/content/posts"
                    else "先去仓库页克隆或指定本地目录"
                )
            }

            matched.isEmpty() -> DeckCard {
                EmptyState(
                    icon = Icons.Filled.Search,
                    title = if (keyword.isEmpty()) "这个筛选下没有文章" else "没有匹配「$keyword」的文章",
                    description = if (keyword.isEmpty()) "换个筛选条件试试" else "试试标题、标签或路径里的关键词"
                )
            }

            else -> {
                DeckCard(padding = 0.dp) {
                    Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                        matched.forEachIndexed { index, post ->
                            PostRow(
                                post,
                                onClick = { onOpenPost(post.relPath) },
                                onLongClick = {
                                    notice = null
                                    pendingAction = post
                                }
                            )
                            if (index != matched.lastIndex) DeckDivider(startPadding = 43.dp)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "长按某一行可以重命名或删除这篇文章；改名会连带改 posts / private-src 的同名文件与旧链接。",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )
            }
        }

        if (scan.posts.count { it.missingCipher } > 0) {
            Spacer(Modifier.height(Dimens.sectionGap))
            SectionHeader(title = "只存在于 private-src")
            Spacer(Modifier.height(8.dp))
            DeckCard {
                Text(
                    text = "这些明文源还没跑过加密脚本，posts 里没有对应密文；构建一次就会补上。",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )
                Spacer(Modifier.height(6.dp))
                scan.posts.filter { it.missingCipher }.forEach { post ->
                    Text(
                        text = "· ${post.title}（${post.fileName}）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Spacer(Modifier.height(Dimens.sectionGap))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(text = "重新扫描", onClick = holder.refresh)
            PillButton(text = "新建文章", selected = true, onClick = onNewPost)
        }

        Spacer(Modifier.height(24.dp))
    }

    pendingDelete?.let { post ->
        DeckConfirmDialog(
            title = "删除这篇文章？",
            message = buildString {
                append("会删除：\n")
                PostDeleter.targetsOf(post.relPath, post.isBundle).forEach { append("· ").append(it).append('\n') }
                append("\n这是工作区改动：删完还得提交并推送，线上才会消失；dist 里的旧页面下次构建会一起清掉。")
            },
            confirmText = "删除",
            danger = true,
            onDismiss = { pendingDelete = null },
            onConfirm = {
                val target = post
                pendingDelete = null
                scope.launch {
                    val repo = File(AppConfig.repoPath(context))
                    val removed = withContext(Dispatchers.IO) {
                        PostDeleter.delete(repo, target.relPath, target.isBundle)
                    }
                    holder.refresh()
                    notice = if (removed.isEmpty()) {
                        "没删到任何文件，可能已经被外部删掉了"
                    } else {
                        "已删除 " + removed.size + " 项：" +
                            removed.joinToString("、") { it.substringAfter("src/content/") } +
                            "。记得提交并推送。"
                    }
                }
            }
        )
    }
    pendingAction?.let { post ->
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(post.title, style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    buildString {
                        append(post.relPath)
                        append("\n\n重命名会同时改 posts 与 private-src 里的同名文件；slug 变了，其它文章里指向它的站内链接也会一起改写。")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingRename = post
                    pendingAction = null
                }) { Text("重命名") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { pendingAction = null }) { Text("取消") }
                    TextButton(onClick = {
                        pendingAction = null
                        pendingDelete = post
                    }) {
                        Text("删除", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        )
    }

    pendingRename?.let { post ->
        DeckInputDialog(
            title = "重命名文章",
            fields = listOf(DialogField(label = "新名字", initial = baseNameOf(post))),
            confirmText = "改名",
            hint = "不用写 .md。名字里的空格与标点会被站点清成 slug；只改大小写时不改写链接。",
            onDismiss = { pendingRename = null },
            onConfirm = { values ->
                val target = post
                val newName = values.firstOrNull().orEmpty()
                pendingRename = null
                scope.launch {
                    val repo = File(AppConfig.repoPath(context))
                    val outcome = withContext(Dispatchers.IO) {
                        PostRenamer.rename(repo, target.relPath, target.isBundle, newName)
                    }
                    holder.refresh()
                    notice = when {
                        outcome.error != null -> "改名失败：${outcome.error}"
                        else -> buildString {
                            append("已改名：").append(baseNameOf(target)).append(" → ")
                            append(PostRenamer.normalizeName(newName))
                            if (outcome.linkCount > 0) {
                                append("；顺手改了 ").append(outcome.rewritten.size)
                                append(" 个文件里的 ").append(outcome.linkCount).append(" 条旧链接")
                            } else if (outcome.oldSlug != outcome.newSlug) {
                                append("；没有文章链到旧链接")
                            } else {
                                append("；slug 没变（").append(outcome.newSlug).append("），链接不用改")
                            }
                            append("。记得构建、提交并推送。")
                        }
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PostRow(post: PostItem, onClick: () -> Unit, onLongClick: () -> Unit = {}) {
    val extra = DeckTheme.extra
    val icon = when {
        post.encrypted -> Icons.Filled.Lock
        post.draft -> Icons.Filled.Edit
        post.pinned -> Icons.Filled.Star
        post.isBundle -> Icons.Filled.DateRange
        else -> Icons.Filled.List
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .background(extra.accentSoft, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(17.dp)
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = post.title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitleOf(post),
                style = MaterialTheme.typography.bodySmall,
                color = extra.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = badgesOf(post),
            style = MaterialTheme.typography.labelMedium,
            color = if (post.draft) extra.textSecondary else MaterialTheme.colorScheme.primary
        )
    }
}

private fun baseNameOf(post: PostItem): String =
    if (post.isBundle) post.relPath.removeSuffix("/index.md").substringAfterLast('/')
    else post.relPath.substringAfterLast('/').removeSuffix(".md")

private fun subtitleOf(post: PostItem): String {
    val parts = mutableListOf<String>()
    post.published?.let { parts.add(it) }
    post.category?.let { parts.add(it) }
    when {
        post.minutes != null -> parts.add("${post.minutes} 分钟")
        post.words != null -> parts.add("${post.words} 字")
        post.isBundle -> parts.add("目录")
    }
    if (post.hasPlainSource) parts.add("有明文源")
    if (parts.isEmpty()) parts.add(post.relPath)
    return parts.joinToString(" · ")
}

private fun badgesOf(post: PostItem): String = when {
    post.pinned && post.encrypted -> "置顶 · 加密"
    post.pinned -> "置顶"
    post.encrypted -> "加密"
    post.draft -> "草稿"
    post.missingCipher -> "待加密"
    else -> ""
}