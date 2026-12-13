package top.yxanm.blogdeck.ui.screen.editor

import android.annotation.SuppressLint
import android.graphics.Color
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONObject

/**
 * 离线预览（T2.5）。
 *
 * 渲染器全在 APK 里：`assets/preview/` 下的 markdown-it + KaTeX + 自带小高亮器，
 * 断网照常渲染。WebView 只加载本地 asset，任何跳转都被拦掉，避免误触跑出 APP。
 *
 * 调用链：Kotlin 把整篇 markdown 拼成 JS 字符串 → `renderDoc()` → 渲染进 #doc。
 * 用 `JSONObject.quote` 做转义，比手写 replace 靠谱（换行、引号、反斜杠都能过）。
 *
 * `html = true` 时走 `renderHtml()`（T4.1③）：内容已经是渲染好的 HTML（本地解密得到的
 * 明文），不能再让 markdown-it 过一遍，否则整段标签会被转义成文本。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PreviewPane(markdown: String, modifier: Modifier = Modifier, html: Boolean = false) {
    var ready by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(ready, markdown, html) {
        val view = webView ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        val call = if (html) "window.renderHtml(" else "window.renderDoc("
        runCatching {
            view.evaluateJavascript(call + JSONObject.quote(markdown) + ")", null)
        }
    }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.allowFileAccess = true
                settings.allowContentAccess = true
                settings.domStorageEnabled = true
                settings.setSupportZoom(false)
                settings.builtInZoomControls = false
                setBackgroundColor(Color.parseColor("#F3F2F8"))
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        ready = true
                    }

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

                    @Deprecated("兼容旧 WebView")
                    override fun shouldOverrideUrlLoading(view: WebView, url: String) = true
                }
                loadUrl("file:///android_asset/preview/index.html")
                webView = this
            }
        }
    )
}