package top.yxanm.blogdeck.data.site

import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * 站点口径（T3.3）：`base`、`site`、`trailingSlash` 一律从仓库的 `astro.config.mjs` 读，
 * 不在代码里写死 "/"。换域名或以后挂到子路径（`base: "/blog"`）都不用改 APP。
 */
data class SiteConfig(
    val site: String?,
    /** 已规范化：一定以 `/` 开头且以 `/` 结尾，根路径就是 `/` */
    val base: String,
    val trailingSlash: Boolean,
    /** 配置来源，读不到时是 null，UI 用它说明「用的是默认口径」 */
    val from: String?
)

object SiteLinks {

    /**
     * 推送成功后「看部署」的落点。Cloudflare 控制台会按登录账号跳转；
     * 这里不写死账号 / 项目 ID，换账号或换 Pages 项目都不用改 APP。
     */
    const val CLOUDFLARE_PANEL = "https://dash.cloudflare.com/"

    private val siteRegex = Regex("""\bsite\s*:\s*["']([^"']+)["']""")
    private val baseRegex = Regex("""\bbase\s*:\s*["']([^"']*)["']""")
    private val trailingRegex = Regex("""\btrailingSlash\s*:\s*["']([^"']+)["']""")

    /** 读不到 `astro.config.mjs` 就退回 Fuwari 默认口径（根路径 + 结尾斜杠），不抛异常 */
    fun readConfig(root: File): SiteConfig {
        val text = runCatching { File(root, "astro.config.mjs").readText() }.getOrNull()
            ?: return SiteConfig(null, "/", true, null)
        return parse(text)
    }

    fun parse(text: String): SiteConfig {
        val site = siteRegex.find(text)?.groupValues?.get(1)?.trimEnd('/')
        val rawBase = baseRegex.find(text)?.groupValues?.get(1)
        val trailing = trailingRegex.find(text)?.groupValues?.get(1)
            ?.equals("never", ignoreCase = true) != true
        return SiteConfig(site, normalizeBase(rawBase), trailing, "astro.config.mjs")
    }

    fun normalizeBase(raw: String?): String {
        val trimmed = raw?.trim()?.trim('/') ?: ""
        return if (trimmed.isEmpty()) "/" else "/$trimmed/"
    }

    /**
     * 文章的 slug = Astro 的路由段：
     * `src/content/posts/<名>.md` → `<名>`；`src/content/posts/<目录>/index.md` → `<目录>`，
     * 再按 Astro（github-slugger）的规则归一化，见 [astroSlug]。
     */
    fun slugOf(relPath: String, isBundle: Boolean): String {
        val path = relPath.replace('\\', '/')
        val raw = if (isBundle) path.substringBeforeLast('/').substringAfterLast('/')
        else path.substringAfterLast('/').removeSuffix(".md")
        return astroSlug(raw)
    }

