package top.yxanm.blogdeck.ui.screen.editor

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yxanm.blogdeck.data.post.CipherMarker
import top.yxanm.blogdeck.data.post.CipherText
import top.yxanm.blogdeck.data.post.IssueLevel
import top.yxanm.blogdeck.data.post.PostIndex
import top.yxanm.blogdeck.data.post.PostIssue
import top.yxanm.blogdeck.data.post.PostValidator
import top.yxanm.blogdeck.data.prefs.AppConfig
import top.yxanm.blogdeck.data.site.SiteLinks
import top.yxanm.blogdeck.data.snippet.SnippetItem
import top.yxanm.blogdeck.data.snippet.SnippetStore
import top.yxanm.blogdeck.data.termux.DevPreview
import top.yxanm.blogdeck.data.termux.TermuxEnv
import top.yxanm.blogdeck.ui.components.DeckCard
import top.yxanm.blogdeck.ui.components.DeckConfirmDialog
import top.yxanm.blogdeck.ui.components.DeckInputDialog
import top.yxanm.blogdeck.ui.components.DeckTopBar
import top.yxanm.blogdeck.ui.components.DialogField
import top.yxanm.blogdeck.ui.components.PillButton
import top.yxanm.blogdeck.ui.markdown.MarkdownColors
import top.yxanm.blogdeck.ui.markdown.MarkdownHighlighter
import top.yxanm.blogdeck.ui.theme.DeckTheme
import top.yxanm.blogdeck.ui.theme.Dimens
import java.io.File

/** 块的回调放在一个稳定对象里，免得每次重组都换 lambda 让所有块跟着重组 */
private class ChunkHandlers {
    var onValueChange: (Chunk, TextFieldValue) -> Unit = { _, _ -> }
    var onMergeBack: (Chunk) -> Unit = {}
    var onFocused: (Chunk) -> Unit = {}
}

/** 一次插入的落点：插进第几块，光标前后各是什么文本 */
private data class InsertSpot(val index: Int, val before: String, val after: String)

/**
 * 文章编辑器（T2.3b）：按空行把文章切块，每块一个 BasicTextField，装进 LazyColumn。
 *
 * 这样编辑某一块只重排那一块，一万字符的文章也不会每敲一个字就重排全篇
 * （原因与数据见 docs/spikes/05）。代价是段落间距由布局给，块内位置不能跨块选中。
 */
