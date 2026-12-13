package top.yxanm.blogdeck.data.setup

/**
 * 「换手机后重新走一遍」的检查表。
 *
 * 刻意只吃布尔值，不碰 Android API：设置页把真实状态读进来，这里只负责排序、算进度、给文案。
 * 顺序就是用户该点的顺序——先装 Termux，再授权，最后才填凭证，倒过来做会反复跳设置。
 */
data class SetupFacts(
    val termuxInstalled: Boolean = false,
    val runPermission: Boolean = false,
    val storageAccess: Boolean = false,
    val repoReady: Boolean = false,
    val hasToken: Boolean = false,
    val hasSecret: Boolean = false
)

enum class SetupStep(val title: String, val hint: String) {
    TERMUX("安装 Termux", "构建跑在 Termux 里，没装就只能编辑与推送"),
    RUN_PERMISSION("允许运行 Termux 命令", "Termux 的 RUN_COMMAND 需要显式授权"),
    STORAGE("授予所有文件访问", "仓库与日志都在共享存储，读写都靠它"),
    REPO("仓库就位", "本地目录里要有 .git 与 src/content/posts"),
    TOKEN("填写 GitHub PAT", "细粒度 token，只给该仓库 contents: write"),
    SECRET("设置加密口令", "私密备份与本地解密共用一份，至少 6 位")
}

data class SetupItem(val step: SetupStep, val done: Boolean) {
    val action: String get() = if (done) "已完成" else "去处理"
}

object SetupChecklist {

    fun evaluate(facts: SetupFacts): List<SetupItem> = listOf(
        SetupItem(SetupStep.TERMUX, facts.termuxInstalled),
        SetupItem(SetupStep.RUN_PERMISSION, facts.runPermission),
        SetupItem(SetupStep.STORAGE, facts.storageAccess),
        SetupItem(SetupStep.REPO, facts.repoReady),
        SetupItem(SetupStep.TOKEN, facts.hasToken),
        SetupItem(SetupStep.SECRET, facts.hasSecret)
    )

    fun pending(facts: SetupFacts): Int = evaluate(facts).count { !it.done }

    /** 卡片右上角那行字：全绿时不喊「6/6」，直接说可以干活了 */
    fun summary(facts: SetupFacts): String {
        val left = pending(facts)
        return if (left == 0) "全部就绪" else "$left 项待办"
    }

    fun firstPending(facts: SetupFacts): SetupStep? =
        evaluate(facts).firstOrNull { !it.done }?.step
}