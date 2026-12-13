package top.yxanm.blogdeck.data.post

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * 插图落位与路径计算（T3.2）。
 *
 * 仓库里三种引用方式都真实存在（都在 `src/content/posts/` 下实测过）：
 * - 同目录：bundle 文章旁边放 `cover.jpg`，frontmatter 写 `image: "./cover.jpg"`；
 * - `src/assets/images/`：Astro 侧统一管理，bundle 里写 `../../../assets/images/pet.png`；
 * - `public/images/`：原样拷进站点根，引用写成 `/images/xxx.jpg`。
 *
 * 加密文章的明细源在 `private-src/`，构建时只产出 `posts/<名>.md` 密文，
 * 图片跟着明文放同目录会被漏掉，所以**强制**落到 `public/images/`（架构文档 D8）。
 */
enum class ImagePlacement(val label: String, val hint: String) {
    SameDir("文章同目录", "放在 .md 旁边，引用写 ./文件名"),
    SrcAssets("src/assets/images", "交给 Astro 统一管，引用写相对路径"),
    Public("public/images", "原样拷进站点根，引用写 /images/…")
}

/** 一次插图的结果，UI 拿它显示「写到哪、引用长什么样」 */
data class ImageImport(
    val displayName: String,
    val fileName: String,
    val link: String,
    val repoPath: String,
    val placement: ImagePlacement,
    val renamed: Boolean,
    val sizeBytes: Long
) {
    /** 插进正文的那一段 */
    fun markdown(alt: String? = null): String {
        val text = alt?.trim()?.takeIf { it.isNotEmpty() } ?: fileName.substringBeforeLast('.')
        return "![$text]($link)"
    }
}

object PostImages {

    private const val SRC_ASSETS_DIR = "src/assets/images"
    private const val PUBLIC_IMAGES_DIR = "public/images"

    private val knownExts = setOf("png", "jpg", "jpeg", "webp", "gif", "svg", "avif", "bmp")

    /** 明文源（构建时才会产出密文），图片不能跟它放同目录 */
    fun isPrivateSource(relPath: String): Boolean = relPath.contains("/private-src/")

    /** 加密文章的落位被钉死成 public/images */
    fun placementFor(relPath: String, chosen: ImagePlacement): ImagePlacement =
        if (isPrivateSource(relPath)) ImagePlacement.Public else chosen

    fun allowedPlacements(relPath: String): List<ImagePlacement> =
        if (isPrivateSource(relPath)) listOf(ImagePlacement.Public) else ImagePlacement.entries

    /** 目标目录（相对仓库根） */
    fun dirOf(relPath: String, placement: ImagePlacement): String = when (placement) {
        ImagePlacement.SameDir -> relPath.substringBeforeLast('/', "")
        ImagePlacement.SrcAssets -> SRC_ASSETS_DIR
        ImagePlacement.Public -> PUBLIC_IMAGES_DIR
    }

    /**
     * 引用文本里的路径。
     * - 同目录写 `./文件名`（Astro 按 md 所在目录解析）；
     * - assets 写从 md 目录出发的相对路径（bundle 比顶层多一级 `../`）；
     * - public 写站内绝对路径 `/images/文件名`，与 `base: "/"` 一致。
     */
    fun linkOf(relPath: String, placement: ImagePlacement, fileName: String): String = when (placement) {
        ImagePlacement.SameDir -> "./$fileName"
        ImagePlacement.SrcAssets -> relative(SRC_ASSETS_DIR, fileName, relPath.substringBeforeLast('/', ""))
        ImagePlacement.Public -> "/images/$fileName"
    }

    /** 从 `fromDir` 走到 `toDir/fileName` 的相对路径 */
    private fun relative(toDir: String, fileName: String, fromDir: String): String {
        val from = fromDir.split('/').filter { it.isNotEmpty() }
        val to = toDir.split('/').filter { it.isNotEmpty() }
        var common = 0
        while (common < from.size && common < to.size && from[common] == to[common]) common++
        val ups = List(from.size - common) { ".." }
        return (ups + to.drop(common) + fileName).joinToString("/")
    }

    fun fileOf(root: File, relPath: String, placement: ImagePlacement, fileName: String): File =
        File(File(root, dirOf(relPath, placement)), fileName)