@Composable
fun EditorScreen(
    relPath: String,
    onClose: () -> Unit,
    onSaved: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extra = DeckTheme.extra

    var loaded by remember { mutableStateOf(false) }
    var head by remember { mutableStateOf("") }
    var tail by remember { mutableStateOf("") }
    var chunks by remember { mutableStateOf<List<Chunk>>(emptyList()) }
    var original by remember { mutableStateOf("") }
    var version by remember { mutableIntStateOf(0) }
    var edited by remember { mutableStateOf(false) }
    var flags by remember { mutableStateOf<List<ChunkFlags>>(emptyList()) }
    var focusRequest by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var confirmExit by remember { mutableStateOf(false) }
    var showMeta by remember { mutableStateOf(false) }
    var showPreview by remember { mutableStateOf(false) }
    var showImage by remember { mutableStateOf(false) }
    var showLink by remember { mutableStateOf(false) }
    var showSnippet by remember { mutableStateOf(false) }
    /** T4.1③：密文产物的本地解密结果，只给预览用，绝不回写文件 */
    var cipherAttempt by remember { mutableStateOf<CipherText.Attempt?>(null) }
    var decrypting by remember { mutableStateOf(false) }
    var askSecret by remember { mutableStateOf(false) }
    /** 插图要插在光标处：记住最后拿到焦点的那块 */
    var focusedChunkId by remember { mutableStateOf<Int?>(null) }
    /** 保存被校验拦下时，把问题摆出来让用户决定 */
    var saveIssues by remember { mutableStateOf<List<PostIssue>?>(null) }
    /** 输入停下来之后再校验，别每敲一个键就把整篇拼一遍 */
    var issues by remember { mutableStateOf<List<PostIssue>>(emptyList()) }
    /** T4.5③ 跨块选区：按块下标选一段，做一些单块选区做不到的整段操作 */
    var selecting by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<BlockRange?>(null) }
    /** T4.5③ 撤回 / 重做：一次输入停顿算一步 */
    val history = remember { DocumentHistory() }
    /**
     * 撤回栈本身不是 Compose 状态，改了它不会触发重组——按钮的「可点 / 置灰」就会一直是旧值
     * （真机上表现为撤回一次后「重做」还是灰的，点不动）。所以每次动栈都把这个计数加一，
     * 下面的 canUndo / canRedo 都从它派生。
     */
    var historyTick by remember { mutableIntStateOf(0) }
    var pendingBase by remember { mutableStateOf<String?>(null) }
    /** 自动保存只在这几个面板都关着的时候动手，免得把面板里的操作打断 */
    var autoSavedAt by remember { mutableStateOf<String?>(null) }

    val listState = rememberLazyListState()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val handlers = remember { ChunkHandlers() }

    fun refreshFlags() {
        val next = DocumentChunker.flagsOf(chunks)
        if (next != flags) flags = next
    }

    fun applyParsed(text: String) {
        val parsed = DocumentChunker.parse(text)
        head = parsed.head
        tail = parsed.tail
        chunks = DocumentChunker.chunksOf(parsed)
        flags = DocumentChunker.flagsOf(chunks)
        version++
    }

    /** 整篇当前文本；只在用户动作、保存、撤回这些时刻拼，不参与逐键重算 */
    fun fullText(): String = DocumentChunker.join(head, chunks, tail)

    /** 这是不是 `posts/` 里的密文产物（正文以 `<!-- ENCRYPTED` 开头） */
    val isCipherFile = remember(original) {
        original.isNotEmpty() && CipherMarker.isCipherBody(PostValidator.bodyOf(original))
    }

    /**
     * 用一份口令解当前密文（T4.1③）。`fromKeyring` 只影响提示文案：
     * - 设置里的口令：进预览时自动试一次，省得每次手输
     * - 手输的口令：设置里那份对不上时的一次性尝试，不落盘
     */
    suspend fun decryptCipher(pass: String?, fromKeyring: Boolean) {
        if (pass.isNullOrBlank()) {
            cipherAttempt = CipherText.Attempt.Failed(
                "设置里还没有加密口令。去设置页填一份（和这篇的阅读密码一致），或者直接输入这篇的密码。"
            )
            return
        }
        decrypting = true
        val payload = CipherText.payloadOf(fullText())
        val result = if (payload == null) {
            CipherText.Attempt.Failed("这份文件里没有密文标记，解不出东西")
        } else {
            // PBKDF2 十万次，扔到后台线程，别卡输入
            withContext(Dispatchers.Default) { CipherText.decrypt(payload, pass) }
        }
        decrypting = false
        cipherAttempt = result
        if (result is CipherText.Attempt.Ok) {
            message = true to "已用${if (fromKeyring) "设置里的口令" else "你输入的密码"}解开" +
                "（${result.html.length} 字符 HTML），只在预览里显示，不写回文件"
        }
    }

    // 进预览就试着解一次：密文直接给 markdown-it 只会看到一坨 base64
    LaunchedEffect(showPreview, isCipherFile, original) {
        if (!showPreview || !isCipherFile) return@LaunchedEffect
        if (cipherAttempt is CipherText.Attempt.Ok) return@LaunchedEffect
        decryptCipher(AppConfig.secretPassword(context), fromKeyring = true)
    }

    fun blockTexts(): List<BlockText> = chunks.map { BlockText(it.text, it.blankAfter) }

    /**
     * 记下「这次编辑之前」的文本。一次输入停顿只记一次（pendingBase 为空才记），
     * 所以连打二十个字也只占一步撤回。
     */
    fun captureBase() {
        if (loaded && pendingBase == null) pendingBase = fullText()
    }

    /** 撤回 / 重做都走这里：整篇换回快照，光标回到开头 */
    fun restore(text: String, ok: String) {
        applyParsed(text)
        edited = true
        pendingBase = null
        selection = null
        message = true to ok
    }

    fun undo() {
        val target = history.undo(fullText())
        historyTick++
        if (target == null) {
            message = false to "没有可以撤回的改动了"
        } else {
            restore(target, "已撤回一步")
        }
    }

    fun redo() {
        val next = history.redo(fullText())
        historyTick++
        if (next == null) {
            message = false to "没有可以重做的改动了"
        } else {
            restore(next, "已重做一步")
        }
    }

    /** 按钮的可用状态从 historyTick 派生：栈一变，两颗按钮就跟着亮 / 灰 */
    val canUndo by remember { derivedStateOf { historyTick; history.canUndo } }
    val canRedo by remember { derivedStateOf { historyTick; history.canRedo } }

    LaunchedEffect(relPath) {
        PostIndex.read(File(AppConfig.repoPath(context)), relPath)
            .onSuccess { text ->
                original = text
                edited = false
                applyParsed(text)
                history.reset()
                historyTick++
                pendingBase = null
            }
            .onFailure { message = false to (it.message ?: "读取失败") }
        loaded = true
    }

    val scheme = MaterialTheme.colorScheme
    val markdownColors = MarkdownColors(
        heading = scheme.primary,
        code = scheme.onSurface,
        codeBackground = extra.accentSoft,
        link = scheme.primary,
        quote = extra.textSecondary,
        frontmatter = extra.textSecondary,
        fence = extra.textSecondary,
        fenceBackground = extra.accentSoft
    )
    val highlighter = remember(markdownColors) { MarkdownHighlighter(markdownColors) }

    // 每敲一个键都会走到这里，所以只做「求和」这种便宜事：不拼整篇、不做整篇比较
    val charCount = remember(version, chunks) { DocumentChunker.lengthOf(head, chunks, tail) }
    val dirty = loaded && edited
    val hasHugeChunk = chunks.any { it.text.length > 6000 }

    LaunchedEffect(chunks) { refreshFlags() }

    fun writeBack(text: String, auto: Boolean = false) {
        busy = if (auto) "自动保存中" else "保存中"
        message = null
        scope.launch {
            PostIndex.write(File(AppConfig.repoPath(context)), relPath, text)
                .onSuccess {
                    original = text
                    edited = false
                    autoSavedAt = if (auto) java.time.LocalTime.now()
                        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")) else null
                    message = true to
                        (if (auto) "已自动保存 ${text.length} 字符" else "已保存 ${text.length} 字符")
                    onSaved()
                }
                .onFailure { message = false to (it.message ?: "保存失败") }
            busy = null
        }
    }

    /** 保存前先体检：有 frontmatter 硬错误就拦下来，给「修复后再存」的出口 */
    fun save() {
        val text = DocumentChunker.join(head, chunks, tail)
        val errors = PostValidator.errors(text, relPath, File(AppConfig.repoPath(context)))
        if (errors.isEmpty()) writeBack(text) else saveIssues = errors
    }

    /**
     * D5 真机预览：dev server 读的是工作区里的磁盘副本，未保存的改动看不到。
     * 先拦一下比让人以为「预览坏了」好；保存后再点。
     */
    fun openRealPreview() {
        if (dirty) {
            message = false to "先保存：真机预览读的是磁盘文件，未保存的改动不会出现在 dev server 里"
            return
        }
        if (busy != null) return
        busy = "启动真机预览"
        scope.launch {
            val result = runCatching { DevPreview.start(context) }
                .getOrElse { Result.failure(it) }
            busy = null
            result.onSuccess {
                val config = SiteLinks.readConfig(File(AppConfig.repoPath(context)))
                val bundle = relPath.replace('\\', '/').endsWith("/index.md")
                val url = TermuxEnv.PREVIEW_BASE + SiteLinks.postPath(config, relPath, bundle)
                val opened = runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(url))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
                if (opened.isSuccess) {
                    message = true to "真机预览已在浏览器打开；首次进入要编译页面，约 15 秒"
                } else {
                    message = false to "没有能打开 $url 的浏览器"
                }
            }.onFailure {
                message = false to ("真机预览启动失败：" + (it.message ?: "未知原因"))
            }
        }
    }

    /** 停手 350ms 才校验一次（key 变化会取消上一次，天然防抖），避免逐键拼整篇 */
    LaunchedEffect(version, chunks) {
        delay(350)
        val text = DocumentChunker.join(head, chunks, tail)
        issues = PostValidator.validate(text, relPath, File(AppConfig.repoPath(context)))
    }

    // 输入停顿 700ms 才落一步撤回：一次连续输入只算一步，连打二十个字不用按二十次撤回
    LaunchedEffect(version) {
        delay(700)
        pendingBase?.let {
            history.record(it)
            historyTick++
            pendingBase = null
        }
    }

    // 自动保存：停手 6 秒、没有别的面板开着、也不在读写文件时，就悄悄写回磁盘。
    // T4.1① 起有硬错误（空正文 / 弱密码这类会让构建跳过的）就不自动写了：
    // 磁盘上那份保持可用，脏文本留着等用户改，退出时还有「放弃改动？」再兜一次。
    LaunchedEffect(version, dirty, busy, showMeta, showImage, showLink, showSnippet, saveIssues) {
        if (!dirty || busy != null || showMeta || showImage || showLink || showSnippet || saveIssues != null) return@LaunchedEffect
        delay(6000)
        if (dirty && busy == null && issues.none { it.level == IssueLevel.Error }) {
            writeBack(DocumentChunker.join(head, chunks, tail), auto = true)
        }
    }

    /**
     * 注意：这里必须按「块的身份」找位置，不能信任调用时传入的下标。
     * 合并会当场改列表，被删掉的块所属的输入框在重组前还可能回调一次，
     * 那时它原来的下标已经指向别的块了（实测会直接把下一块正文清空）。
     */
    fun indexOf(chunk: Chunk): Int {
        if (chunk.detached) return -1
        val i = chunks.indexOfFirst { it.id == chunk.id }
        return if (i >= 0 && chunks[i] === chunk) i else -1
    }

    fun mergeBack(index: Int) {
        if (index <= 0 || index >= chunks.size) return
        captureBase()
        val prev = chunks[index - 1]
        val chunk = chunks[index]
        chunk.detached = true
        when {
            // 两块之间只剩一个换行：并成一块
            prev.blankAfter == 1 -> {
                val prevText = prev.text
                val merged = if (prevText.isEmpty()) chunk.text else prevText + "\n" + chunk.text
                DocumentChunker.setText(prev, merged, prevText.length)
                prev.blankAfter = chunk.blankAfter
            }
            // 连着好几个空行：先吃掉一个空行，块不合并
            prev.blankAfter > 1 -> {
                prev.blankAfter -= 1
                version++
                edited = true
                return
            }
            else -> {
                val prevText = prev.text
                DocumentChunker.setText(prev, prevText + chunk.text, prevText.length)
                prev.blankAfter = chunk.blankAfter
            }
        }
        chunks = chunks.toMutableList().also { it.removeAt(index) }
        edited = true
        focusRequest = index - 1
    }

    handlers.onValueChange = { chunk, newValue ->
        captureBase()
        val index = indexOf(chunk)
        if (index >= 0) {
            val oldBlank = chunk.blankAfter
            chunk.state.value = newValue
            version++
            edited = true
            // 块尾回车先交给 planEnter 归位：尾换行要么变成块间空行、要么开一个新空块，
            // 绝不再留在块内（否则光标在同一块的下一行与块间空隙之间横跳，见 3i）
            val plan = DocumentChunker.planEnter(newValue.text, index == chunks.lastIndex, oldBlank)
            val split = if (plan == null) DocumentChunker.splitOnBlank(newValue.text) else null
            when {
                plan is DocumentChunker.EnterPlan.KeepSelfAndNewBlock -> {
                    DocumentChunker.setText(chunk, plan.body, plan.body.length)
                    chunk.blankAfter = plan.blankAfter
                    chunks = chunks.toMutableList().also { it.add(index + 1, Chunk("", 0)) }
                    focusRequest = index + 1
                    refreshFlags()
                }
                plan is DocumentChunker.EnterPlan.KeepSelf -> {
                    DocumentChunker.setText(chunk, plan.body, plan.body.length)
                    chunk.blankAfter = plan.blankAfter
                    refreshFlags()
                }
                plan is DocumentChunker.EnterPlan.BlankToPrev -> {
                    // 空块里回车：块数不动，空行挂到上一块头上（末块也走这条路）
                    if (index > 0) chunks[index - 1].blankAfter += plan.extraBlank
                    DocumentChunker.setText(chunk, "", 0)
                    version++
                    refreshFlags()
                }
                split != null -> {
                    // 块内敲出了空行：当场拆成两块，间距立刻出现，不用等下次打开文件
                    val (before, blankLines, after) = split
                    val caret = newValue.selection.start
                    val cut = before.length + 1 + blankLines
                    chunk.blankAfter = blankLines
                    DocumentChunker.setText(chunk, before, caret.coerceAtMost(before.length))
                    val next = Chunk(after, oldBlank)
                    if (caret > cut) {
                        DocumentChunker.setText(next, after, (caret - cut).coerceAtMost(after.length))
                        focusRequest = index + 1
                    }
                    chunks = chunks.toMutableList().also { it.add(index + 1, next) }
                    refreshFlags()
                }
                newValue.text.isEmpty() && chunks.size > 1 && index > 0 -> {
                    // 空块回删：并到上一块，光标落在上一块末尾
                    val prev = chunks[index - 1]
                    val prevText = prev.text
                    chunk.detached = true
                    prev.blankAfter = chunk.blankAfter
                    DocumentChunker.setText(prev, prevText)
                    chunks = chunks.toMutableList().also { it.removeAt(index) }
                    focusRequest = index - 1
                }
                else -> refreshFlags()
            }
        }
    }

    handlers.onFocused = { chunk -> focusedChunkId = chunk.id }

    /**
     * frontmatter 在切块后就是普通的一块（文件开头那段 `---` 块），
     * 但正文里插图片绝不能落进它：一旦插进去文件开头就不是 `---` 了，
     * 校验会报「缺少 frontmatter」，站点也会把整篇当正文渲染。
     */
    fun frontmatterChunks(): Int =
        if (chunks.isNotEmpty() && chunks[0].text.startsWith("---")) 1 else 0

    /** 有没有「正文里的光标」——插图面板据此决定按钮写「光标处」还是「正文末尾」 */
    val hasCaret = chunks.indexOfFirst { it.id == focusedChunkId } >= frontmatterChunks()

    /** 一次插入的落点：插进哪一块，光标前后各是什么 */
    fun caretSpot(): InsertSpot? {
        if (chunks.isEmpty()) return null
        val fm = frontmatterChunks()
        val focused = chunks.indexOfFirst { it.id == focusedChunkId }
        if (focused < fm && chunks.size <= fm) {
            message = false to "这篇只有 frontmatter，先写点正文再插入"
            return null
        }
        // 没聚焦过、或光标停在 frontmatter 里：退到正文最后一块的行尾，绝不插到文件开头去
        val index = if (focused >= fm) focused else chunks.lastIndex
        val value = chunks[index].state.value
        val caret = if (focused >= fm) value.selection
        else androidx.compose.ui.text.TextRange(chunks[index].text.length)
        val start = minOf(caret.start, caret.end).coerceIn(0, value.text.length)
        val end = maxOf(caret.start, caret.end).coerceIn(0, value.text.length)
        val text = value.text
        return InsertSpot(index, text.substring(0, start), text.substring(end))
    }

    /**
     * 插到光标处：插在最后聚焦那块的光标处；没聚焦过（或光标停在 frontmatter 里）
     * 就退到正文最后一块的行尾——绝不插到 frontmatter 前面去。
     *
     * `block = true`（图片）让内容单独成行，前后缺换行就补一个，免得跟正文粘成一段；
     * `block = false`（站内链接）就地插入，光标停在链接末尾，接着就能继续写。
     */
    fun insertAtCaret(snippet: String, block: Boolean = true, done: String = "已插入，记得保存") {
        val spot = caretSpot() ?: return
        captureBase()
        var piece = snippet
        if (block) {
            if (spot.before.isNotEmpty() && !spot.before.endsWith("\n")) piece = "\n$piece"
            if (spot.after.isNotEmpty() && !spot.after.startsWith("\n")) piece = "$piece\n"
        }
        DocumentChunker.setText(
            chunks[spot.index],
            spot.before + piece + spot.after,
            (spot.before + piece).length
        )
        version++
        edited = true
        refreshFlags()
        focusRequest = spot.index
        message = true to done
    }

    /**
     * 插入内置片段（T4.4）：排版规则在 `SnippetStore.insertion` 里，块级片段按「前面空了几行」
     * 决定补几个换行，光标落在片段自己标的记号处（比如 `:::note` 的下一行）。
     */
    fun insertSnippet(item: SnippetItem) {
        val spot = caretSpot() ?: return
        captureBase()
        val insertion = SnippetStore.insertion(item, spot.before, spot.after)
        DocumentChunker.setText(
            chunks[spot.index],
            spot.before + insertion.text + spot.after,
            spot.before.length + insertion.caret
        )
        version++
        edited = true
        refreshFlags()
        focusRequest = spot.index
        message = true to "已插入「${item.title}」，记得保存"
    }

    handlers.onMergeBack = { chunk ->
        val index = indexOf(chunk)
        if (index > 0) mergeBack(index)
    }

    // ---- T4.5③ 跨块选区 ----
    val clipboard = LocalClipboardManager.current

    /** 点某一块：第一次点定起点，第二次点定终点（点同一块则是单块选区），第三次点重新开始 */
    fun tapBlock(index: Int) {
        val current = selection
        selection = when {
            current == null -> BlockRange(index, index)
            current.first == current.last && current.first != index -> BlockRange(current.first, index)
            else -> BlockRange(index, index)
        }
        if (!selecting) selecting = true
    }

    fun runSelectionAction(action: (String, String, List<BlockText>, BlockRange) -> String, note: String) {
        val range = selection ?: return
        val text = fullText()
        val blocks = blockTexts()
        // 选区动作是一次性的整体改写，直接落一步撤回（不能只记 pendingBase：
        // 这里会立刻清空它，等不到 700ms 的落栈时机，真机上就表现为「剪切完撤不回去」）
        history.record(text)
        historyTick++
        pendingBase = null
        val next = action(text, head, blocks, range)
        applyParsed(next)
        edited = true
        selection = null
        selecting = false
        message = true to note
    }

    /** 选区复制：把选中的几块正文（不含块间空行）放进剪贴板 */
    fun copySelection() {
        val range = selection ?: return
        val piece = DocumentEdits.slice(fullText(), head, blockTexts(), range)
        clipboard.setText(AnnotatedString(piece))
        message = true to "已复制 ${range.blockCount} 块、${piece.length} 字符"
        selection = null
        selecting = false
    }

    /** 选区剪切 = 复制 + 删除 */
    fun cutSelection() {
        val range = selection ?: return
        val piece = DocumentEdits.slice(fullText(), head, blockTexts(), range)
        clipboard.setText(AnnotatedString(piece))
        runSelectionAction(DocumentEdits::delete, "已剪切 ${range.blockCount} 块（${piece.length} 字符）")
    }

    /** 粘贴到选区：用剪贴板内容替换选中的几块，这也是「跨块粘贴」的入口 */
    fun pasteOverSelection() {
        val range = selection ?: return
        val insert = clipboard.getText()?.text ?: run {
            message = false to "剪贴板是空的"
            return
        }
        runSelectionAction({ text, head, blocks, r ->
            DocumentEdits.replace(text, head, blocks, r, insert.trimEnd('\n'))
        }, "已粘贴 ${insert.length} 字符（替换 ${range.blockCount} 块）")
    }

    val requestClose = {
        if (dirty && busy == null) confirmExit = true else onClose()
    }
    BackHandler(enabled = dirty && busy == null) { confirmExit = true }

    val textStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 14.sp,
        lineHeight = 22.sp,
        color = scheme.onSurface
    )

    Column(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.padding(horizontal = Dimens.screenPadding)) {
            Spacer(Modifier.height(18.dp))
            DeckTopBar(
                title = relPath.substringAfterLast('/'),
                subtitle = "${relPath.substringBeforeLast('/', "")} · ${charCount} 字符" +
                    (if (dirty) " · 未保存" else "") +
                    " · ${chunks.size} 块",
                onBack = requestClose
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PillButton(
                        text = "插图",
                        enabled = busy == null,
                        onClick = {
                            showImage = true
                            focusManager.clearFocus()
                            keyboard?.hide()
                        }
                    )
                    PillButton(
                        text = "链接",
                        enabled = busy == null,
                        onClick = {
                            showLink = true
                            focusManager.clearFocus()
                            keyboard?.hide()
                        }
                    )
                    PillButton(
                        text = if (showPreview) "编辑" else "预览",
                        selected = showPreview,
                        onClick = {
                            showPreview = !showPreview
                            if (showPreview) {
                                focusManager.clearFocus()
                                keyboard?.hide()
                            }
                        }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            // 动作多了，分两行摆：上行是写文章时最常按的，下行是查看 / 收尾。
            // 之前挤在一行横向滚动里，最右边的「返回」会被挤出屏幕。
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(
                    text = if (busy == "自动保存中") "自动保存中…" else "保存",
                    selected = dirty,
                    enabled = dirty && busy == null,
                    onClick = { save() }
                )
                PillButton(text = "撤回", enabled = canUndo && busy == null) { undo() }
                PillButton(text = "重做", enabled = canRedo && busy == null) { redo() }
                PillButton(
                    text = "选区",
                    selected = selecting,
                    enabled = busy == null,
                    onClick = {
                        selecting = !selecting
                        selection = null
                        if (selecting) {
                            focusManager.clearFocus()
                            keyboard?.hide()
                            message = true to "点一块定起点，再点另一块选到那里"
                        }
                    }
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(
                    text = "片段",
                    selected = showSnippet,
                    enabled = busy == null,
                    onClick = {
                        showSnippet = true
                        focusManager.clearFocus()
                        keyboard?.hide()
                    }
                )
                PillButton(text = "属性", enabled = busy == null) { showMeta = true }
                PillButton(text = "还原", enabled = dirty && busy == null) {
                    history.record(fullText())
                    historyTick++
                    applyParsed(original)
                    edited = false
                    selection = null
                    focusRequest = 0
                    message = true to "已还原到磁盘上的版本（可以继续用「撤回」找回）"
                }
                PillButton(
                    text = if (busy != null && busy != "自动保存中") "$busy…" else "返回",
                    enabled = busy == null,
                    onClick = requestClose
                )
            }
            val errorCount = issues.count { it.level == IssueLevel.Error }
            if (errorCount > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "⚠ $errorCount 项属性问题 · 自动保存已暂停，点「属性」查看；手动「保存」可以强行写入",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error
                )
            } else if (issues.isNotEmpty()) {
                // T3.3：站内链接体检这类提醒不拦保存，但也得让人看得见
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "⚠ ${issues.size} 条提醒（不拦保存），点「属性」查看",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )
            }
            message?.let { (ok, text) ->
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(Dimens.cardRadius),
                    color = if (ok) extra.accentSoft else scheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(
                        Dimens.hairline,
                        if (ok) extra.divider else scheme.error
                    )
                ) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ok) scheme.onSurface else scheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }
            if (selecting) {
                Spacer(Modifier.height(10.dp))
                val range = selection
                val picked = if (range == null) 0 else
                    DocumentEdits.slice(fullText(), head, blockTexts(), range).length
                Surface(
                    shape = RoundedCornerShape(Dimens.cardRadius),
                    color = extra.accentSoft,
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(Dimens.hairline, extra.divider)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                        Text(
                            text = if (range == null) "选区：点一块定起点，再点另一块选到那里"
                            else "已选第 ${range.first + 1}–${range.last + 1} 块（${range.blockCount} 块）· $picked 字符",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurface
                        )
                        Spacer(Modifier.height(8.dp))
                        // 五个动作一行放不下（「取消」会被切到屏幕外），拆成 3 + 2 两行
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton(text = "复制", enabled = range != null) { copySelection() }
                            PillButton(text = "剪切", enabled = range != null) { cutSelection() }
                            PillButton(text = "删除", enabled = range != null) {
                                if (range != null) {
                                    runSelectionAction(DocumentEdits::delete, "已删除 ${range.blockCount} 块")
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton(text = "粘贴替换", enabled = range != null) { pasteOverSelection() }
                            PillButton(text = "取消") {
                                selecting = false
                                selection = null
                            }
                        }
                    }
                }
            }
            if (hasHugeChunk) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "有一段超过 6000 字符：这一段仍是整段排版，输入会略迟滞，建议段内多加空行。",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        Box(modifier = Modifier.weight(1f).padding(horizontal = Dimens.screenPadding)) {
            if (showPreview) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "离线近似预览",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary
                        )
                        Spacer(Modifier.weight(1f))
                        PillButton(
                            text = "真机预览",
                            enabled = busy == null,
                            onClick = { openRealPreview() }
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        val attempt = cipherAttempt
                        when {
                            // 密文产物：解开了才交给 WebView，别把 base64 当正文渲染
                            isCipherFile && attempt is CipherText.Attempt.Ok ->
                                DeckCard(modifier = Modifier.fillMaxSize(), padding = 0.dp) {
                                    PreviewPane(
                                        markdown = attempt.html,
                                        modifier = Modifier.fillMaxSize(),
                                        html = true
                                    )
                                }
                            isCipherFile -> DeckCard(modifier = Modifier.fillMaxSize()) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = "密文预览",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = scheme.onSurface
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = if (decrypting) {
                                            "正在用设置里的口令解密…"
                                        } else {
                                            (attempt as? CipherText.Attempt.Failed)?.reason
                                                ?: "还没解开这份密文。"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (decrypting) extra.textSecondary else scheme.error
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PillButton(
                                            text = "重试设置里的口令",
                                            enabled = !decrypting,
                                            onClick = {
                                                scope.launch {
                                                    decryptCipher(
                                                        AppConfig.secretPassword(context),
                                                        fromKeyring = true
                                                    )
                                                }
                                            }
                                        )
                                        PillButton(
                                            text = "输入这篇的密码",
                                            enabled = !decrypting,
                                            onClick = { askSecret = true }
                                        )
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = "解密只在预览里显示，不会写回文件；正文的密文版本是构建脚本的产物，改它没有意义。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extra.textSecondary
                                    )
                                }
                            }
                            else -> DeckCard(modifier = Modifier.fillMaxSize(), padding = 0.dp) {
                                PreviewPane(
                                    markdown = DocumentChunker.join(head, chunks, tail),
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            } else {
                DeckCard(modifier = Modifier.fillMaxSize(), padding = 0.dp) {
                    if (!loaded) {
                    Text(
                        text = "读取中…",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary,
                        modifier = Modifier.padding(14.dp)
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(
                            count = chunks.size,
                            key = { index -> chunks[index].id }
                        ) { index ->
                            ChunkField(
                                chunk = chunks[index],
                                index = index,
                                flags = flags.getOrElse(index) { ChunkFlags() },
                                isFirst = index == 0,
                                handlers = handlers,
                                highlighter = highlighter,
                                focusRequest = focusRequest,
                                onFocusTaken = { focusRequest = null },
                                textStyle = textStyle,
                                cursorColor = scheme.primary,
                                selecting = selecting,
                                inSelection = selection?.let { index in it.first..it.last } == true,
                                onSelectTap = { tapBlock(index) }
                            )
                        }
                    }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    if (showImage) {
        ImageInsertSheet(
            relPath = relPath,
            atCaret = hasCaret,
            onDismiss = { showImage = false },
            onInserted = { snippet ->
                showImage = false
                insertAtCaret(snippet)
            }
        )
    }

    if (showLink) {
        LinkInsertSheet(
            relPath = relPath,
            onDismiss = { showLink = false },
            onInserted = { snippet ->
                showLink = false
                insertAtCaret(snippet, block = false, done = "站内链接已插入，记得保存")
            }
        )
    }

    if (showSnippet) {
        SnippetSheet(
            onDismiss = { showSnippet = false },
            onInserted = { item ->
                showSnippet = false
                insertSnippet(item)
            }
        )
    }

    if (showMeta) {
        PostMetaSheet(
            text = DocumentChunker.join(head, chunks, tail),
            relPath = relPath,
            onDismiss = { showMeta = false },
            onApply = { newText ->
                captureBase()
                showMeta = false
                applyParsed(newText)
                edited = true
                issues = PostValidator.validate(newText, relPath, File(AppConfig.repoPath(context)))
                message = null
            }
        )
    }

    saveIssues?.let { list ->
        AlertDialog(
            onDismissRequest = { saveIssues = null },
            title = { Text("保存前有 " + list.size + " 项问题", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column {
                    list.forEach { issue ->
                        Text("· " + issue.message, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(6.dp))
                    }
                    Text(
                        "有的会让构建直接失败，有的会让这篇被加密脚本跳过（线上不出现）；可以先修，也可以先存下来稍后再改。",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val text = DocumentChunker.join(head, chunks, tail)
                    saveIssues = null
                    writeBack(text)
                }) {
                    Text("仍然保存", color = scheme.error)
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { saveIssues = null }) { Text("取消") }
                    if (list.any { it.fixable }) {
                        TextButton(onClick = {
                            val text = DocumentChunker.join(head, chunks, tail)
                            val (fixed, rest) = PostValidator.applyAllFixes(text, relPath)
                            applyParsed(fixed)
                            edited = true
                            issues = rest
                            saveIssues = null
                            if (rest.none { it.level == IssueLevel.Error }) {
                                writeBack(fixed)
                            } else {
                                message = false to "还有 " + rest.count { it.level == IssueLevel.Error } + " 项问题需要手动改"
                            }
                        }) {
                            Text("修复并保存")
                        }
                    }
                }
            }
        )
    }

    if (askSecret) {
        DeckInputDialog(
            title = "输入这篇的密码",
            fields = listOf(DialogField(label = "阅读密码", secret = true)),
            confirmText = "解密",
            hint = "只是这次试一下，不会保存。想以后进预览就能看，去设置页把加密口令填成这一份。",
            onDismiss = { askSecret = false },
            onConfirm = { values ->
                askSecret = false
                scope.launch { decryptCipher(values.firstOrNull(), fromKeyring = false) }
            }
        )
    }

    if (confirmExit) {
        DeckConfirmDialog(
            title = "放弃未保存的改动？",
            message = "这一篇还有改动没写回文件，返回后这些改动会丢失。",
            confirmText = "放弃改动",
            danger = true,
            onDismiss = { confirmExit = false },
            onConfirm = {
                confirmExit = false
                onClose()
            }
        )
    }
}

@Composable
private fun ChunkField(
    chunk: Chunk,
    index: Int,
    flags: ChunkFlags,
    isFirst: Boolean,
    handlers: ChunkHandlers,
    highlighter: MarkdownHighlighter,
    focusRequest: Int?,
    onFocusTaken: () -> Unit,
    textStyle: TextStyle,
    cursorColor: Color,
    selecting: Boolean = false,
    inSelection: Boolean = false,
    onSelectTap: () -> Unit = {}
) {
    val focusRequester: FocusRequester = chunk.focus
    val transform = remember(highlighter, flags, isFirst) {
        highlighter.asTransform(
            getFocusOffset = { chunk.state.value.selection.start },
            inFence = flags.inFence,
            inFrontmatter = flags.inFrontmatter,
            allowFrontmatter = isFirst
        )
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        BasicTextField(
            value = chunk.state.value,
            onValueChange = { handlers.onValueChange(chunk, it) },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onFocusChanged { if (it.isFocused) handlers.onFocused(chunk) }
                .onPreviewKeyEvent { event ->
                    val selection = chunk.state.value.selection
                    val atStart = selection.collapsed && selection.start == 0
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Backspace && atStart && index > 0) {
                        handlers.onMergeBack(chunk)
                        true
                    } else {
                        false
                    }
                },
            textStyle = textStyle,
            cursorBrush = SolidColor(cursorColor),
            visualTransformation = transform,
            // 选区模式下把输入框变成只读：这一层下面是可点的色块，点它选块而不是把光标塞进去
            readOnly = selecting
        )

        if (selecting) {
            // 选区盖层：半透明底色 + 整块可点，点一下把这块纳入 / 收尾选区。
            // 必须用 matchParentSize()：这里在 LazyColumn 里，高度上限是无限，
            // fillMaxSize() 的 fillMaxHeight 会被忽略，盖层高度算成 0，点哪儿都没反应。
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        if (inSelection) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        else Color.Transparent
                    )
                    .clickable { onSelectTap() }
            )
        }
    }

    LaunchedEffect(focusRequest) {
        if (focusRequest == index) {
            focusRequester.requestFocus()
            onFocusTaken()
        }
    }
}