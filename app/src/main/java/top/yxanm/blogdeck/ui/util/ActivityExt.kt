package top.yxanm.blogdeck.ui.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

/** 从 Compose 的 `LocalContext` 往上翻出宿主 Activity；系统级解锁页需要它 */
fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}