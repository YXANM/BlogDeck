package top.yxanm.blogdeck.ui.screen.home

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yxanm.blogdeck.data.cloudflare.CloudflarePages
import top.yxanm.blogdeck.data.cloudflare.CloudflarePagesClient
import top.yxanm.blogdeck.data.cloudflare.CloudflarePagesConfig
import top.yxanm.blogdeck.data.cloudflare.PagesDeployment
import top.yxanm.blogdeck.data.cloudflare.PagesLogLine
import top.yxanm.blogdeck.data.prefs.AppConfig
import top.yxanm.blogdeck.ui.components.DeckCard
import top.yxanm.blogdeck.ui.components.DeckDivider
import top.yxanm.blogdeck.ui.components.PillButton
import top.yxanm.blogdeck.ui.theme.DeckTheme

private sealed interface DeploymentUi {
    data object Unconfigured : DeploymentUi
    data object Loading : DeploymentUi
    data object Empty : DeploymentUi
    data class Ready(val deployment: PagesDeployment) : DeploymentUi
    data class Error(val message: String) : DeploymentUi
}

/**
 * 面板上的部署状态卡（T5.1）：只读 Cloudflare Pages 的最近一次生产部署。
 * 查询是显式动作（进面板 / 点刷新），失败只影响这张卡，不影响文章与构建。
 */
