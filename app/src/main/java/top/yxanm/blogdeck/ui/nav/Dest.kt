package top.yxanm.blogdeck.ui.nav

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 底部导航的四个常驻页签，加上两个覆盖在当前页签之上的独立页面。
 * 骨架阶段用枚举 + 状态切换，等真正需要返回栈和深链时再换成 Navigation-Compose。
 */
enum class Dest(
    val label: String?,
    val icon: ImageVector?
) {
    HOME("面板", Icons.Filled.Home),
    POSTS("文章", Icons.Filled.List),
    REPO("仓库", Icons.Filled.Share),
    SETTINGS("设置", Icons.Filled.Settings),

    /** 新建文章向导，从底部中间按钮进入 */
    NEW_POST(null, null),

    /** 本地构建与日志，从面板或仓库页进入 */
    BUILD(null, null),

    /** 关于页 Markdown 编辑，从设置页「站点」进入 */
    ABOUT(null, null),

    /** 文章编辑器，从文章列表或面板「最近编辑」进入 */
    EDITOR(null, null);

    val isTab: Boolean get() = icon != null

    companion object {
        val tabs = listOf(HOME, POSTS, REPO, SETTINGS)
    }
}