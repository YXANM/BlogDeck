package top.yxanm.blogdeck.ui.screen.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import top.yxanm.blogdeck.data.post.Frontmatter
import top.yxanm.blogdeck.data.post.IssueLevel
import top.yxanm.blogdeck.data.post.PostValidator
import top.yxanm.blogdeck.data.prefs.AppConfig
import top.yxanm.blogdeck.ui.components.DeckCard
import top.yxanm.blogdeck.ui.components.PillButton
import top.yxanm.blogdeck.ui.theme.DeckTheme
import java.io.File

/**
 * 文章属性表单（T2.4）。
 *
 * 改的值不会立刻落盘：这里只把整篇文本按行改好交回编辑器（`onApply`），
 * 用户再点编辑器的「保存」写文件，所以脏标记、返回确认这些行为都还是同一套。
 */
@Composable
fun PostMetaSheet(
    text: String,
    relPath: String,
    onDismiss: () -> Unit,
    onApply: (String) -> Unit
) {
    val context = LocalContext.current
    val doc = remember(text) { Frontmatter.parse(text) }
    val extra = DeckTheme.extra
    val scheme = MaterialTheme.colorScheme

    var title by remember(text) { mutableStateOf(doc?.str("title") ?: "") }
    var published by remember(text) { mutableStateOf(doc?.str("published") ?: "") }
    var description by remember(text) { mutableStateOf(doc?.str("description") ?: "") }
    var tags by remember(text) { mutableStateOf(doc?.list("tags").orEmpty().joinToString(", ")) }
    var category by remember(text) { mutableStateOf(doc?.str("category") ?: "") }
    var draft by remember(text) { mutableStateOf(doc?.bool("draft") ?: false) }
    var pinned by remember(text) { mutableStateOf(doc?.bool("pin") ?: false) }
    var encrypted by remember(text) { mutableStateOf(doc?.bool("encrypted") ?: false) }
    var image by remember(text) { mutableStateOf(doc?.str("image") ?: "") }
    var lang by remember(text) { mutableStateOf(doc?.str("lang") ?: "") }
    var words by remember(text) { mutableStateOf(doc?.str("words") ?: "") }
    var minutes by remember(text) { mutableStateOf(doc?.str("minutes") ?: "") }

    val isCipher = doc?.bool("encrypted") == true && relPath.contains("/posts/")

    val preview = remember(
        title, published, description, tags, category,
        draft, pinned, encrypted, image, lang, words, minutes
    ) {
        buildText(
            text = text,
            title = title,
            published = published,
            description = description,
            tags = tags,
            category = category,
            draft = draft,
            pinned = pinned,
            encrypted = encrypted,
            image = image,
            lang = lang,
            words = words,
            minutes = minutes
        )
    }
    val issues = remember(preview) { PostValidator.validate(preview, relPath, File(AppConfig.repoPath(context))) }
    val changed = preview != text

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        DeckCard(
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 28.dp)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("文章属性", style = MaterialTheme.typography.titleMedium)
                    Text(
                        relPath.substringAfterLast('/') + if (changed) " · 有改动未应用" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary
                    )
                }
            }
            Spacer(Modifier.height(12.dp))

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
            ) {
                MetaField("标题", title, singleLine = true) { title = it }
                MetaField("发布（YYYY-MM-DD）", published, singleLine = true, number = true) { published = it }
                MetaField("描述", description, singleLine = false) { description = it }
                MetaField("标签（逗号分隔，留空写成 []）", tags, singleLine = true) { tags = it }
                MetaField("分类", category, singleLine = true) { category = it }

                Spacer(Modifier.height(4.dp))
                Text("封面与语言", style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
                Spacer(Modifier.height(4.dp))
                MetaField("封面图（image，如 assets/images/x.jpg）", image, singleLine = true) { image = it }
                MetaField("语言（lang，如 zh_CN；留空跟随站点）", lang, singleLine = true) { lang = it }

                Spacer(Modifier.height(4.dp))
                Text(
                    "字数与阅读时长（words / minutes）由加密脚本写入，手改会被下次构建覆盖；留空表示不动这两个字段",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        MetaField("字数 words", words, singleLine = true, number = true) { words = it }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        MetaField("时长 minutes", minutes, singleLine = true, number = true) { minutes = it }
                    }
                }

                Spacer(Modifier.height(4.dp))
                MetaSwitch("草稿（draft）", draft) { draft = it }
                MetaSwitch("置顶（pin）", pinned) { pinned = it }
                MetaSwitch("加密（encrypted）", encrypted) { encrypted = it }
                if (isCipher) {
                    Text(
                        "这是构建脚本生成的密文：改了属性，下次构建会被 private-src 的明文重新覆盖。",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary
                    )
                }

                if (issues.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    issues.forEach { issue ->
                        Text(
                            "· " + (if (issue.level == IssueLevel.Error) "错误：" else "提醒：") + issue.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (issue.level == IssueLevel.Error) scheme.error else extra.textSecondary
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(text = "取消", onClick = onDismiss)
                PillButton(
                    text = "应用到文档",
                    selected = changed,
                    enabled = changed,
                    onClick = { onApply(preview) }
                )
            }
        }
    }
}

@Composable
private fun MetaField(
    label: String,
    value: String,
    singleLine: Boolean,
    number: Boolean = false,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 2,
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
    )
}

@Composable
private fun MetaSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** 只在值真的变了时才走行级写回，避免制造无意义 diff */
private fun buildText(
    text: String,
    title: String,
    published: String,
    description: String,
    tags: String,
    category: String,
    draft: Boolean,
    pinned: Boolean,
    encrypted: Boolean,
    image: String,
    lang: String,
    words: String,
    minutes: String
): String {
    val doc = Frontmatter.parse(text) ?: return text
    var t = text
    if ((doc.str("title") ?: "") != title.trim()) t = Frontmatter.setString(t, "title", title.trim())
    if ((doc.str("published") ?: "") != published.trim()) t = Frontmatter.setString(t, "published", published.trim())
    if ((doc.str("description") ?: "") != description.trim()) {
        t = Frontmatter.setString(t, "description", description.trim())
    }
    val oldTags = doc.list("tags")
    val newTags = Frontmatter.splitList(tags)
    if (oldTags != newTags) t = Frontmatter.setList(t, "tags", newTags)
    if ((doc.str("category") ?: "") != category.trim()) t = Frontmatter.setString(t, "category", category.trim())
    if ((doc.str("image") ?: "") != image.trim()) t = Frontmatter.setString(t, "image", image.trim())
    if ((doc.str("lang") ?: "") != lang.trim()) t = Frontmatter.setString(t, "lang", lang.trim())
    // 数字字段：留空表示「不碰」，避免手一抖把脚本写好的值清成空
    if (words.trim().isNotEmpty() && (doc.str("words") ?: "") != words.trim()) {
        t = Frontmatter.set(t, "words", words.trim())
    }
    if (minutes.trim().isNotEmpty() && (doc.str("minutes") ?: "") != minutes.trim()) {
        t = Frontmatter.set(t, "minutes", minutes.trim())
    }
    if (doc.bool("draft") != draft) t = Frontmatter.setBool(t, "draft", draft)
    if (doc.bool("pin") != pinned) t = Frontmatter.setBool(t, "pin", pinned)
    if (doc.bool("encrypted") != encrypted) t = Frontmatter.setBool(t, "encrypted", encrypted)
    return t
}