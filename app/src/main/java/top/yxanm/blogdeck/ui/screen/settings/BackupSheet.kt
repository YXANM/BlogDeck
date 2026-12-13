package top.yxanm.blogdeck.ui.screen.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.yxanm.blogdeck.data.backup.BackupFile
import top.yxanm.blogdeck.ui.components.DeckCard
import top.yxanm.blogdeck.ui.components.DeckDivider
import top.yxanm.blogdeck.ui.components.PillButton
import top.yxanm.blogdeck.ui.theme.DeckTheme
import top.yxanm.blogdeck.ui.theme.Dimens

/** 备份列表：点「恢复」用主 zip 覆盖回仓库，「文件」只看/恢复单个文件，「明文」解 private-src 的加密包 */
@Composable
fun BackupSheet(
    backups: List<BackupFile>,
    onDismiss: () -> Unit,
    onRestore: (BackupFile) -> Unit,
    onOpenFiles: (BackupFile) -> Unit,
    onRestorePrivate: (BackupFile) -> Unit
) {
    val extra = DeckTheme.extra
    val scheme = MaterialTheme.colorScheme

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = androidx.compose.foundation.shape.RoundedCornerShape(Dimens.cardRadius),
            color = scheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 580.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Dimens.cardPadding, vertical = 14.dp)
            ) {
                Text("备份", style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(
                    "主 zip 不含 node_modules / dist / .git；private-src 明文单独加密，需要备份口令才能恢复。",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )

                Spacer(Modifier.height(12.dp))
                if (backups.isEmpty()) {
                    Text(
                        "还没有备份。点「立即备份」生成第一份。",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary
                    )
                } else {
                    DeckCard(padding = 0.dp) {
                        Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                            backups.forEachIndexed { index, item ->
                                if (index > 0) DeckDivider(startPadding = 12.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.name.removeSuffix(".zip"),
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = scheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "${kb(item.sizeBytes)} · ${clock2(item.atMillis)}" +
                                                if (item.hasPrivate) " · 含明文包" else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = extra.textSecondary
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        PillButton(text = "文件", onClick = { onOpenFiles(item) })
                                        PillButton(text = "恢复", onClick = { onRestore(item) })
                                        PillButton(
                                            text = "明文",
                                            enabled = item.hasPrivate,
                                            onClick = { onRestorePrivate(item) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PillButton(text = "关闭", onClick = onDismiss)
                }
            }
        }
    }
}

internal fun kb(bytes: Long): String = when {
    bytes >= 1024L * 1024 -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
    bytes >= 1024L -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

internal fun clock2(millis: Long): String {
    if (millis <= 0L) return "时间未知"
    val fmt = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
    return fmt.format(java.util.Date(millis))
}