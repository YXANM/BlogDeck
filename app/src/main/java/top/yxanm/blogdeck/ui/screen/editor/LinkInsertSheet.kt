package top.yxanm.blogdeck.ui.screen.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.yxanm.blogdeck.data.post.PostIndex
import top.yxanm.blogdeck.data.post.PostItem
import top.yxanm.blogdeck.data.prefs.AppConfig
import top.yxanm.blogdeck.data.site.SiteConfig
import top.yxanm.blogdeck.data.site.SiteLink
import top.yxanm.blogdeck.data.site.SiteLinks
import top.yxanm.blogdeck.data.site.SitePages
import top.yxanm.blogdeck.ui.components.DeckCard
import top.yxanm.blogdeck.ui.components.DeckDivider
import top.yxanm.blogdeck.ui.components.DeckRow
import top.yxanm.blogdeck.ui.components.PillButton
import top.yxanm.blogdeck.ui.theme.DeckTheme
import top.yxanm.blogdeck.ui.theme.Dimens
import java.io.File

/** 点一行之后做什么（T4.2②）：插进正文、只复制站内路径、或复制拼上域名的完整链接 */
private enum class LinkMode(val label: String) {
    INSERT("插入"),
    COPY_PATH("复制路径"),
    COPY_URL("复制完整链接")
}

/** 面板里的一行：分组标题或一条可点的链接 */
private sealed interface LinkRow {
    data class Header(val title: String, val note: String? = null) : LinkRow

    data class Item(
        val label: String,
        val title: String,
        val path: String,
        val trailing: String? = null,
        val icon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        /** 草稿没有页面可链，给了 path 也不让点 */
        val clickable: Boolean = true
    ) : LinkRow
}

/** 超过这个行数改成 LazyColumn：几百篇时一次性组合所有行会明显卡顿（T4.2⑤） */
private const val LAZY_THRESHOLD = 12
private val LAZY_HEIGHT = 420.dp

/**
 * 站内链接助手（T3.3 / T4.2）。
 *
 * 列三组东西，全部按仓库与站点源码算出来，不手打路径：
 * - 站点页面：`src/pages` 里真有的静态页（首页 / 归档 / 关于…）
 * - 标签 / 分类：本站是归档页的查询参数（`/archive/?tag=…`），口径取自 `url-utils.ts`
 * - 文章：`/posts/<slug>/`，草稿单列并说明链过去会 404
 */
