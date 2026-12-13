package top.yxanm.blogdeck.ui.screen.repo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.yxanm.blogdeck.git.ChangeKind
import top.yxanm.blogdeck.ui.components.DeckCard
import top.yxanm.blogdeck.ui.components.DeckDivider
import top.yxanm.blogdeck.ui.components.DeckRow
import top.yxanm.blogdeck.ui.components.PillButton
import top.yxanm.blogdeck.ui.theme.DeckTheme
import top.yxanm.blogdeck.ui.theme.Dimens

/**
 * 单文件 diff（T3.4）。行数已经在数据层截过（默认 800 行），这里只负责上色：
 * `+` 绿、`-` 红、`@@` 蓝、`diff/index/---/+++` 灰，其余正常色。
 */
@Composable
fun DiffSheet(
    path: String,
    kind: ChangeKind,
    diff: String?,
    onDismiss: () -> Unit
) {
    val extra = DeckTheme.extra
    val scheme = MaterialTheme.colorScheme

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(Dimens.cardRadius),
            color = scheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding, vertical = 14.dp)) {
                Text(
                    text = path,
                    style = MaterialTheme.typography.titleSmall,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${kind.label} · 工作区 vs 上次提交",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )

                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .heightIn(max = 520.dp)
                        .background(extra.accentSoft, RoundedCornerShape(Dimens.inputRadius))
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    if (diff == null) {
                        Text("正在读 diff…", style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
                    } else {
                        diff.lineSequence().forEach { line -> DiffLine(line) }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(text = "关闭", onClick = onDismiss)
                }
            }
        }
    }
}

@Composable
private fun DiffLine(line: String) {
    val extra = DeckTheme.extra
    val scheme = MaterialTheme.colorScheme
    val color = when {
        line.startsWith("+++") || line.startsWith("---") ||
            line.startsWith("diff ") || line.startsWith("index ") -> extra.textSecondary
        line.startsWith("@@") -> scheme.primary
        line.startsWith("+") -> extra.success
        line.startsWith("-") -> extra.danger
        else -> scheme.onSurface
    }
    Text(
        text = if (line.isEmpty()) " " else line,
        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
        color = color,
        softWrap = false
    )
}

/**
 * 分支面板：列出本地分支，点一个就切。当前分支不可点。
 * 有未提交改动时由调用方先弹确认——数据层的 `checkout` 也会兜底把冲突翻成人话。
 */
@Composable
fun BranchSheet(
    current: String?,
    branches: List<String>,
    loading: Boolean,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit
) {
    val extra = DeckTheme.extra
    val scheme = MaterialTheme.colorScheme

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(Dimens.cardRadius),
            color = scheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Dimens.cardPadding, vertical = 14.dp)
            ) {
                Text("切换分支", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(
                    "只切本地已有分支；新建/删除分支留给电脑端。切换前建议先提交，避免改动被带过去。",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )

                Spacer(Modifier.height(12.dp))
                when {
                    loading -> Text("正在读分支…", style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
                    branches.isEmpty() ->
                        Text("没有读到本地分支", style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
                    else -> DeckCard(padding = 0.dp) {
                        Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                            branches.forEachIndexed { index, name ->
                                if (index > 0) DeckDivider(startPadding = 43.dp)
                                val isCurrent = name == current
                                DeckRow(
                                    icon = Icons.Filled.Warning,
                                    title = name,
                                    subtitle = if (isCurrent) "当前分支" else "点一下切过去",
                                    trailing = if (isCurrent) "当前" else null,
                                    onClick = if (isCurrent) null else ({ onPick(name) })
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(text = "取消", onClick = onDismiss)
                }
            }
        }
    }
}

/** 简单的纯文本面板：拉取/切换前的确认，或「冲突已中止」这类需要完整读一遍的说明 */
@Composable
fun NoticeDialog(
    title: String,
    body: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: (() -> Unit)? = null
) {
    val extra = DeckTheme.extra
    val scheme = MaterialTheme.colorScheme

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(Dimens.cardRadius),
            color = scheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding, vertical = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                Spacer(Modifier.height(6.dp))
                Text(body, style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(text = "取消", onClick = onDismiss)
                    if (onConfirm != null) {
                        PillButton(
                            text = confirmText,
                            selected = true,
                            onClick = {
                                onDismiss()
                                onConfirm()
                            }
                        )
                    }
                }
            }
        }
    }
}