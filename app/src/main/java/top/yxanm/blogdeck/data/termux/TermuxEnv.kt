package top.yxanm.blogdeck.data.termux

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.io.File

/**
 * Termux 调用层。
 *
 * 契约全部来自 Termux 的 RUN_COMMAND Intent（0.118 起稳定）：
 * - 目标组件 com.termux/com.termux.app.RunCommandService
 * - 调用方需在清单里声明 com.termux.permission.RUN_COMMAND
 * - Termux 侧需 allow-external-apps = true
 *
 * 这里只做「发命令 + 读日志」，不解析业务结果——业务结果由日志结束标记给出。
 */
object TermuxEnv {

    const val PACKAGE = "com.termux"
    private const val RUN_COMMAND_SERVICE = "com.termux.app.RunCommandService"
    private const val ACTION_RUN_COMMAND = "com.termux.RUN_COMMAND"

    private const val EXTRA_COMMAND_PATH = "com.termux.RUN_COMMAND_PATH"
    private const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
    private const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
    private const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
    private const val EXTRA_SESSION_ACTION = "com.termux.RUN_COMMAND_SESSION_ACTION"

    const val PERMISSION_RUN_COMMAND = "com.termux.permission.RUN_COMMAND"

    /** Termux 的固定前缀，bionic 原生环境，不走 proot */
    private const val PREFIX = "/data/data/com.termux/files/usr"
    private const val BASH = "$PREFIX/bin/bash"
    private const val TERMUX_HOME = "/data/data/com.termux/files/home"

    /** 与 build.sh 约定的目录，APP 与脚本共用同一份常量语义 */
    const val WORK_ROOT = "/storage/emulated/0/BlogDeck"
    const val BUILD_SCRIPT = "$WORK_ROOT/build.sh"
    const val PREVIEW_SCRIPT = "$WORK_ROOT/preview.sh"
    const val LOG_DIR = "$WORK_ROOT/logs"

    /** 每次运行的固定日志文件，APP 只 tail 这一个 */
    const val RUN_LOG = "$LOG_DIR/app-run.log"

    /** 真机预览的 dev server 日志与端口；APP 用 HTTP 轮询判断是否起来 */
    const val PREVIEW_LOG = "$LOG_DIR/preview.log"
    const val PREVIEW_PORT = 4321
    const val PREVIEW_BASE = "http://127.0.0.1:$PREVIEW_PORT"

    /** build.sh 正常结束由包装命令追加，用于判定退出码 */
    const val EXIT_MARKER = "__BLOGDECK_EXIT__"

    fun isInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PACKAGE, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    fun hasRunPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, PERMISSION_RUN_COMMAND) ==
            PackageManager.PERMISSION_GRANTED

    /** Android 11+ 需要「所有文件访问权限」才能直接读写共享存储里的仓库与日志 */
    fun hasAllFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }

    /**
     * 触发一次构建。
     *
     * 命令形状固定：bash build.sh > 固定日志 2>&1，结束后追加退出码标记。
     * 之所以把重定向写在命令里而不是让脚本自己管：APP 只需要认一个路径，
     * 且 `>` 会在启动瞬间清空上一轮日志。
     */
    fun startBuild(context: Context, tier: String = "safe"): Boolean {
        val command = "BLOGDECK_TIER=$tier $BASH $BUILD_SCRIPT > $RUN_LOG 2>&1; " +
            "echo \"$EXIT_MARKER\$?\" >> $RUN_LOG"
        return sendCommand(context, command)
    }

    /**
     * 真机预览：同步源码到工作区后在 127.0.0.1:4321 起 astro dev。
     * 脚本 exec 成 node 后保持前台运行，停止时由 [stopPreview] 发 pkill。
     */
    fun startPreview(context: Context): Boolean {
        val command = "$BASH $PREVIEW_SCRIPT > $LOG_DIR/preview-run.log 2>&1; " +
            "echo \"$EXIT_MARKER\$?\" >> $LOG_DIR/preview-run.log"
        return sendCommand(context, command)
    }

    fun stopPreview(context: Context) {
        sendCommand(
            context,
            "pkill -f 'astro dev.*--port $PREVIEW_PORT' >/dev/null 2>&1 || true; " +
                "rm -f $LOG_DIR/preview.pid"
        )
    }

    private fun sendCommand(context: Context, command: String): Boolean {
        val intent = Intent().apply {
            setClassName(PACKAGE, RUN_COMMAND_SERVICE)
            action = ACTION_RUN_COMMAND
            putExtra(EXTRA_COMMAND_PATH, BASH)
            putExtra(EXTRA_ARGUMENTS, arrayOf("-c", command))
            putExtra(EXTRA_WORKDIR, TERMUX_HOME)
            putExtra(EXTRA_BACKGROUND, true)
            // 0 = 结束后保留会话；后台执行时该值只影响 Termux 内部
            putExtra(EXTRA_SESSION_ACTION, "0")
        }
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    fun clearRunLog() {
        runCatching { File(RUN_LOG).delete() }
    }

    fun openAppDetails(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    // ---- 电池优化：长构建期间别被系统掐掉 ----

    /**
     * 是否已进电池优化白名单。
     *
     * 这里只看 BlogDeck 自己：OriginOS 还有一层「后台高耗电」是厂商自己的开关，
     * 没有公开 API 可读，只能在界面上把这句话写清楚让用户自己去点。
     */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean = runCatching {
        val pm = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        pm.isIgnoringBatteryOptimizations(context.packageName)
    }.getOrDefault(false)

    /**
     * 弹系统那句「是否允许后台不受限制」。
     *
     * 部分 ROM 不给 `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`（需要清单里声明同名权限），
     * 失败就退到电池优化列表页，再失败退到应用详情，保证任何机型都能点到下一步。
     */
    fun requestIgnoreBatteryOptimizations(context: Context) {
        val request = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(request) }.isSuccess) return

        val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(list) }.isSuccess) return

        openAppDetails(context)
    }

    fun openAllFilesAccess(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val intent = Intent(
            Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching { context.startActivity(intent) }.isSuccess
        if (!ok) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    /** 引导安装 Termux：优先走应用商店页，失败则回落到 GitHub 发布页 */
    fun openTermuxInstall(context: Context) {
        val market = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://details?id=$PACKAGE")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val web = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://f-droid.org/packages/com.termux/")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(market) }.isFailure) {
            runCatching { context.startActivity(web) }
        }
    }
}

/** 执行环境的三段式状态：装没装 → 有没有调用权限 → 能不能读写共享存储 */
enum class TermuxState {
    NOT_INSTALLED,
    NO_RUN_PERMISSION,
    NO_STORAGE_ACCESS,
    READY
}

fun inspectTermux(context: Context): TermuxState = when {
    !TermuxEnv.isInstalled(context) -> TermuxState.NOT_INSTALLED
    !TermuxEnv.hasRunPermission(context) -> TermuxState.NO_RUN_PERMISSION
    !TermuxEnv.hasAllFilesAccess() -> TermuxState.NO_STORAGE_ACCESS
    else -> TermuxState.READY
}