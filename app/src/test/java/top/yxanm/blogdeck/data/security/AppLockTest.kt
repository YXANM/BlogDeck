package top.yxanm.blogdeck.data.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test

/**
 * 应用锁判定：分支全在纯函数里，真机上「解锁成功」这一步没法自动化，
 * 至少把「什么情况下该挡」这半边钉死。
 */
class AppLockTest {

    private val now = 1_700_000_000_000L

    @After
    fun reset() {
        AppLockSession.forceLock()
    }

    @Test
    fun `没开锁就永远不挡`() {
        assertFalse(AppLock.isLocked(false, 0L, now - 999_999L, now, AppLock.GRACE_IMMEDIATE))
        assertFalse(AppLock.isLocked(false, now, now, now, AppLock.GRACE_5MIN))
    }

    @Test
    fun `开了锁没解锁过（冷启动）就挡`() {
        assertTrue(AppLock.isLocked(true, 0L, 0L, now, AppLock.GRACE_5MIN))
    }

    @Test
    fun `解锁后没离开过就一直放行`() {
        assertFalse(AppLock.isLocked(true, now, 0L, now + 3_600_000L, AppLock.GRACE_IMMEDIATE))
    }

    @Test
    fun `离开时间在宽限内放行、超过就挡`() {
        val left = now
        assertFalse(AppLock.isLocked(true, now, left, left + 59_000L, AppLock.GRACE_1MIN))
        // 边界：正好等于宽限不算超时
        assertFalse(AppLock.isLocked(true, now, left, left + 60_000L, AppLock.GRACE_1MIN))
        assertTrue(AppLock.isLocked(true, now, left, left + 60_001L, AppLock.GRACE_1MIN))
    }

    @Test
    fun `选「立即」时只要离开过就挡`() {
        assertTrue(AppLock.isLocked(true, now, now, now + 1L, AppLock.GRACE_IMMEDIATE))
        assertFalse(AppLock.isLocked(true, now, now, now, AppLock.GRACE_IMMEDIATE))
    }

    @Test
    fun `时钟回拨不把用户锁在外面`() {
        // now 比 leftAt 还早：away 是负数
        assertFalse(AppLock.isLocked(true, now, now, now - 120_000L, AppLock.GRACE_30S))
    }

    @Test
    fun `宽限档位的中文标签`() {
        assertEquals("立即", AppLock.graceLabel(AppLock.GRACE_IMMEDIATE))
        assertEquals("30 秒", AppLock.graceLabel(AppLock.GRACE_30S))
        assertEquals("1 分钟", AppLock.graceLabel(AppLock.GRACE_1MIN))
        assertEquals("5 分钟", AppLock.graceLabel(AppLock.GRACE_5MIN))
        assertEquals("45 秒", AppLock.graceLabel(45_000L))
        assertEquals(4, AppLock.GRACE_OPTIONS.size)
    }

    @Test
    fun `锁屏副标题说清原因`() {
        assertEquals("应用锁未开启", AppLock.reason(false, 0L, 0L, now, AppLock.GRACE_1MIN))
        assertEquals("冷启动后需要先解锁", AppLock.reason(true, 0L, 0L, now, AppLock.GRACE_1MIN))
        assertEquals("", AppLock.reason(true, now, 0L, now, AppLock.GRACE_1MIN))
        assertEquals(
            "离开超过 5 分钟（实际 600 秒）",
            AppLock.reason(true, now, now, now + 600_000L, AppLock.GRACE_5MIN)
        )
    }

    @Test
    fun `会话状态：解锁清空离开时刻、离开只记时刻、强制锁定回到冷启动`() {
        AppLockSession.markUnlocked(now)
        assertEquals(now, AppLockSession.lastUnlockAt)
        assertEquals(0L, AppLockSession.leftAt)

        AppLockSession.markLeft(now + 1_000L)
        assertEquals(now + 1_000L, AppLockSession.leftAt)

        AppLockSession.forceLock()
        assertEquals(0L, AppLockSession.lastUnlockAt)
        assertEquals(0L, AppLockSession.leftAt)
        assertTrue(AppLock.isLocked(true, AppLockSession.lastUnlockAt, AppLockSession.leftAt, now, AppLock.GRACE_5MIN))
    }
}