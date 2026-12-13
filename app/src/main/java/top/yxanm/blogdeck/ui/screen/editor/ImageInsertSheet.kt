package top.yxanm.blogdeck.ui.screen.editor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import top.yxanm.blogdeck.data.post.ImageImport
import top.yxanm.blogdeck.data.post.ImagePlacement
import top.yxanm.blogdeck.data.post.PostImages
import top.yxanm.blogdeck.data.prefs.AppConfig
import top.yxanm.blogdeck.ui.components.DeckCard
import top.yxanm.blogdeck.ui.components.DeckDivider
import top.yxanm.blogdeck.ui.components.DeckRow
import top.yxanm.blogdeck.ui.components.PillButton
import top.yxanm.blogdeck.ui.theme.DeckTheme
import top.yxanm.blogdeck.ui.theme.Dimens
import java.io.File

/**
 * 插图面板（T3.2）：选落位 → 从相册选图 → 复制进仓库 → 把 `![](路径)` 插到光标处。
 *
 * 加密文章（正文在 `private-src/`）只允许落 `public/images/`：构建时只产出 `posts/` 下的密文，
 * 图片跟明文放同目录会被漏掉（架构文档 D8）。
 */
@Composable
fun ImageInsertSheet(
    relPath: String,
    /** 正文里是否有光标；false 时插入点退到正文末尾，按钮文案也跟着变 */
    atCaret: Boolean = true,
    onDismiss: () -> Unit,
    onInserted: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extra = DeckTheme.extra
    val scheme = MaterialTheme.colorScheme
    val root = remember { File(AppConfig.repoPath(context)) }
    val allowed = remember(relPath) { PostImages.allowedPlacements(relPath) }
    val isPrivate = remember(relPath) { PostImages.isPrivateSource(relPath) }

    var placement by remember { mutableStateOf(allowed.first()) }
    var imported by remember { mutableStateOf<ImageImport?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var inserted by remember { mutableStateOf(false) }

    /** 拷进来了却没插进正文，就把文件删掉，别在仓库里留垃圾 */
    fun discardCopy() {
        val item = imported ?: return
        if (inserted) return
        runCatching {
            File(root, item.repoPath).takeIf { it.isFile }?.delete()
            // 顺手把空目录也收掉（public/images 一般已存在，删不掉就算了）
            File(root, item.repoPath.substringBeforeLast('/')).delete()
        }
        imported = null
    }

    fun close() {
        discardCopy()
        onDismiss()
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        discardCopy()
        failure = null
        busy = true
        scope.launch {
            PostImages.import(context, uri, root, relPath, placement)
                .onSuccess { imported = it }
                .onFailure { failure = it.message ?: "复制失败" }
            busy = false
        }
    }

    Dialog(
        onDismissRequest = { close() },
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
                Text("插入图片", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(
                    relPath,
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(14.dp))
                Text("放到哪", style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
                Spacer(Modifier.height(6.dp))
                DeckCard(padding = 0.dp) {
                    Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                        allowed.forEachIndexed { index, item ->
                            if (index > 0) DeckDivider(startPadding = 43.dp)
                            DeckRow(
                                icon = iconOf(item),
                                title = item.label,
                                subtitle = item.hint,
                                trailing = if (placement == item) "已选" else null,
                                onClick = { placement = item }
                            )
                        }
                    }
                }
                if (isPrivate) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "加密文章的正文在 private-src/，构建只产出 posts/ 下的密文，图片必须落 public/images/ 才能跟着上线。",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary
                    )
                }

                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(
                        text = when {
                            busy -> "复制中…"
                            imported != null -> "重新选图"
                            else -> "从相册选图"
                        },
                        selected = imported == null,
                        enabled = !busy,
                        onClick = {
                            picker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )
                    if (imported != null) {
                        PillButton(text = "换个位置", onClick = {
                            discardCopy()
                            failure = null
                        })
                    }
                }

                failure?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.error)
                }

                imported?.let { item ->
                    Spacer(Modifier.height(12.dp))
                    DeckCard {
                        Text("写入", style = MaterialTheme.typography.labelMedium, color = extra.textSecondary)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            item.repoPath,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurface
                        )
                        Spacer(Modifier.height(10.dp))
                        Text("插入的引用", style = MaterialTheme.typography.labelMedium, color = extra.textSecondary)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            item.markdown(),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = scheme.primary
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "原名 ${item.displayName} · ${kb(item.sizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary
                        )
                        if (item.renamed) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "已存成 ${item.fileName}：文件名里的中文与大写会压成小写英文（GitHub Pages 区分大小写），同名已存在时自动加序号。",
                                style = MaterialTheme.typography.bodySmall,
                                color = extra.textSecondary
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(
                        text = when {
                            inserted -> "已插入"
                            atCaret -> "插入到光标处"
                            else -> "插入到正文末尾"
                        },
                        selected = imported != null && !inserted,
                        enabled = imported != null && !inserted && !busy,
                        onClick = {
                            val item = imported ?: return@PillButton
                            inserted = true
                            onInserted(item.markdown())
                        }
                    )
                    PillButton(text = "取消", onClick = { close() })
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "图片只做复制，不压缩不改尺寸；插入后还要点「保存」才会写进文章。",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

private fun iconOf(placement: ImagePlacement): ImageVector = when (placement) {
    ImagePlacement.SameDir -> Icons.Filled.Home
    ImagePlacement.SrcAssets -> Icons.Filled.DateRange
    ImagePlacement.Public -> Icons.Filled.Add
}

private fun kb(bytes: Long): String =
    if (bytes >= 1024 * 1024) "%.1f MB".format(bytes / 1024f / 1024f) else "${bytes / 1024} KB"