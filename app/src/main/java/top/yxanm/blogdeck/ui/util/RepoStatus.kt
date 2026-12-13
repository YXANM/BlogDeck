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
import top.yxanm.blogdeck.data.prefs.AppConfig
import top.yxanm.blogdeck.git.GitRepo
import top.yxanm.blogdeck.git.RepoSnapshot
import java.io.File

class RepoStatusHolder(
    val snapshot: RepoSnapshot,
    val loading: Boolean,
    val refresh: () -> Unit
)

/**
 * 读仓库快照。JGit 的 status 在共享存储上要几百毫秒到几秒，所以异步加载并保留上一次结果，
 * 避免进页面先闪一下空态。
 *
 * 注意 path 每次刷新时才去读配置：克隆对话框可能把仓库换到别的目录，
 * 如果在这里 remember 死，克隆完页面还是指着老路径。
 */
@Composable
fun rememberRepoSnapshot(): RepoStatusHolder {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var snapshot by remember {
        mutableStateOf(RepoSnapshot(path = AppConfig.repoPath(context)))
    }
    var loading by remember { mutableStateOf(true) }

    fun load() {
        scope.launch {
            loading = true
            snapshot = GitRepo.snapshot(File(AppConfig.repoPath(context)))
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    return RepoStatusHolder(snapshot, loading) { load() }
}