    /**
     * 文件名清理：GitHub Pages 区分大小写、URL 里中文会被百分号编码，
     * 所以统一压成小写英文（中文原名给不出音译，退化成 `img-<时间>`）。
     */
    fun sanitizeName(displayName: String, fallbackExt: String): Pair<String, Boolean> {
        val rawExt = displayName.substringAfterLast('.', "").lowercase()
        val ext = if (rawExt in knownExts) rawExt else fallbackExt
        val stemRaw = if (rawExt in knownExts) displayName.dropLast(rawExt.length + 1) else displayName
        var stem = stemRaw.lowercase()
        stem = stem.replace(Regex("""[^a-z0-9\-_]+"""), "-")
        stem = stem.replace(Regex("""-{2,}"""), "-").trim('-', '_')
        if (stem.isEmpty()) {
            val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
            stem = "img-$stamp"
        }
        if (stem.length > 40) stem = stem.take(40).trim('-')
        val name = "$stem.$ext"
        return name to (name != displayName)
    }

    /** 同目录/同名已存在时给 `-2`、`-3`… */
    fun freeName(dir: File, fileName: String): String {
        if (!File(dir, fileName).exists()) return fileName
        val stem = fileName.substringBeforeLast('.')
        val ext = fileName.substringAfterLast('.', "")
        var index = 2
        while (index < 100) {
            val candidate = if (ext.isEmpty()) "$stem-$index" else "$stem-$index.$ext"
            if (!File(dir, candidate).exists()) return candidate
            index++
        }
        return "$stem-${System.currentTimeMillis() % 1000}" + if (ext.isEmpty()) "" else ".$ext"
    }

    /** 相册里那张图叫什么、多大 */
    fun queryMeta(context: Context, uri: Uri): Pair<String?, Long?> {
        var name: String? = null
        var size: Long? = null
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) name = cursor.getString(nameIndex)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                }
            }
        }
        return name to size
    }

    private fun extOfMime(mime: String?): String = when (mime?.lowercase()) {
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        "image/svg+xml" -> "svg"
        "image/avif" -> "avif"
        "image/bmp" -> "bmp"
        else -> "jpg"
    }

    /**
     * 把相册里的图拷进仓库；返回落盘名与引用路径。
     * 只做「复制」，不碰 markdown，正文插入由编辑器负责。
     */
    suspend fun import(
        context: Context,
        uri: Uri,
        root: File,
        relPath: String,
        chosen: ImagePlacement
    ): Result<ImageImport> = withContext(Dispatchers.IO) {
        runCatching {
            if (!root.isDirectory) error("仓库目录不存在：${root.absolutePath}")
            val placement = placementFor(relPath, chosen)
            val (display, size) = queryMeta(context, uri)
            val displayName = display?.takeIf { it.isNotBlank() }
                ?: ("photo-" + System.currentTimeMillis() + "." + extOfMime(context.contentResolver.getType(uri)))
            val (cleanName, renamed) = sanitizeName(displayName, extOfMime(context.contentResolver.getType(uri)))

            val dir = File(root, dirOf(relPath, placement))
            if (!dir.isDirectory && !dir.mkdirs()) error("建不了目录：${dir.absolutePath}")
            val fileName = freeName(dir, cleanName)
            val target = File(dir, fileName)

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            } ?: error("打不开这张图（权限或文件已被移走）")
            if (target.length() <= 0L) {
                target.delete()
                error("复制出来的文件是空的")
            }

            ImageImport(
                displayName = displayName,
                fileName = fileName,
                link = linkOf(relPath, placement, fileName),
                repoPath = dirOf(relPath, placement) + "/" + fileName,
                placement = placement,
                renamed = renamed || fileName != cleanName,
                sizeBytes = size ?: target.length()
            )
        }
    }

    /**
     * 正文里能找到的图片引用（跳过围栏代码、行内注释式引用）。
     * 校验器用它检查「这张图在仓库里到底存不存在」。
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
            if (inFence) return@forEach
            if (trimmed.startsWith("[//]:")) return@forEach
            Regex("""!\[[^\]]*]\(([^)\s]+)(?:\s+"[^"]*")?\)""").findAll(line).forEach {
                result.add(it.groupValues[1])
            }
        }
        return result
    }

    /** 引用指向的本地文件；外链 / data URI 返回 null */
    fun resolveLocal(root: File, relPath: String, link: String): File? {
        if (link.startsWith("http://") || link.startsWith("https://") || link.startsWith("data:")) return null
        if (link.startsWith("#")) return null
        return when {
            // 站内绝对路径 `/images/x.png` 对应仓库里的 public/images/x.png；
            // `/_astro/…` 是构建产物，仓库里没有源文件，交给构建去解析
            link.startsWith("/") -> if (link.startsWith("/_astro/")) null else File(root, "public" + link)
            else -> File(File(root, relPath.substringBeforeLast('/', "")), link)
        }
    }

    fun hasNonAsciiOrUpper(link: String): Boolean =
        link.any { it.code > 127 } || link.substringAfterLast('/').any { it.isUpperCase() }
}