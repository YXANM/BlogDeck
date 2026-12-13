package top.yxanm.blogdeck.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import top.yxanm.blogdeck.ui.theme.DeckTheme

data class DialogField(
    val label: String,
    val initial: String = "",
    val secret: Boolean = false,
    val singleLine: Boolean = true
)

@Composable
fun DeckConfirmDialog(
    title: String,
    message: String,
    confirmText: String = "确定",
    dismissText: String = "取消",
    danger: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val extra = DeckTheme.extra
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = { Text(message, style = MaterialTheme.typography.bodySmall, color = extra.textSecondary) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    confirmText,
                    color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(dismissText) }
        }
    )
}

/**
 * 两三个字段的输入弹窗，提交/推送/PAT 都用它，免得每处各写一套。
 * 返回的 values 与 fields 顺序一一对应。
 */
@Composable
fun DeckInputDialog(
    title: String,
    fields: List<DialogField>,
    confirmText: String = "确定",
    hint: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit
) {
    var values by remember { mutableStateOf(fields.map { it.initial }) }
    val extra = DeckTheme.extra

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column {
                fields.forEachIndexed { index, field ->
                    OutlinedTextField(
                        value = values[index],
                        onValueChange = { input ->
                            values = values.toMutableList().also { it[index] = input }
                        },
                        label = { Text(field.label) },
                        singleLine = field.singleLine,
                        minLines = if (field.singleLine) 1 else 3,
                        visualTransformation = if (field.secret) {
                            PasswordVisualTransformation()
                        } else {
                            androidx.compose.ui.text.input.VisualTransformation.None
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (field.secret) KeyboardType.Password else KeyboardType.Text
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                }
                hint?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(values) },
                enabled = values.any { it.isNotBlank() }
            ) { Text(confirmText) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}