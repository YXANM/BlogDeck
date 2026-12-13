package top.yxanm.blogdeck.ui.screen.settings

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
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.yxanm.blogdeck.data.backup.BackupEntry
import top.yxanm.blogdeck.data.backup.BackupFile
import top.yxanm.blogdeck.data.backup.Inspection
import top.yxanm.blogdeck.ui.components.DeckCard
import top.yxanm.blogdeck.ui.components.DeckDivider
import top.yxanm.blogdeck.ui.components.DeckRow
import top.yxanm.blogdeck.ui.components.PillButton
import top.yxanm.blogdeck.ui.theme.DeckTheme
import top.yxanm.blogdeck.ui.theme.Dimens

/**
 * T4.3①③：备份包里有什么、自检过不过、挑一个文件出来。
 * 行点下去由外层弹「对比 / 恢复」二选一（不在这一层直接写盘）。
 */
@Composable
fun BackupFilesSheet(
    backup: BackupFile,
    inspection: Inspection?,
    entries: List<BackupEntry>,
    loading: Boolean,
    onDismiss: () -> Unit,
    onPick: (BackupEntry) -> Unit
) {
    val extra = DeckTheme.extra
    val scheme = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase()
    val shown = remember(entries, q) {
        if (q.isEmpty()) entries else entries.filter { it.path.lowercase().contains(q) }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(Dimens.cardRadius),
            color = scheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding, vertical = 14.dp)) {
                Text("备份里的文件", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(
                    backup.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )

                Spacer(Modifier.height(10.dp))
                when {
                    inspection == null || loading -> Text(
                        "正在自检…（逐项解压校验 CRC，备份大时要几秒）",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary
                    )

                    inspection.ok -> DeckCard {
                        Text(
                            "自检通过 · ${inspection.entries} 个文件 · ${kb(inspection.bytes)}" +
                                when (inspection.privateOk) {
                                    true -> " · 明文包完整"
                                    false -> " · 明文包损坏"
                                    null -> " · 无明文包"
                                },
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = extra.success
                        )
                    }

                    else -> DeckCard {
                        Text(
                            "自检没通过，先别恢复：",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = extra.danger
                        )
                        inspection.problems.forEach { problem ->
                            Text(
                                "· $problem",
                                style = MaterialTheme.typography.bodySmall,
                                color = extra.danger
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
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
                                "搜索路径",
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

                Spacer(Modifier.height(8.dp))
                when {
                    loading -> Unit
                    shown.isEmpty() -> Text(
                        if (q.isEmpty()) "这个备份里没有文件" else "没有匹配「$query」的文件",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary
                    )

                    else -> LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        items(shown, key = { it.path }) { entry ->
                            DeckRow(
                                icon = Icons.Filled.List,
                                title = entry.path.substringAfterLast('/'),
                                subtitle = entry.path.substringBeforeLast('/', ""),
                                trailing = kb(entry.sizeBytes),
                                onClick = if (inspection?.ok == true) ({ onPick(entry) }) else null
                            )
                            DeckDivider()
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PillButton(text = "关闭", onClick = onDismiss)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "只恢复单个文件不会动别的文件；同名会被覆盖，备份里没有的文件不会被删。",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )
            }
        }
    }
}

/**
 * T4.3②：把备份里的版本当「历史版本」，与仓库当前内容逐行对比。
 * 行首 `-` 红、`+` 绿、`@@` 主题色，直接复用 shell 里看 diff 的习惯。
 */
@Composable
fun BackupDiffSheet(
    backupName: String,
    path: String,
    diff: String,
    onRestore: () -> Unit,
    onDismiss: () -> Unit
) {
    val extra = DeckTheme.extra
    val scheme = MaterialTheme.colorScheme
    val annotated = remember(diff) {
        buildAnnotatedString {
            diff.lineSequence().forEachIndexed { index, line ->
                val color = when {
                    line.startsWith("+") && !line.startsWith("+++") -> extra.success
                    line.startsWith("-") && !line.startsWith("---") -> extra.danger
                    line.startsWith("@@") -> scheme.primary
                    line.startsWith("…") -> extra.textSecondary
                    else -> scheme.onSurface
                }
                if (index > 0) append('\n')
                withStyle(SpanStyle(color = color)) { append(line) }
            }
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(Dimens.cardRadius),
            color = scheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding, vertical = 14.dp)) {
                Text("对比：备份 ↔ 当前", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(path, style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
                Text(
                    "旧：$backupName　新：仓库当前文件",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )

                Spacer(Modifier.height(10.dp))
                Surface(
                    color = extra.accentSoft,
                    shape = RoundedCornerShape(Dimens.inputRadius),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = annotated,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp)
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton(text = "关闭", onClick = onDismiss)
                    PillButton(text = "用备份覆盖此文件", selected = true, onClick = onRestore)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "恢复只动这一个文件；要整包回退请回备份列表点「恢复」。",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )
            }
        }
    }
}