@Composable
fun DeploymentCard(
    refreshKey: Any,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val client = remember { CloudflarePagesClient() }
    val extra = DeckTheme.extra

    var state by remember { mutableStateOf<DeploymentUi>(DeploymentUi.Loading) }
    var manualRefresh by remember { mutableIntStateOf(0) }
    var showLogs by remember { mutableStateOf(false) }
    var logs by remember { mutableStateOf<List<PagesLogLine>>(emptyList()) }
    var logsError by remember { mutableStateOf<String?>(null) }
    var logsLoading by remember { mutableStateOf(false) }

    fun configNow(): CloudflarePagesConfig? {
        val account = AppConfig.cloudflareAccountId(context)
        val project = AppConfig.cloudflareProjectName(context)
        val token = AppConfig.cloudflareToken(context)
        if (account.isBlank() || project.isBlank() || token.isNullOrBlank()) return null
        return CloudflarePagesConfig(account, project, token)
    }

    LaunchedEffect(refreshKey, manualRefresh) {
        val config = configNow()
        if (config == null) {
            state = DeploymentUi.Unconfigured
            return@LaunchedEffect
        }
        if (state !is DeploymentUi.Ready) state = DeploymentUi.Loading
        state = withContext(Dispatchers.IO) {
            client.latestProduction(config).fold(
                onSuccess = { deployment ->
                    if (deployment == null) DeploymentUi.Empty else DeploymentUi.Ready(deployment)
                },
                onFailure = { DeploymentUi.Error(it.message ?: "查询失败") }
            )
        }
    }

    fun openDashboard(deploymentId: String) {
        val project = AppConfig.cloudflareProjectName(context)
        if (project.isBlank() || deploymentId.isBlank()) return
        val url = CloudflarePages.dashboardUrl(project, deploymentId)
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun loadLogs(deploymentId: String) {
        if (logsLoading) return
        val config = configNow()
        if (config == null) {
            logsError = "Cloudflare 配置不完整"
            return
        }
        logsLoading = true
        logsError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { client.logs(config, deploymentId) }
            result.fold(
                onSuccess = {
                    logs = it.takeLast(40)
                    showLogs = true
                },
                onFailure = { logsError = it.message ?: "日志读取失败" }
            )
            logsLoading = false
        }
    }

    val ready = state as? DeploymentUi.Ready
    DeckCard(
        onClick = ready?.let { { openDashboard(it.deployment.id) } }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Cloudflare 部署",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.size(3.dp))
                Text(
                    text = when (val current = state) {
                        DeploymentUi.Unconfigured -> "未配置：填账号 ID、项目名与 Pages 只读 Token"
                        DeploymentUi.Loading -> "正在查询最近一次生产部署…"
                        DeploymentUi.Empty -> "还没有生产部署"
                        is DeploymentUi.Error -> "查询失败，点右侧重试"
                        is DeploymentUi.Ready -> deploymentLine(current.deployment)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            PillButton(
                text = if (state is DeploymentUi.Unconfigured) "去设置" else "刷新",
                enabled = state !is DeploymentUi.Loading,
                onClick = {
                    if (state is DeploymentUi.Unconfigured) onOpenSettings()
                    else {
                        logsError = null
                        showLogs = false
                        manualRefresh++
                    }
                }
            )
        }

        when (val current = state) {
            is DeploymentUi.Ready -> {
                val deployment = current.deployment
                Spacer(Modifier.size(10.dp))
                DeckDivider()
                Spacer(Modifier.size(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val (label, color) = statusOf(deployment, extra.success, extra.warning, extra.danger, extra.textSecondary)
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = color
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = deployment.commitShort,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = extra.textSecondary
                    )
                }
                Spacer(Modifier.size(3.dp))
                Text(
                    text = deployment.commitMessage.ifBlank { "（没有提交说明）" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    text = listOfNotNull(
                        deployment.branch.takeIf { it.isNotBlank() },
                        deployment.environment.takeIf { it.isNotBlank() },
                        durationText(deployment)
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = extra.textSecondary
                )

                if (deployment.state != PagesDeployment.State.BUILDING &&
                    deployment.state != PagesDeployment.State.SKIPPED
                ) {
                    Spacer(Modifier.size(6.dp))
                    PillButton(
                        text = when {
                            logsLoading -> "日志读取中…"
                            showLogs -> "收起日志"
                            else -> "查看构建日志"
                        },
                        onClick = {
                            if (showLogs) showLogs = false
                            else if (logs.isNotEmpty()) showLogs = true
                            else loadLogs(deployment.id)
                        }
                    )
                    if (showLogs) {
                        Spacer(Modifier.size(6.dp))
                        Text(
                            text = logs.takeLast(30).joinToString("\n") { it.line }.ifBlank { "（日志是空的）" },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp
                            ),
                            color = extra.textSecondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(extra.accentSoft, RoundedCornerShape(8.dp))
                                .padding(8.dp),
                            maxLines = 24,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    logsError?.let {
                        Spacer(Modifier.size(4.dp))
                        Text(it, style = MaterialTheme.typography.labelSmall, color = extra.danger)
                    }
                }

                Spacer(Modifier.size(6.dp))
                Text(
                    text = "点卡片打开 Cloudflare 部署详情",
                    style = MaterialTheme.typography.labelSmall,
                    color = extra.textSecondary
                )
            }

            is DeploymentUi.Error -> {
                Spacer(Modifier.size(8.dp))
                Text(
                    text = current.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.danger
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    text = "检查账号 ID / 项目名，以及 Token 是否只有 Pages: Read 权限。",
                    style = MaterialTheme.typography.labelSmall,
                    color = extra.textSecondary
                )
            }

            DeploymentUi.Unconfigured -> {
                Spacer(Modifier.size(8.dp))
                Text(
                    text = "设置后这里显示最近一次生产部署的状态、提交号与耗时；只在查询时访问 Cloudflare。",
                    style = MaterialTheme.typography.labelSmall,
                    color = extra.textSecondary
                )
            }

            DeploymentUi.Empty -> {
                Spacer(Modifier.size(8.dp))
                Text(
                    text = "Cloudflare 还没有这个项目的生产部署，推一次后再刷新。",
                    style = MaterialTheme.typography.labelSmall,
                    color = extra.textSecondary
                )
            }

            DeploymentUi.Loading -> Unit
        }
    }
}

private fun deploymentLine(deployment: PagesDeployment): String = buildString {
    append(
        when (deployment.state) {
            PagesDeployment.State.SUCCESS -> "最近一次生产部署 · 已生效"
            PagesDeployment.State.BUILDING -> "最近一次生产部署 · 进行中"
            PagesDeployment.State.FAILED -> "最近一次生产部署 · 失败"
            PagesDeployment.State.CANCELED -> "最近一次生产部署 · 已取消"
            PagesDeployment.State.SKIPPED -> "最近一次生产部署 · 已跳过"
            PagesDeployment.State.UNKNOWN -> "最近一次生产部署"
        }
    )
    append(" · ").append(deployment.commitShort)
}

private fun statusOf(
    deployment: PagesDeployment,
    success: androidx.compose.ui.graphics.Color,
    warning: androidx.compose.ui.graphics.Color,
    danger: androidx.compose.ui.graphics.Color,
    secondary: androidx.compose.ui.graphics.Color
): Pair<String, androidx.compose.ui.graphics.Color> = when (deployment.state) {
    PagesDeployment.State.SUCCESS -> "已部署 · 线上已生效" to success
    PagesDeployment.State.BUILDING -> "部署中 · ${stageLabel(deployment.stageName)}" to warning
    PagesDeployment.State.FAILED -> "部署失败 · ${stageLabel(deployment.stageName)}" to danger
    PagesDeployment.State.CANCELED -> "部署已取消 · ${stageLabel(deployment.stageName)}" to danger
    PagesDeployment.State.SKIPPED -> "部署已跳过" to secondary
    PagesDeployment.State.UNKNOWN -> "状态未知 · ${deployment.stageStatus.ifBlank { "—" }}" to secondary
}

private fun stageLabel(stage: String): String = when (stage) {
    "queued" -> "排队"
    "initialize" -> "初始化"
    "clone_repo" -> "拉代码"
    "build" -> "构建"
    "deploy" -> "发布"
    else -> stage.ifBlank { "未知阶段" }
}

private fun durationText(deployment: PagesDeployment): String? {
    val millis = deployment.durationMillis ?: if (deployment.state == PagesDeployment.State.BUILDING) {
        deployment.startedAtMillis?.let { (System.currentTimeMillis() - it).coerceAtLeast(0) }
    } else {
        null
    } ?: return null
    val seconds = millis / 1000
    val text = when {
        seconds < 60 -> "${seconds} 秒"
        seconds < 3600 -> "${seconds / 60} 分 ${seconds % 60} 秒"
        else -> "${seconds / 3600} 小时 ${(seconds % 3600) / 60} 分"
    }
    return if (deployment.state == PagesDeployment.State.BUILDING) "已跑 $text" else "耗时 $text"
}
