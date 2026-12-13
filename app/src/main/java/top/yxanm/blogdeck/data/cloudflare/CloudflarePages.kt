package top.yxanm.blogdeck.data.cloudflare

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.OffsetDateTime

/**
 * Cloudflare Pages 只读接入（T5.1）。
 *
 * 这里只碰三件事：账号 ID + 项目名 + Pages: Read 的 Token → 最近一次生产部署；
 * 失败时再按 deployment id 拉一段构建日志。所有网络调用都由调用方放到 IO 线程，
 * 本文件不依赖 Android，便于在 JVM 上喂假响应做单测。
 */
data class CloudflarePagesConfig(
    val accountId: String,
    val projectName: String,
    val token: String
) {
    val isComplete: Boolean
        get() = accountId.isNotBlank() && projectName.isNotBlank() && token.isNotBlank()
}

data class PagesDeployment(
    val id: String,
    val environment: String,
    val stageName: String,
    val stageStatus: String,
    val commitHash: String,
    val commitMessage: String,
    val branch: String,
    val createdAtMillis: Long?,
    val startedAtMillis: Long?,
    val endedAtMillis: Long?,
    val url: String,
    val isSkipped: Boolean,
    val skipReason: String?
) {
    enum class State { SUCCESS, BUILDING, FAILED, CANCELED, SKIPPED, UNKNOWN }

    val state: State
        get() = when {
            isSkipped -> State.SKIPPED
            stageStatus == "success" -> State.SUCCESS
            stageStatus == "failure" -> State.FAILED
            stageStatus == "canceled" -> State.CANCELED
            stageStatus == "active" || stageStatus == "idle" -> State.BUILDING
            else -> State.UNKNOWN
        }

    val commitShort: String
        get() = commitHash.take(7).ifBlank { "—" }

    /** 构建结束后才有意义；进行中由界面用开始时间算「已跑多久」 */
    val durationMillis: Long?
        get() {
            val start = startedAtMillis ?: createdAtMillis ?: return null
            val end = endedAtMillis ?: return null
            return (end - start).takeIf { it >= 0 }
        }
}

data class PagesLogLine(val timestamp: String?, val line: String)

data class HttpResponse(val code: Int, val body: String)

/** 便于单测注入假响应；生产默认走 [HttpUrlConnectionTransport]。 */
fun interface HttpTransport {
    fun get(url: String, headers: Map<String, String>): HttpResponse
}

object HttpUrlConnectionTransport : HttpTransport {
    override fun get(url: String, headers: Map<String, String>): HttpResponse {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            // API 正常不重定向；关掉，避免把 Authorization 带到别的 host
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "BlogDeck/1.0 (Android)")
            headers.forEach { (key, value) -> setRequestProperty(key, value) }
        }
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            HttpResponse(code, body)
        } finally {
            connection.disconnect()
        }
    }
}

class CloudflarePagesClient(
    private val transport: HttpTransport = HttpUrlConnectionTransport
) {

    fun latestProduction(config: CloudflarePagesConfig): Result<PagesDeployment?> {
        if (!config.isComplete) {
            return Result.failure(IllegalStateException("还没填 Cloudflare 账号 ID、项目名或 Token"))
        }
        val url = CloudflarePages.deploymentsUrl(config.accountId, config.projectName) +
            "?env=production&per_page=1"
        val response = runCatching {
            transport.get(url, authHeaders(config.token))
        }.getOrElse { error ->
            return Result.failure(IOException("连不上 Cloudflare：${error.message ?: "网络错误"}"))
        }
        if (response.code !in 200..299) {
            return Result.failure(
                IllegalStateException(CloudflarePages.errorMessage(response.body, response.code))
            )
        }
        return CloudflarePages.parseDeployments(response.body)
            .map { it.firstOrNull() }
    }

    fun logs(config: CloudflarePagesConfig, deploymentId: String): Result<List<PagesLogLine>> {
        if (!config.isComplete || deploymentId.isBlank()) {
            return Result.failure(IllegalStateException("缺少 Cloudflare 配置或部署 ID"))
        }
        val url = CloudflarePages.logsUrl(config.accountId, config.projectName, deploymentId)
        val response = runCatching {
            transport.get(url, authHeaders(config.token))
        }.getOrElse { error ->
            return Result.failure(IOException("连不上 Cloudflare：${error.message ?: "网络错误"}"))
        }
        if (response.code !in 200..299) {
            return Result.failure(
                IllegalStateException(CloudflarePages.errorMessage(response.body, response.code))
            )
        }
        return CloudflarePages.parseLogs(response.body)
    }

    private fun authHeaders(token: String) = mapOf("Authorization" to "Bearer $token")
}

object CloudflarePages {