@Composable
fun LinkInsertSheet(
    relPath: String,
    onDismiss: () -> Unit,
    onInserted: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val extra = DeckTheme.extra
    val scheme = MaterialTheme.colorScheme
    val root = remember { File(AppConfig.repoPath(context)) }
    val config: SiteConfig = remember { SiteLinks.readConfig(root) }

    var posts by remember { mutableStateOf<List<PostItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(LinkMode.INSERT) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(relPath) {
        posts = PostIndex.scan(root).posts
        loading = false
    }

    val q = query.trim().lowercase()
    val allPages = remember(posts) { SitePages.of(root, config, posts) }
    val pages = remember(allPages, q) {
        if (q.isEmpty()) allPages
        else allPages.filter { it.title.lowercase().contains(q) || it.path.lowercase().contains(q) }
    }
    val hit = remember(posts, q) {
        posts.filter { post ->
            q.isEmpty() || post.title.lowercase().contains(q) ||
                post.relPath.lowercase().contains(q) ||
                post.tags.any { it.lowercase().contains(q) }
        }
    }
    val linkable = hit.filter { !it.draft }
    val drafts = hit.filter { it.draft }

    val rows = remember(pages, linkable, drafts) {
        buildRows(pages, linkable, drafts, config)
    }

    fun copy(text: String, what: String) {
        clipboard.setText(AnnotatedString(text))
        notice = "已复制$what：$text"
    }

    fun onRow(item: LinkRow.Item) {
        if (!item.clickable) return
        when (mode) {
            LinkMode.INSERT -> onInserted(SiteLinks.markdownLink(item.label, item.path))
            LinkMode.COPY_PATH -> copy(item.path, "路径")
            LinkMode.COPY_URL -> SiteLinks.absoluteUrl(config, item.path)
                ?.let { copy(it, "完整链接") }
                ?: run { notice = "astro.config.mjs 里没有配 site，拼不出完整链接" }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(Dimens.cardRadius),
            color = scheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Dimens.cardPadding, vertical = 16.dp)
            ) {
                Text("插入站内链接", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(
                    relPath,
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(12.dp))
                DeckCard {
                    Text("链接口径", style = MaterialTheme.typography.labelMedium, color = extra.textSecondary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${SiteLinks.pagePath(config, "about")} · ${SiteLinks.postPath(config, "slug")}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        color = scheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        buildString {
                            append("标签 / 分类走归档查询参数：")
                            append(SiteLinks.archiveFilterPath(config, "tag", "…"))
                            append("（与站点 url-utils.ts 一致）")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        buildString {
                            append(
                                if (config.from == null) "没读到 astro.config.mjs，按默认口径"
                                else "base / 结尾斜杠取自 astro.config.mjs"
                            )
                            append(" · 结尾斜杠")
                            append(if (config.trailingSlash) " always" else " 不强制")
                            config.site?.let { append(" · $it") }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinkMode.entries.forEach { option ->
                        PillButton(
                            text = option.label,
                            selected = mode == option,
                            onClick = {
                                mode = option
                                notice = null
                            }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = when (mode) {
                        LinkMode.INSERT -> "点一行就把 `[标题](路径)` 插到光标处"
                        LinkMode.COPY_PATH -> "点一行复制站内路径，比如 `/posts/game/`"
                        LinkMode.COPY_URL -> "点一行复制带域名的完整地址，直接粘到别处"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )
                notice?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.primary
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(extra.accentSoft, RoundedCornerShape(Dimens.inputRadius))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = extra.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                "搜索页面、标题、标签、文件名",
                                style = MaterialTheme.typography.bodyMedium,
                                color = extra.textSecondary
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                            cursorBrush = SolidColor(scheme.primary),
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

                Spacer(Modifier.height(12.dp))
                when {
                    loading -> Text(
                        "正在扫描文章…",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary
                    )

                    rows.none { it is LinkRow.Item } -> Text(
                        "没有匹配的页面或文章",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary
                    )

                    rows.size > LAZY_THRESHOLD -> LazyColumn(modifier = Modifier.height(LAZY_HEIGHT)) {
                        items(rows, key = { rowKey(it) }) { row -> LinkRowView(row, ::onRow) }
                    }

                    else -> Column {
                        rows.forEach { row -> LinkRowView(row, ::onRow) }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(text = "取消", onClick = onDismiss)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "链接里的中文和空格会按 %XX 编码，GitHub Pages 上一样能打开；草稿不产出页面，所以不可点。",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )
            }
        }
    }
}

private fun rowKey(row: LinkRow): String = when (row) {
    is LinkRow.Header -> "h:${row.title}"
    is LinkRow.Item -> "i:${row.path}:${row.title}"
}

@Composable
private fun LinkRowView(row: LinkRow, onClick: (LinkRow.Item) -> Unit) {
    when (row) {
        is LinkRow.Header -> {
            Text(
                text = row.title,
                style = MaterialTheme.typography.labelMedium,
                color = DeckTheme.extra.textSecondary,
                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
            )
            row.note?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = DeckTheme.extra.textSecondary
                )
            }
        }

        is LinkRow.Item -> {
            DeckRow(
                icon = row.icon,
                title = row.title,
                subtitle = row.path,
                trailing = row.trailing,
                onClick = if (row.clickable) ({ onClick(row) }) else null
            )
            DeckDivider()
        }
    }
}

private fun buildRows(
    pages: List<SiteLink>,
    posts: List<PostItem>,
    drafts: List<PostItem>,
    config: SiteConfig
): List<LinkRow> {
    val rows = ArrayList<LinkRow>()
    val staticPages = pages.filter { it.kind == SiteLink.Kind.PAGE }
    val tags = pages.filter { it.kind == SiteLink.Kind.TAG }
    val categories = pages.filter { it.kind == SiteLink.Kind.CATEGORY }

    if (staticPages.isNotEmpty()) {
        rows.add(LinkRow.Header("站点页面"))
        staticPages.forEach { page ->
            rows.add(LinkRow.Item(page.title, page.title, page.path, trailing = "页面"))
        }
    }
    if (tags.isNotEmpty()) {
        rows.add(LinkRow.Header("标签 · 归档筛选", "站点把标签做成 ${SiteLinks.archiveFilterPath(config, "tag", "…")}"))
        tags.forEach { tag -> rows.add(LinkRow.Item(tag.title, tag.title, tag.path, trailing = "标签")) }
    }
    if (categories.isNotEmpty()) {
        rows.add(LinkRow.Header("分类 · 归档筛选"))
        categories.forEach { category ->
            rows.add(LinkRow.Item(category.title, category.title, category.path, trailing = "分类"))
        }
    }
    if (posts.isNotEmpty()) {
        rows.add(LinkRow.Header("文章（${posts.size}）"))
        posts.forEach { post ->
            rows.add(
                LinkRow.Item(
                    label = post.title,
                    title = post.title,
                    path = SiteLinks.postPath(config, post.relPath, post.isBundle),
                    trailing = when {
                        post.encrypted -> "加密"
                        post.isBundle -> "目录"
                        else -> null
                    }
                )
            )
        }
    }
    if (drafts.isNotEmpty()) {
        rows.add(LinkRow.Header("草稿", "构建后没有这个页面，链过去会 404"))
        drafts.forEach { post ->
            rows.add(
                LinkRow.Item(
                    label = post.title,
                    title = post.title,
                    path = SiteLinks.postPath(config, post.relPath, post.isBundle),
                    trailing = "草稿",
                    clickable = false
                )
            )
        }
    }
    return rows
}
