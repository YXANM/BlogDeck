package top.yxanm.blogdeck.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import top.yxanm.blogdeck.data.post.PostIndex
import top.yxanm.blogdeck.data.post.PostScan
import top.yxanm.blogdeck.data.prefs.AppConfig
import java.io.File

class PostScanHolder(
    val scan: PostScan,
    val loading: Boolean,
    val refresh: () -> Unit
)

/**
 * 扫描文章目录。文件数不多（几十到几百），直接同步读也没问题，
 * 但仍然放 IO 线程，避免共享存储慢的时候卡住首帧。
 */
@Composable
fun rememberPostScan(refreshKey: Any = Unit): PostScanHolder {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var scan by remember { mutableStateOf(PostScan()) }
    var loading by remember { mutableStateOf(true) }

    fun load() {
        scope.launch {
            loading = true
            scan = PostIndex.scan(File(AppConfig.repoPath(context)))
            loading = false
        }
    }

    LaunchedEffect(refreshKey) { load() }

    return PostScanHolder(scan, loading) { load() }
}