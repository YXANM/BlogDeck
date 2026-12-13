package top.yxanm.blogdeck.ui.screen.about

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.yxanm.blogdeck.data.post.IssueLevel
import top.yxanm.blogdeck.data.prefs.AppConfig
import top.yxanm.blogdeck.data.site.SiteAboutPage
import top.yxanm.blogdeck.ui.components.DeckCard
import top.yxanm.blogdeck.ui.components.DeckConfirmDialog
import top.yxanm.blogdeck.ui.components.DeckTopBar
import top.yxanm.blogdeck.ui.components.PillButton
import top.yxanm.blogdeck.ui.screen.editor.PreviewPane
import top.yxanm.blogdeck.ui.theme.DeckTheme
import top.yxanm.blogdeck.ui.theme.Dimens
import java.io.File

/**
 * T5.3：关于页 Markdown 编辑器。
 *
 * 只编辑 `src/content/spec/about.md` 这一份文件，不套文章属性面板：
 * spec 集合没有 title / published 这类必填字段，套 posts 的校验只会误报。
 * frontmatter 仍然要体检——文件开头有 `---` 却没闭合，Astro 会把它当 frontmatter，
 * 整篇正文都可能读不出来，所以保存前必须拦住。
 */
@Composable
fun AboutScreen(
    onClose: () -> Unit,
    onSaved: () -> Unit = {},
    onBuildRequested: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extra = DeckTheme.extra

    var loaded by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var original by remember { mutableStateOf("") }
    var value by remember { mutableStateOf(TextFieldValue("")) }
    var showPreview by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var confirmExit by remember { mutableStateOf(false) }
    var confirmRestore by remember { mutableStateOf(false) }

    fun load() {
        loaded = false
        loadError = null
        scope.launch {
            SiteAboutPage.read(File(AppConfig.repoPath(context)))
                .onSuccess {
                    original = it
                    value = TextFieldValue(it)
                    message = null
                }
                .onFailure {
                    loadError = it.message ?: "读取失败"
                }
            loaded = true
        }
    }

    LaunchedEffect(Unit) { load() }

    val dirty = loaded && loadError == null && value.text != original
    val issues = remember(value.text) {
        if (loadError == null) SiteAboutPage.validate(value.text) else emptyList()
    }
    val stats = remember(value.text) {
        SiteAboutPage.inspect(value.text)
    }
    val errors = issues.filter { it.level == IssueLevel.Error }
    val warnings = issues.filter { it.level == IssueLevel.Warning }
    val scheme = MaterialTheme.colorScheme

    fun requestClose() {
        if (dirty && busy == null) confirmExit = true else onClose()
    }
    BackHandler(enabled = dirty && busy == null) { confirmExit = true }

    fun save(buildAfter: Boolean) {
        if (busy != null || !loaded || loadError != null) return
        val text = value.text
        val found = SiteAboutPage.validate(text).filter { it.level == IssueLevel.Error }
        if (found.isNotEmpty()) {
            message = false to "frontmatter 有 ${found.size} 处错误，先改完再保存"
            return
        }
        if (!dirty) {
            if (buildAfter) onBuildRequested()
            else message = true to "没有改动"
            return
        }
        busy = if (buildAfter) "保存并准备构建" else "保存中"
        message = null
        scope.launch {
            val result = SiteAboutPage.write(File(AppConfig.repoPath(context)), text)
            busy = null
            result.onSuccess {
                original = text
                message = true to "已保存 ${text.length} 字符；frontmatter 校验通过"
                onSaved()
                if (buildAfter) onBuildRequested()
            }.onFailure {
                message = false to (it.message ?: "保存失败")
            }
        }
    }

    val subtitle = when {
        loadError != null -> "${SiteAboutPage.REL_PATH} · 读取失败"
        !loaded -> SiteAboutPage.REL_PATH
        else -> buildString {
            append(SiteAboutPage.REL_PATH)
            append(" · 正文 ")
            append(stats.bodyChars)
            append(" 字符")
            append(if (dirty) " · 未保存" else " · 已保存")
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = Dimens.screenPadding)) {
            Spacer(Modifier.height(18.dp))
            DeckTopBar(
                title = "关于页",
                subtitle = subtitle,
                onBack = { requestClose() }
            ) {
                PillButton(
                    text = if (showPreview) "编辑" else "预览",
                    selected = showPreview,
                    enabled = loaded && loadError == null,
                    onClick = { showPreview = !showPreview }
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(
                    text = if (busy == "保存中") "保存中…" else "保存",
                    selected = dirty,
                    enabled = dirty && busy == null && loadError == null,
                    onClick = { save(buildAfter = false) }
                )
                PillButton(
                    text = if (busy == "保存并准备构建") "准备构建…" else "保存并构建",
                    enabled = loaded && busy == null && loadError == null,
                    onClick = { save(buildAfter = true) }
                )
                PillButton(
                    text = "还原",
                    enabled = dirty && busy == null,
                    onClick = { confirmRestore = true }
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = when {
                    loadError != null -> "读取失败，点下面的「重新读取」"
                    !loaded -> "正在读取…"
                    stats.hasFrontmatter -> "frontmatter ${stats.fieldCount} 个字段 · 正文 ${stats.bodyChars} 字符"
                    else -> "无 frontmatter · 正文 ${stats.bodyChars} 字符"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (errors.isNotEmpty()) extra.danger else extra.textSecondary
            )

            if (errors.isNotEmpty() || warnings.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(Dimens.cardRadius),
                    color = if (errors.isNotEmpty()) scheme.errorContainer else extra.accentSoft,
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(
                        Dimens.hairline,
                        if (errors.isNotEmpty()) scheme.error else extra.divider
                    )
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                        Text(
                            text = if (errors.isNotEmpty()) {
                                "frontmatter 有 ${errors.size} 处错误，保存会拦下"
                            } else {
                                "${warnings.size} 条提醒（不拦保存）"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (errors.isNotEmpty()) scheme.onErrorContainer else scheme.onSurface
                        )
                        (errors + warnings).take(5).forEach { issue ->
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "· ${issue.message}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (errors.isNotEmpty()) {
                                    scheme.onErrorContainer
                                } else {
                                    extra.textSecondary
                                }
                            )
                        }
                        if (errors.size + warnings.size > 5) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "· 还有 ${errors.size + warnings.size - 5} 条，修完最上面的会继续显示",
                                style = MaterialTheme.typography.bodySmall,
                                color = extra.textSecondary
                            )
                        }
                    }
                }
            }

            message?.let { (ok, text) ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = if (ok) androidx.compose.ui.text.font.FontWeight.Medium else null
                    ),
                    color = if (ok) extra.success else extra.danger
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = Dimens.screenPadding)
        ) {
            when {
                !loaded -> DeckCard {
                    Text(
                        text = "正在读取 ${SiteAboutPage.REL_PATH}…",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary
                    )
                }

                loadError != null -> DeckCard {
                    Column {
                        Text(
                            text = loadError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.danger
                        )
                        Spacer(Modifier.height(10.dp))
                        PillButton(text = "重新读取") { load() }
                    }
                }

                showPreview -> DeckCard(modifier = Modifier.fillMaxSize(), padding = 0.dp) {
                    PreviewPane(markdown = value.text, modifier = Modifier.fillMaxSize())
                }

                else -> DeckCard(modifier = Modifier.fillMaxSize(), padding = 0.dp) {
                    BasicTextField(
                        value = value,
                        onValueChange = {
                            value = it
                            message = null
                        },
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                            color = scheme.onSurface
                        ),
                        cursorBrush = SolidColor(scheme.primary),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    if (confirmExit) {
        DeckConfirmDialog(
            title = "放弃未保存的改动？",
            message = "关于页还有没写回磁盘的改动，返回后会丢失。",
            confirmText = "放弃",
            danger = true,
            onDismiss = { confirmExit = false },
            onConfirm = {
                confirmExit = false
                onClose()
            }
        )
    }

    if (confirmRestore) {
        DeckConfirmDialog(
            title = "还原到磁盘版本？",
            message = "当前编辑内容会被替换成上次保存的版本，这个操作不能撤回。",
            confirmText = "还原",
            onDismiss = { confirmRestore = false },
            onConfirm = {
                confirmRestore = false
                value = TextFieldValue(original)
                message = true to "已还原到磁盘上的版本"
            }
        )
    }
}
