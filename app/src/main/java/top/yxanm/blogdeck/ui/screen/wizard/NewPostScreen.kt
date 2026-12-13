package top.yxanm.blogdeck.ui.screen.wizard

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.yxanm.blogdeck.data.post.NewPost
import top.yxanm.blogdeck.data.post.NewPostSpec
import top.yxanm.blogdeck.data.post.PostTemplate
import top.yxanm.blogdeck.data.post.PostValidator
import top.yxanm.blogdeck.data.prefs.AppConfig
import top.yxanm.blogdeck.ui.components.DeckCard
import top.yxanm.blogdeck.ui.components.DeckDivider
import top.yxanm.blogdeck.ui.components.DeckRow
import top.yxanm.blogdeck.ui.components.DeckTopBar
import top.yxanm.blogdeck.ui.components.PillButton
import top.yxanm.blogdeck.ui.components.SectionHeader
import top.yxanm.blogdeck.ui.theme.DeckTheme
import top.yxanm.blogdeck.ui.theme.Dimens
import java.io.File

/**
 * 新建文章向导（T3.1）。
 *
 * 只做三件事：选模板、填字段、写一个符合 Fuwari 约定的文件，然后直接进编辑器。
 * 「文件名」默认由标题生成，用户改过之后就不再跟着标题变（否则中文标题一路被重写很烦）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewPostScreen(
    onClose: () -> Unit,
    onCreated: (String) -> Unit
) {
    val context = LocalContext.current
    val root = remember { File(AppConfig.repoPath(context)) }
    val scope = rememberCoroutineScope()
    val extra = DeckTheme.extra
    val scheme = MaterialTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    val doneActions = KeyboardActions(onDone = { keyboard?.hide() })

    // 键盘弹着的时候按返回只收键盘，别把整个向导关掉
    val imeVisible = WindowInsets.isImeVisible
    BackHandler(enabled = imeVisible) { keyboard?.hide() }

    var template by remember { mutableStateOf(PostTemplate.Normal) }
    var title by remember { mutableStateOf("") }
    var slug by remember { mutableStateOf("") }
    var slugEdited by remember { mutableStateOf(false) }
    var published by remember { mutableStateOf(PostValidator.today()) }
    var description by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }

    val spec = NewPostSpec(
        template = template,
        title = title,
        slug = slug,
        published = published,
        description = description,
        tags = tags,
        category = category,
        password = password
    )
    val issues = remember(spec, root) { NewPost.validate(root, spec) }
    val relPath = NewPost.relPathOf(spec)
    val nameConflict = remember(spec, root) {
        val name = NewPost.fileNameOf(spec)
        name.isNotBlank() && File(File(root, spec.template.dir), "$name.md").exists()
    }
    val freeName = remember(spec, root) { if (nameConflict) NewPost.suggestFreeName(root, spec) else null }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimens.screenPadding)
    ) {
        Spacer(Modifier.height(18.dp))
        DeckTopBar(
            title = "新建文章",
            subtitle = "${template.label} · ${template.dir}",
            onBack = onClose
        )

        Spacer(Modifier.height(16.dp))
        SectionHeader(title = "模板")
        Spacer(Modifier.height(8.dp))
        DeckCard(padding = 0.dp) {
            Column(modifier = Modifier.padding(horizontal = Dimens.cardPadding)) {
                PostTemplate.entries.forEachIndexed { index, item ->
                    if (index > 0) DeckDivider(startPadding = 43.dp)
                    DeckRow(
                        icon = iconOf(item),
                        title = item.label,
                        subtitle = item.hint,
                        trailing = if (template == item) "已选" else null,
                        onClick = { template = item }
                    )
                }
            }
        }

        Spacer(Modifier.height(Dimens.sectionGap))
        SectionHeader(title = "内容")
        Spacer(Modifier.height(8.dp))
        DeckCard {
            OutlinedTextField(
                value = title,
                onValueChange = {
                    title = it
                    if (!slugEdited) slug = NewPost.sanitize(it)
                },
                label = { Text("标题") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = doneActions,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            )
            OutlinedTextField(
                value = slug,
                onValueChange = {
                    slug = it
                    slugEdited = true
                },
                label = { Text("文件名（留空则用标题）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = doneActions,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            )
            OutlinedTextField(
                value = published,
                onValueChange = { published = it },
                label = { Text("发布日期") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = doneActions,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            )
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("描述（可空）") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            )
            OutlinedTextField(
                value = tags,
                onValueChange = { tags = it },
                label = { Text("标签（逗号分隔，留空写 tags: []）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = doneActions,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            )
            OutlinedTextField(
                value = category,
                onValueChange = { category = it },
                label = { Text("分类（可空）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = doneActions,
                modifier = Modifier.fillMaxWidth().padding(bottom = if (template.isEncrypted) 8.dp else 0.dp)
            )
            if (template.isEncrypted) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("阅读密码（必填，至少 4 位）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = doneActions,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "密码只写在 private-src 的明文里，构建时脚本会把它剔掉，不会进 posts/。",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )
            }
        }

        Spacer(Modifier.height(Dimens.sectionGap))
        SectionHeader(title = "将创建")
        Spacer(Modifier.height(8.dp))
        DeckCard {
            Text(
                text = relPath,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = when (template) {
                    PostTemplate.Normal -> "posts/<名>.md，直接可见"
                    PostTemplate.Pinned -> "posts/<名>.md，带 pin: true"
                    PostTemplate.Encrypted -> "private-src/<名>.md 明文；构建后产出 posts/<名>.md 密文"
                    PostTemplate.Moment -> "posts/<名>.md，正文带四个分区骨架"
                },
                style = MaterialTheme.typography.bodySmall,
                color = extra.textSecondary
            )
        }

        if (issues.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            issues.forEach { issue ->
                Text(
                    text = "· $issue",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error
                )
            }
        }
        freeName?.let { free ->
            Spacer(Modifier.height(10.dp))
            PillButton(
                text = "改用「$free」",
                selected = true,
                onClick = {
                    slug = free
                    slugEdited = true
                }
            )
        }

        failure?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.error)
        }

        Spacer(Modifier.height(Dimens.sectionGap))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PillButton(
                text = if (busy) "创建中…" else "创建并打开编辑器",
                selected = issues.isEmpty() && !busy,
                enabled = issues.isEmpty() && !busy,
                onClick = {
                    busy = true
                    failure = null
                    scope.launch {
                        val result = NewPost.create(root, spec)
                        busy = false
                        result
                            .onSuccess { path -> onCreated(path) }
                            .onFailure { failure = it.message ?: "创建失败" }
                    }
                }
            )
            PillButton(text = "取消", onClick = onClose)
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "创建后写盘即生效；不需要了就在文章列表里长按那一行删除（会同时清掉 posts 与 private-src 里的同名文件）。",
            style = MaterialTheme.typography.bodySmall,
            color = extra.textSecondary
        )

        Spacer(Modifier.height(24.dp))
    }
}

private fun iconOf(template: PostTemplate): ImageVector = when (template) {
    PostTemplate.Normal -> Icons.Filled.Edit
    PostTemplate.Pinned -> Icons.Filled.Star
    PostTemplate.Encrypted -> Icons.Filled.Lock
    PostTemplate.Moment -> Icons.Filled.DateRange
}