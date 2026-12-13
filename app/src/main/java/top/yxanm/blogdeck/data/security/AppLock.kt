package top.yxanm.blogdeck.data.security

/**
 * 应用锁的判定规则，纯函数，便于在 JVM 上把「冷启动 / 切后台多久 / 关闭」这些分支全测一遍。
 *
 * 只回答一个问题：现在该不该挡在锁屏后面。真正的解锁交给 [DeviceLock]（指纹或设备密码）。
 */
object AppLock {

    const val GRACE_IMMEDIATE = 0L
    const val GRACE_30S = 30_000L
    const val GRACE_1MIN = 60_000L
    const val GRACE_5MIN = 300_000L

    val GRACE_OPTIONS = listOf(GRACE_IMMEDIATE, GRACE_30S, GRACE_1MIN, GRACE_5MIN)

    fun graceLabel(graceMillis: Long): String = when (graceMillis) {
        GRACE_IMMEDIATE -> "立即"
        GRACE_30S -> "30 秒"
        GRACE_1MIN -> "1 分钟"
        GRACE_5MIN -> "5 分钟"
        else -> "${graceMillis / 1000} 秒"
    }

    /**
     * @param enabled 用户在设置里打开了应用锁
     * @param lastUnlockAt 上次解锁成功的时刻；0 表示本次进程还没解锁过
     * @param leftAt 上次离开前台的时刻；0 表示还没离开过
     * @param now 现在
     * @param graceMillis 离开多久以内回来不重锁
     */
    fun isLocked(
        enabled: Boolean,
        lastUnlockAt: Long,
        leftAt: Long,
        now: Long,
        graceMillis: Long
    ): Boolean {
        if (!enabled) return false
        if (lastUnlockAt <= 0L) return true
        if (leftAt <= 0L) return false
        val away = now - leftAt
        // 时钟被往回拨时 away 会是负数：当作刚离开，按宽限处理，别把用户锁在外面
        return away > graceMillis
    }

    /** 锁屏页副标题：把「为什么现在要解锁」说清楚 */
    fun reason(enabled: Boolean, lastUnlockAt: Long, leftAt: Long, now: Long, graceMillis: Long): String =
        when {
            !enabled -> "应用锁未开启"
            lastUnlockAt <= 0L -> "冷启动后需要先解锁"
            leftAt <= 0L -> ""
            else -> "离开超过 ${graceLabel(graceMillis)}（实际 ${(now - leftAt) / 1000} 秒）"
        }
}

/**
 * 本进程内的解锁状态。
 *
 * 故意放在内存里、不进 SharedPreferences/rememberSaveable：
 * - 旋转屏幕重建 Activity 不该重新锁（所以不能是 remember）；
 * - 进程被系统杀掉后再回来应该重新锁（所以不能落盘）。
 */
object AppLockSession {

    /** 上次解锁成功时刻；0 = 本次进程还没解锁过 */
    var lastUnlockAt: Long = 0L

    /** 上次离开前台的时刻；0 = 还没离开过 */
    var leftAt: Long = 0L

    fun markUnlocked(now: Long = System.currentTimeMillis()) {
        lastUnlockAt = now
        leftAt = 0L
    }

    fun markLeft(now: Long = System.currentTimeMillis()) {
        leftAt = now
    }

    /** 设置页「现在锁定」用：回到界面时必定要解锁 */
    fun forceLock() {
        lastUnlockAt = 0L
        leftAt = 0L
    }
}