package top.yxanm.blogdeck.data.site

import java.io.File

/**
 * T5.2：网易云播放器的站点配置。
 *
 * 配置真源是博客仓库的 `src/config.ts`，不是 APP 的 SharedPreferences：
 * 只有写回仓库，构建、提交、推送之后线上才会变。APP 这边只做「读 → 校验 → 写回」，
 * 不缓存副本，避免设置页显示的和仓库里的两份配置各说各话。
 */
object SitePlayerConfig {

    const val REL_PATH = "src/config.ts"

    data class PlayerConfig(
        /** 是否在侧栏显示播放器；站点类型里是可选字段，缺省按 true */
        val enabled: Boolean = true,
        /** 网易云歌单 id；关闭播放器时允许留空 */
        val playlistId: String = "",
        /** 进入页面是否自动播放；浏览器通常会拦截，所以默认 false */
        val autoPlay: Boolean = false
    )

    private val blockRegex = Regex(
        pattern = """(?m)^export\s+const\s+musicPlayerConfig\s*:\s*MusicPlayerConfig\s*=\s*\{(.*?)^\};""",
        options = setOf(RegexOption.DOT_MATCHES_ALL)
    )
    private val idRegex = Regex("""(?m)^\s*id\s*:\s*(?:"([^"]*)"|'([^']*)'|(\d+))""")
    private val playlistIdRegex = Regex("""\d{5,20}""")

    /** 读不到文件 / 没找到配置块 / 没有 id 都返回失败，由 UI 明确提示，不静默用默认值糊过去。 */
    fun read(repoRoot: File): Result<PlayerConfig> = runCatching {
        val file = File(repoRoot, REL_PATH)
        if (!file.isFile) error("找不到 $REL_PATH")
        parse(file.readText())
    }

    fun parse(text: String): PlayerConfig {
        val block = blockRegex.find(text)?.groupValues?.get(1)
            ?: error("src/config.ts 里没找到 musicPlayerConfig")
        val idMatch = idRegex.find(block)
            ?: error("musicPlayerConfig 里没找到 id")
        val id = idMatch.groupValues.drop(1).firstOrNull { it.isNotEmpty() } ?: ""
        return PlayerConfig(
            enabled = boolField(block, "enable") ?: true,
            playlistId = id,
            autoPlay = boolField(block, "auto") ?: false
        )
    }

    /**
     * 写回时整块替换，保留文件其余部分（siteConfig / navBar / profile 等）。
     * `enable` 是 T5.2 新增的字段，旧仓库没有时也会补上。
     */
    fun write(repoRoot: File, config: PlayerConfig): Result<Unit> = runCatching {
        if (config.playlistId.isNotEmpty() && !isValidPlaylistId(config.playlistId)) {
            error("歌单 ID 应是 5–20 位数字")
        }
        val file = File(repoRoot, REL_PATH)
        if (!file.isFile) error("找不到 $REL_PATH")
        val text = file.readText()
        val match = blockRegex.find(text)
            ?: error("src/config.ts 里没找到 musicPlayerConfig")

        val escapedId = config.playlistId.replace("\\", "\\\\").replace("\"", "\\\"")
        val replacement = buildString {
            append("export const musicPlayerConfig: MusicPlayerConfig = {\n")
            append("\tenable: ${config.enabled}, // 是否在侧栏显示播放器\n")
            append("\tid: \"$escapedId\", // 网易云歌单 ID\n")
            append("\tauto: ${config.autoPlay}, // 进入页面是否自动播放（浏览器通常阻止）\n")
            append("};")
        }
        val updated = text.replaceRange(match.range, replacement)

        // 先写临时文件再换名，避免写到一半被系统杀掉留下半截 config.ts
        val tmp = File(file.parentFile, "${file.name}.bdk-tmp")
        tmp.writeText(updated)
        if (!tmp.renameTo(file)) {
            file.writeText(updated)
            tmp.delete()
        }
    }

    /** 允许直接粘歌单链接，也允许只填数字 id。 */
    fun normalizePlaylistId(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (isValidPlaylistId(trimmed)) return trimmed
        val fromUrl = Regex("""[?&#]id=(\d{5,20})""").find(trimmed)?.groupValues?.get(1)
        return fromUrl?.takeIf { isValidPlaylistId(it) }
    }

    fun isValidPlaylistId(raw: String): Boolean = playlistIdRegex.matches(raw.trim())

    private fun boolField(block: String, name: String): Boolean? {
        val regex = Regex("""(?m)^\s*${Regex.escape(name)}\s*:\s*(true|false)""")
        return regex.find(block)?.groupValues?.get(1)?.toBooleanStrictOrNull()
    }
}
