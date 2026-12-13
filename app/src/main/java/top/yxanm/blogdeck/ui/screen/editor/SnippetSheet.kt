package top.yxanm.blogdeck.ui.screen.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.yxanm.blogdeck.data.snippet.SnippetCategory
import top.yxanm.blogdeck.data.snippet.SnippetItem
import top.yxanm.blogdeck.data.snippet.SnippetStore
import top.yxanm.blogdeck.ui.components.DeckCard
import top.yxanm.blogdeck.ui.components.DeckDivider
import top.yxanm.blogdeck.ui.components.DeckRow
import top.yxanm.blogdeck.ui.components.PillButton
import top.yxanm.blogdeck.ui.theme.DeckTheme
import top.yxanm.blogdeck.ui.theme.Dimens

/**
 * 片段面板（T4.4）：App 内置的只读片段清单，点一行插到光标处。
 *
 * 清单在 `assets/snippets.json` 里，随 APK 走：不进博客仓库、不联网、也不能在 App 里改。
 * 收哪些类型是扫真源文章统计出来的（docs/spikes/05 第 3u 节），没收的类型就不出现在这儿。
 */
@Composable
fun SnippetSheet(
    onDismiss: () -> Unit,
    onInserted: (SnippetItem) -> Unit
) {
    val context = LocalContext.current
    val extra = DeckTheme.extra
    val scheme = MaterialTheme.colorScheme

    var categories by remember { mutableStateOf<List<SnippetCategory>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var picked by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        categories = SnippetStore.load(context)
        picked = categories.firstOrNull()?.id
        loading = false
    }

    val current = categories.firstOrNull { it.id == picked } ?: categories.firstOrNull()
    val total = categories.sumOf { it.items.size }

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
                Text("插入片段", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(
                    when {
                        loading -> "正在读清单…"
                        total == 0 -> "清单是空的"
                        else -> "${categories.size} 类 · $total 条 · 只读"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )

                if (!loading && total == 0) {
                    Spacer(Modifier.height(12.dp))
                    DeckCard {
                        Text(
                            "没读到 assets/snippets.json：重装 APK 或检查安装包，清单是随包发的。",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.error
                        )
                    }
                }

                if (current != null) {
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        categories.forEach { category ->
                            PillButton(
                                text = category.title,
                                selected = category.id == current.id,
                                onClick = { picked = category.id }
                            )
                        }
                    }

                    if (current.note.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            current.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    DeckCard(padding = 0.dp) {
                        Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                            current.items.forEachIndexed { index, item ->
                                if (index > 0) DeckDivider(startPadding = 43.dp)
                                DeckRow(
                                    icon = Icons.Filled.Add,
                                    title = item.title,
                                    subtitle = item.hint.ifEmpty { firstLine(item.body) },
                                    trailing = "插入",
                                    onClick = { onInserted(item) }
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(text = "关闭", onClick = onDismiss)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "点一行就插到光标处：块级片段前后自动补空行，行内片段原地插。清单随 APK 走，只收真源文章里用到的类型。",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )
            }
        }
    }
}

private fun firstLine(body: String): String = body.lineSequence().firstOrNull()?.take(40) ?: ""