    const val API_BASE = "https://api.cloudflare.com/client/v4"
    const val DASHBOARD = "https://dash.cloudflare.com"

    fun deploymentsUrl(accountId: String, projectName: String): String =
        "$API_BASE/accounts/$accountId/pages/projects/$projectName/deployments"

    fun logsUrl(accountId: String, projectName: String, deploymentId: String): String =
        "${deploymentsUrl(accountId, projectName)}/$deploymentId/history/logs"

    /**
     * 深链格式来自 Cloudflare 2022-11 的 changelog：
     * `?to=/:account/pages/view/:pages-project/:pages-deployment`。
     * 保留 `:account` 让控制台按当前账号解析，避免把账号 ID 拼错路径。
     */
    fun dashboardUrl(projectName: String, deploymentId: String): String =
        "$DASHBOARD/?to=/:account/pages/view/$projectName/$deploymentId"

    /** 允许直接粘控制台 URL 里那串 32 位十六进制，或带空格的复制结果 */
    fun normalizeAccountId(raw: String): String? {
        val found = Regex("[0-9a-fA-F]{32}").find(raw.trim())?.value
        return found?.lowercase()
    }

    fun normalizeProjectName(raw: String): String? {
        val value = raw.trim().lowercase()
        return value.takeIf { Regex("^[a-z0-9][a-z0-9-]*$").matches(it) }
    }

    fun parseDeployments(json: String): Result<List<PagesDeployment>> = runCatching {
        val root = JSONObject(json)
        ensureSuccess(root, json)
        val array = root.optJSONArray("result") ?: JSONArray()
        (0 until array.length()).map { index ->
            parseDeployment(array.getJSONObject(index))
        }
    }

    fun parseLogs(json: String): Result<List<PagesLogLine>> = runCatching {
        val root = JSONObject(json)
        ensureSuccess(root, json)
        val data = root.optJSONObject("result")?.optJSONArray("data") ?: JSONArray()
        (0 until data.length()).map { index ->
            val item = data.optJSONObject(index) ?: JSONObject()
            PagesLogLine(
                timestamp = item.optString("ts").takeIf { it.isNotBlank() },
                line = item.optString("line").orEmpty()
            )
        }
    }

    fun errorMessage(body: String?, code: Int): String {
        val message = runCatching {
            JSONObject(body.orEmpty())
                .optJSONArray("errors")
                ?.optJSONObject(0)
                ?.optString("message")
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()
        val hint = when (code) {
            401, 403 -> "Token 不对，或没有 Pages: Read 权限"
            404 -> "账号 ID 或项目名不对，或 Token 没权限看这个项目"
            429 -> "Cloudflare 限流，稍后再试"
            else -> null
        }
        return buildString {
            append("Cloudflare API ")
            if (code > 0) append("HTTP $code") else append("返回失败")
            if (!message.isNullOrBlank()) append("：").append(message)
            if (hint != null) append("（").append(hint).append("）")
        }
    }

    private fun ensureSuccess(root: JSONObject, raw: String) {
        if (root.optBoolean("success", false)) return
        val errors = root.optJSONArray("errors")
        val message = errors?.optJSONObject(0)?.optString("message")?.takeIf { it.isNotBlank() }
        throw IllegalStateException(errorMessage(raw, 0).let {
            if (message.isNullOrBlank()) it else "Cloudflare API 返回失败：$message"
        })
    }

    private fun parseDeployment(obj: JSONObject): PagesDeployment {
        val stage = obj.optJSONObject("latest_stage") ?: JSONObject()
        val metadata = obj.optJSONObject("deployment_trigger")
            ?.optJSONObject("metadata") ?: JSONObject()
        return PagesDeployment(
            id = obj.optString("id").orEmpty(),
            environment = obj.optString("environment").orEmpty(),
            stageName = stage.optString("name").orEmpty(),
            stageStatus = stage.optString("status").orEmpty(),
            commitHash = metadata.optString("commit_hash").orEmpty(),
            commitMessage = metadata.optString("commit_message").orEmpty().lineSequence().firstOrNull().orEmpty(),
            branch = metadata.optString("branch").orEmpty(),
            createdAtMillis = parseTime(obj.optString("created_on")),
            startedAtMillis = parseTime(stage.optString("started_on")) ?: parseTime(obj.optString("created_on")),
            endedAtMillis = parseTime(stage.optString("ended_on")),
            url = obj.optString("url").orEmpty(),
            isSkipped = obj.optBoolean("is_skipped", false),
            skipReason = obj.optString("skip_reason").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    private fun parseTime(value: String?): Long? {
        if (value.isNullOrBlank() || value == "null") return null
        return runCatching { Instant.parse(value).toEpochMilli() }
            .recoverCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }
            .getOrNull()
    }
}
