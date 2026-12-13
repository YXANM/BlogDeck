package top.yxanm.blogdeck.ui.util

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import top.yxanm.blogdeck.data.termux.TermuxState
import top.yxanm.blogdeck.data.termux.inspectTermux

/** 当前 Termux 状态 + 手动重查入口 */
class TermuxStatusHolder(
    val state: TermuxState,
    val refresh: () -> Unit
)

/**
 * 读取 Termux 可用状态，并在页面回到前台时自动重查。
 *
 * 必须有这个「回前台重查」：装 Termux、授予权限、开启文件访问都要跳到系统界面，
 * 用户回来时如果状态还停在旧值，界面上会一直显示「未就绪」。
 */
@Composable
fun rememberTermuxStatus(): TermuxStatusHolder {
    val context = LocalContext.current
    var state by remember { mutableStateOf(inspectTermux(context)) }

    val lifecycle = (context as? ComponentActivity)?.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) state = inspectTermux(context)
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }

    return TermuxStatusHolder(state) { state = inspectTermux(context) }
}