    /**
     * Astro 把文件名转成路由段的规则，用 7 个探针文章在真机上实证过（dist/posts 目录名）：
     * 转小写；空格 → `-`；`-` `_` 与文字/数字保留；其余标点符号（`（）` `？` `.` `+` `&` 等）全部删掉。
     * `zz Upper Case` → `zz-upper-case`、`zz（括号）` → `zz括号`、`zz.dot.1` → `zzdot1`、`zz_under score` → `zz_under-score`。
     */
    fun astroSlug(raw: String): String {
        val sb = StringBuilder(raw.length)
        raw.trim().lowercase().forEach { ch ->
            when {
                ch == ' ' -> sb.append('-')
                ch == '-' || ch == '_' -> sb.append(ch)
                ch.isLetterOrDigit() -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /** 站内路径：`/posts/<slug>/`（`base` 非根时自动加前缀） */
    fun postPath(config: SiteConfig, relPath: String, isBundle: Boolean): String {
        val slug = encodeSegment(slugOf(relPath, isBundle))
        val trail = if (config.trailingSlash) "/" else ""
        return config.base.trimEnd('/') + "/posts/" + slug + trail
    }

    fun postPath(config: SiteConfig, slug: String): String {
        val trail = if (config.trailingSlash) "/" else ""
        return config.base.trimEnd('/') + "/posts/" + encodeSegment(slug) + trail
    }

    /** 给「复制链接」用：`site` 没配就返回 null */
    fun absoluteUrl(config: SiteConfig, relPath: String, isBundle: Boolean): String? {
        val site = config.site ?: return null
        return site + postPath(config, relPath, isBundle)
    }

    /** 给「复制完整链接」用：把任意站内路径拼上域名，`site` 没配就返回 null */
    fun absoluteUrl(config: SiteConfig, path: String): String? {
        val site = config.site ?: return null
        val normalized = if (path.startsWith("/")) path else "/$path"
        return site + normalized
    }

    /**
     * 站内静态页路径：`pagePath(config, "about")` → `/about/`，`pagePath(config)` → `/`。
     * 结尾斜杠跟 `trailingSlash` 走，`base` 非根时自动加前缀。
     */
    fun pagePath(config: SiteConfig, vararg segments: String): String {
        val base = config.base.trimEnd('/')
        val rest = segments.filter { it.isNotBlank() }.joinToString("/") { it.trim('/') }
        val trail = if (config.trailingSlash) "/" else ""
        return when {
            rest.isEmpty() -> if (base.isEmpty()) "/" else "$base/"
            else -> "$base/$rest$trail"
        }
    }

    /**
     * 站点把「标签 / 分类」做成归档页的查询参数，不是独立路由
     * （`src/utils/url-utils.ts`：`getTagUrl` → `/archive/?tag=…`、`getCategoryUrl` → `/archive/?category=…`）。
     * 这里照抄同一口径，换主题时只要 [archiveFilterPath] 跟着改。
     */
    fun archiveFilterPath(config: SiteConfig, key: String, value: String): String {
        val archive = pagePath(config, "archive")
        val sep = if (archive.contains('?')) '&' else '?'
        return archive + sep + key + "=" + encodeQueryComponent(value)
    }

    /** `encodeURIComponent` 的口径：unreserved 之外只额外保留 `! ' ( ) *` */
    fun encodeQueryComponent(value: String): String {
        val sb = StringBuilder(value.length * 3)
        value.toByteArray(Charsets.UTF_8).forEach { byte ->
            val c = byte.toInt() and 0xFF
            val keep = (c in 'a'.code..'z'.code) || (c in 'A'.code..'Z'.code) ||
                (c in '0'.code..'9'.code) || c == '-'.code || c == '_'.code ||
                c == '.'.code || c == '~'.code || c == '!'.code || c == '\''.code ||
                c == '('.code || c == ')'.code || c == '*'.code
            if (keep) sb.append(c.toChar()) else sb.append('%').append("%02X".format(c))
        }
        return sb.toString()
    }

    fun markdownLink(label: String, path: String): String {
        val safeLabel = label.replace("[", "［").replace("]", "］").trim().ifEmpty { "链接" }
        return "[$safeLabel]($path)"
    }

    /**
     * 路径段百分号编码：只留 unreserved 字符，中文/空格/括号都编码。
     * GitHub Pages 与 Astro 产物里的目录名都是原始 UTF-8，编码后的链接一样能打开，
     * 但粘到别处（Obsidian、浏览器地址栏）不会因为空格断掉。
     */
    fun encodeSegment(segment: String): String {
        val sb = StringBuilder(segment.length * 3)
        segment.toByteArray(Charsets.UTF_8).forEach { byte ->
            val c = byte.toInt() and 0xFF
            val keep = (c in 'a'.code..'z'.code) || (c in 'A'.code..'Z'.code) ||
                (c in '0'.code..'9'.code) || c == '-'.code || c == '_'.code ||
                c == '.'.code || c == '~'.code
            if (keep) sb.append(c.toChar()) else sb.append('%').append("%02X".format(c))
        }
        return sb.toString()
    }

    fun decodeSegment(segment: String): String =
        runCatching { URLDecoder.decode(segment, "UTF-8") }.getOrDefault(segment)

    /**
     * 正文里的普通链接（不是图片、不是外链、不是锚点）。
     * 跳过 ``` 围栏与 `[//]:` 注释行，与 `PostImages.linksIn` 同一套扫描口径。
     */
    fun linksIn(body: String): List<String> {
        val result = ArrayList<String>()
        var inFence = false
        body.split('\n').forEach { line ->
            val trimmed = line.trimStart()
            if (trimmed.startsWith("```")) {
                inFence = !inFence
                return@forEach
            }
            if (inFence || trimmed.startsWith("[//]:")) return@forEach
            // 先摘掉图片，剩下的才是普通链接
            val withoutImages = line.replace(Regex("""!\[[^\]]*]\([^)]*\)"""), "")
            Regex("""(?<!!)\[[^\]]*]\(([^)\s]+)(?:\s+"[^"]*")?\)""").findAll(withoutImages).forEach {
                val href = it.groupValues[1]
                if (href.startsWith("http://") || href.startsWith("https://") ||
                    href.startsWith("mailto:") || href.startsWith("#") || href.startsWith("data:")
                ) return@forEach
                result.add(href)
            }
        }
        return result
    }

    /** 站内链接指向的 slug；不是站内文章链接就返回 null */
    fun slugOfLink(config: SiteConfig, href: String): String? {
        var path = href.substringBefore('#').substringBefore('?')
        val base = config.base.trimEnd('/')
        if (base.isNotEmpty()) {
            if (!path.startsWith("$base/")) return null
            path = path.removePrefix(base)
        }
        if (!path.startsWith("/posts/")) return null
        val rest = path.removePrefix("/posts/").trimEnd('/')
        if (rest.isEmpty() || rest.contains('/')) return null
        return decodeSegment(rest)
    }
}