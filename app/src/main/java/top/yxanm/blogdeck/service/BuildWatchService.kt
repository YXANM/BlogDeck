package top.yxanm.blogdeck.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yxanm.blogdeck.MainActivity
import top.yxanm.blogdeck.data.termux.TermuxEnv
import java.io.File
import java.io.RandomAccessFile

/**
 * 构建保活（D2 / §2.3）：APP 自己的 `dataSync` 前台服务 + `PARTIAL_WAKE_LOCK`。
 *
 * 只做三件事：把进程提到前台、拿住 CPU 唤醒锁、盯着 app-run.log 的退出标记。
 * 不解析构建结果、不重复 Termux 的 wake-lock；它只是防止 APP 在构建的
 * 70 秒里被系统冻结，日志与失败定位仍旧归 BuildScreen。
 *
 * 退出标记出现或 30 分钟上限到达就 stopSelf，避免保活服务变成常驻。
 */
class BuildWatchService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var watchJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("BlogDeck 正在构建")
            .setContentText("已持有唤醒锁，构建结束后自动停止")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, type)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BlogDeck:build").apply {
            setReferenceCounted(false)
            acquire(MAX_WATCH_MS)
        }
        watchJob = scope.launch { watch() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    private suspend fun watch() {
        val deadline = System.currentTimeMillis() + MAX_WATCH_MS
        while (System.currentTimeMillis() < deadline) {
            if (hasExitMarker()) {
                stopSelf()
                return
            }
            delay(1000)
        }
        stopSelf()
    }

    /** 只看 app-run.log 尾部 4KB：构建日志再长，退出标记也一定在最后一行 */
    private fun hasExitMarker(): Boolean = runCatching {
        val file = File(TermuxEnv.RUN_LOG)
        if (!file.exists()) return false
        RandomAccessFile(file, "r").use { raf ->
            val len = raf.length()
            val start = (len - 4096).coerceAtLeast(0)
            raf.seek(start)
            val buf = ByteArray((len - start).toInt())
            raf.readFully(buf)
            String(buf, Charsets.UTF_8).contains(TermuxEnv.EXIT_MARKER)
        }
    }.getOrDefault(false)

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "构建保活", NotificationManager.IMPORTANCE_LOW).apply {
                description = "构建期间保持 APP 前台与 CPU 唤醒，结束后自动消失"
                setShowBadge(false)
            }
        )
    }

    override fun onDestroy() {
        watchJob?.cancel()
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "blogdeck_build_watch"
        private const val NOTIFICATION_ID = 4101
        private const val MAX_WATCH_MS = 30 * 60 * 1000L

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, BuildWatchService::class.java)
                )
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, BuildWatchService::class.java)) }
        }
    }
}
