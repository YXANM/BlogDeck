package top.yxanm.blogdeck.data.termux

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.Socket

/**
 * 真机预览（D5）：让 Termux 在工作区起 `astro dev`，APP 通过 127.0.0.1:4321
 * 打开站点真实路由。不是离线近似渲染，也不依赖线上部署。
 *
 * 启动分两步：先发 RUN_COMMAND，再轮询 TCP 端口。`astro dev` 首次启动要把
 * Astro 的虚拟模块编译一遍，通常 2–18s（真机冷启动约 10s，首次页面请求还要
 * 再等 16s 左右渲染）；给 60s 上限，超时把 preview.log 的最后一段带回界面，
 * 方便判断是缺依赖还是端口被占。
 */
object DevPreview {

    suspend fun start(context: Context): Result<Unit> {
        // 先把上一轮 dev server 停掉并等端口真正关闭。否则 startPreview 的
        // 命令还在路上，下面的轮询会连到「正在退出」的旧服务，误以为新服务
        // 已就绪，浏览器随后拿到 connection reset，表现就是一片空白。
        runCatching { TermuxEnv.stopPreview(context) }
        for (i in 1..10) {
            if (!withContext(Dispatchers.IO) { ping() }) break
            delay(300)
        }
        val sent = runCatching { TermuxEnv.startPreview(context) }.getOrDefault(false)
        if (!sent) {
            return Result.failure(IllegalStateException("无法启动 Termux：确认已安装 Termux 且允许后台运行"))
        }
        repeat(120) {
            delay(500)
            if (withContext(Dispatchers.IO) { ping() }) return Result.success(Unit)
        }
        return Result.failure(
            IllegalStateException(
                "60 秒内没等到 127.0.0.1:${TermuxEnv.PREVIEW_PORT}。\n" +
                    withContext(Dispatchers.IO) { tailLog() }
            )
        )
    }

    fun stop(context: Context) {
        runCatching { TermuxEnv.stopPreview(context) }
    }

    /**
     * 只做 TCP 握手，不请求页面：Astro 是首次请求时才编译路由，
     * 用 HTTP GET 探活会把「正在编译」误判成「服务没起来」。
     */
    private fun ping(): Boolean = runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", TermuxEnv.PREVIEW_PORT), 700)
        }
        true
    }.getOrDefault(false)

    private fun tailLog(): String = runCatching {
        val file = File(TermuxEnv.PREVIEW_LOG)
        if (!file.exists()) return "preview.log 还没生成：Termux 可能没收到命令。"
        RandomAccessFile(file, "r").use { raf ->
            val len = raf.length()
            val start = (len - 800).coerceAtLeast(0)
            raf.seek(start)
            val buf = ByteArray((len - start).toInt())
            raf.readFully(buf)
            String(buf, Charsets.UTF_8)
                .lines()
                .filter { it.isNotBlank() }
                .takeLast(8)
                .joinToString("\n")
                .take(500)
                .ifEmpty { "preview.log 是空的。" }
        }
    }.getOrElse { "读 preview.log 失败：${it.message}" }
}
