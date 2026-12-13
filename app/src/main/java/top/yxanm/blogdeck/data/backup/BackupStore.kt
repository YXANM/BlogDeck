package top.yxanm.blogdeck.data.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.SecureRandom
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** 一份备份（主 zip）；`hasPrivate` 表示旁边有没有配套的加密明文包 */
data class BackupFile(
    val file: File,
    val atMillis: Long,
    val sizeBytes: Long,
    val hasPrivate: Boolean
) {
    val name: String get() = file.name
}

data class BackupCreated(
    val zip: File,
    val privateFile: File?,
    val files: Int,
    val bytes: Long,
    val skipped: Int,
    /** T4.3④：文本类走 deflate、已压缩媒体直存，各多少个 */
    val deflated: Int = 0,
    val stored: Int = 0
)

data class RestoreResult(val files: Int, val skipped: Int)

/** 备份包里的一个文件（T4.3①：先列表，再决定恢复哪个） */
data class BackupEntry(val path: String, val sizeBytes: Long)

/** T4.3③：恢复前自检结果 */
data class Inspection(
    val ok: Boolean,
    val entries: Int,
    val bytes: Long,
    val privatePresent: Boolean,
    val privateOk: Boolean?,
    val problems: List<String>
)

/**
 * 备份与恢复（T3.6）。
 *
 * 规则来自架构文档第 10 节：zip 到 `<仓库同级>/backups/blog-<yyyyMMdd-HHmmss>.zip`，
 * 排除 `node_modules`、`dist`、`.git`（再顺手排掉 `.astro`），保留最近 10 份；
 * `src/content/private-src/` 的明文**不进主 zip**，单独打成一个 AES-GCM 加密包。
 *
 * 全是普通文件 IO + JCE，不碰 Android API，所以能在 JVM 单测里跑真流程。
 */
object BackupStore {

    /** 不进主备份的东西 */
    val EXCLUDED = listOf(".git/", "node_modules/", "dist/", ".astro/", "src/content/private-src/")

    /**
     * 本来就是压缩格式的媒体直存（STORED），不再白花 CPU 压一遍；
     * 文本 / 代码 / 配置走 deflate。
     */
    private val STORED_EXT = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "avif", "heic", "heif", "bmp", "ico",
        "mp4", "mov", "m4v", "webm", "mkv", "avi",
        "mp3", "m4a", "aac", "flac", "ogg", "wav",
        "zip", "gz", "7z", "rar", "bz2", "xz",
        "pdf", "woff", "woff2", "ttf", "otf"
    )

    fun shouldStore(path: String): Boolean {
        val ext = path.substringAfterLast('.', "").lowercase()
        return ext in STORED_EXT
    }

    const val KEEP = 10
    const val PRIVATE_SUFFIX = "-private.bdk"
    private const val MAIN_PREFIX = "blog-"

    /** 备份目录：仓库同级的 `backups/`（真源是 /storage/emulated/0/BlogDeck/myblog → …/BlogDeck/backups） */
    fun dirFor(repo: File): File = File(repo.parentFile ?: repo, "backups")

    suspend fun create(repo: File, outDir: File, password: String?): Result<BackupCreated> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(repo.isDirectory) { "仓库目录不存在：${repo.absolutePath}" }
                outDir.mkdirs()
                val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                    .format(java.util.Date())
                val zip = File(outDir, "$MAIN_PREFIX$stamp.zip")
                val privateDir = File(repo, "src/content/private-src")

                var count = 0
                var skipped = 0
                var deflated = 0
                var stored = 0
                ZipOutputStream(zip.outputStream().buffered()).use { out ->
                    out.setLevel(Deflater.BEST_COMPRESSION)
                    repo.walkTopDown().forEach { f ->
                        if (!f.isFile) return@forEach
                        val rel = f.relativeTo(repo).invariantSeparatorsPath
                        if (EXCLUDED.any { rel.startsWith(it) }) {
                            skipped++
                            return@forEach
                        }
                        runCatching {
                            if (shouldStore(rel)) {
                                putStored(out, rel, f)
                                stored++
                            } else {
                                out.putNextEntry(ZipEntry(rel))
                                f.inputStream().use { it.copyTo(out) }
                                out.closeEntry()
                                deflated++
                            }
                            count++
                        }.onFailure { skipped++ }
                    }
                }

                val privateFiles = privateDir.listFiles()?.filter { it.isFile }.orEmpty()
                var privateOut: File? = null
                if (privateFiles.isNotEmpty() && !password.isNullOrEmpty()) {
                    val plain = File(outDir, "$MAIN_PREFIX$stamp-private.zip.tmp")
                    ZipOutputStream(plain.outputStream().buffered()).use { out ->
                        privateFiles.forEach { f ->
                            out.putNextEntry(ZipEntry("src/content/private-src/${f.name}"))
                            f.inputStream().use { it.copyTo(out) }
                            out.closeEntry()
                        }
                    }
                    val enc = BackupCrypto.encrypt(plain.readBytes(), password)
                    plain.delete()
                    privateOut = File(outDir, "$MAIN_PREFIX$stamp$PRIVATE_SUFFIX")
                    privateOut.writeBytes(enc)
                }

                runCatching { prune(outDir) }
                BackupCreated(zip, privateOut, count, zip.length(), skipped, deflated, stored)
            }
        }

    /** 直存：先算 CRC 与大小，再原样写进去（png / mp4 / zip 这类再压也不会小） */
    private fun putStored(out: ZipOutputStream, rel: String, f: File) {
        val crc = CRC32()
        var size = 0L
        f.inputStream().buffered().use { ins ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = ins.read(buf)
                if (n < 0) break
                crc.update(buf, 0, n)
                size += n
            }
        }
        val entry = ZipEntry(rel).apply {
            method = ZipEntry.STORED
            this.size = size
            compressedSize = size
            this.crc = crc.value
        }
        out.putNextEntry(entry)
        f.inputStream().buffered().use { it.copyTo(out) }
        out.closeEntry()
    }

    fun list(outDir: File): List<BackupFile> = runCatching {
        outDir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.startsWith(MAIN_PREFIX) && it.name.endsWith(".zip") }
            .map {
                BackupFile(
                    file = it,
                    atMillis = it.lastModified(),
                    sizeBytes = it.length(),
                    hasPrivate = privateFileOf(it).isFile
                )
            }
            .sortedByDescending { it.name }
    }.getOrDefault(emptyList())

    /** 只留最新 keep 份，配套的加密包一起删；返回删掉的文件名 */
    fun prune(outDir: File, keep: Int = KEEP): List<String> {
        val all = list(outDir)
        if (all.size <= keep) return emptyList()
        val removed = ArrayList<String>()
        all.drop(keep).forEach { old ->
            val priv = privateFileOf(old.file)
            if (priv.isFile && priv.delete()) removed += priv.name
            if (old.file.delete()) removed += old.name
        }
        return removed
    }

    fun privateFileOf(zip: File): File =
        File(zip.parentFile, zip.name.removeSuffix(".zip") + PRIVATE_SUFFIX)

    /** 把主 zip 解回仓库。已存在的同名文件会被覆盖；不会删除备份里没有的文件 */
    suspend fun restore(zip: File, repo: File): Result<RestoreResult> = withContext(Dispatchers.IO) {
        runCatching { unzipInto(zip, repo) }
    }

    /** 解加密的明文包（要先有口令） */
    suspend fun restorePrivate(
        privateFile: File,
        repo: File,
        password: String
    ): Result<RestoreResult> = withContext(Dispatchers.IO) {
        runCatching {
            val plain = BackupCrypto.decrypt(privateFile.readBytes(), password)
            val tmp = File.createTempFile("blogdeck-private", ".zip")
            try {
                tmp.writeBytes(plain)
                // 明文包的内容本来就在 private-src 下，这里不能按「排除项」把它挡掉
                unzipInto(tmp, repo, allowPrivate = true)
            } finally {
                tmp.delete()
            }
        }
    }

    /** 主 zip 里的文件清单（T4.3①）：按路径排序，目录不列 */
    fun entries(zip: File): List<BackupEntry> = runCatching {
        ZipFile(zip).use { zf ->
            zf.entries().asSequence()
                .filter { !it.isDirectory }
                .map { e ->
                    BackupEntry(
                        path = e.name.replace('\\', '/'),
                        sizeBytes = if (e.size >= 0) e.size else e.compressedSize.coerceAtLeast(0)
                    )
                }
                .sortedBy { it.path }
                .toList()
        }
    }.getOrDefault(emptyList())

    /**
     * 恢复前自检（T4.3③）：压缩包读不读得开、每个条目能不能完整解出（读完触发 CRC 校验）、
     * 有没有上跳路径或不该进备份的目录；配套 `.bdk` 有的话只看文件头是否完整。
     */
    fun inspect(zip: File, privateFile: File? = null): Inspection {
        val problems = ArrayList<String>()
        var count = 0
        var bytes = 0L
        if (!zip.isFile) {
            return Inspection(false, 0, 0, privateFile?.isFile == true, null, listOf("备份文件不存在：${zip.name}"))
        }
        try {
            ZipFile(zip).use { zf ->
                val all = zf.entries()
                while (all.hasMoreElements()) {
                    val entry = all.nextElement()
                    if (entry.isDirectory) continue
                    val rel = entry.name.replace('\\', '/')
                    if (rel.startsWith("/") || rel.split('/').any { it == ".." }) {
                        problems.add("有可疑路径：$rel")
                        continue
                    }
                    if (EXCLUDED.any { rel.startsWith(it) } && !rel.startsWith("src/content/private-src/")) {
                        problems.add("有不该进备份的目录：$rel")
                        continue
                    }
                    zf.getInputStream(entry).use { ins ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = ins.read(buf)
                            if (n < 0) break
                            bytes += n
                        }
                    }
                    count++
                }
            }
        } catch (t: Throwable) {
            problems.add("压缩包读不出来：${t.message ?: t::class.simpleName}（可能没拷贝完整）")
        }
        val privatePresent = privateFile?.isFile == true
        val privateOk = if (!privatePresent) null else runCatching {
            BackupCrypto.looksLikeEnvelope(privateFile!!.readBytes())
        }.getOrDefault(false)
        if (privateOk == false) problems.add("配套的明文包损坏：不是 .bdk 头或长度不够")
        if (count == 0 && problems.isEmpty()) problems.add("压缩包里没有文件")
        return Inspection(problems.isEmpty() && count > 0, count, bytes, privatePresent, privateOk, problems)
    }

    /** T4.3①：只把备份里的一个文件解回仓库；路径要严格匹配，能挡上跳与目录项 */
    suspend fun restoreEntry(zip: File, entryPath: String, repo: File): Result<RestoreResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rel = entryPath.replace('\\', '/').trimStart('/')
                require(rel.isNotEmpty()) { "文件名为空" }
                require(rel.split('/').none { it == ".." }) { "路径不安全：$entryPath" }
                require(EXCLUDED.none { rel.startsWith(it) }) { "这个目录不进备份，不能恢复：$rel" }
                ZipFile(zip).use { zf ->
                    val entry = zf.getEntry(rel) ?: throw IllegalStateException("备份里没有这个文件：$rel")
                    if (entry.isDirectory) throw IllegalStateException("这是目录，不是文件：$rel")
                    val target = File(repo, rel)
                    target.parentFile?.mkdirs()
                    zf.getInputStream(entry).use { ins ->
                        target.outputStream().buffered().use { ins.copyTo(it) }
                    }
                    RestoreResult(1, 0)
                }
            }
        }

    /**
     * T4.3②：读出备份里某个文件的文本用于对比；超过 [maxBytes] 或看着像二进制就返回 null，
     * 让 UI 说「这个文件不适合 diff」而不是塞一屏乱码。
     */
    fun readTextEntry(zip: File, entryPath: String, maxBytes: Int = 512 * 1024): String? = runCatching {
        ZipFile(zip).use { zf ->
            val entry = zf.getEntry(entryPath) ?: return@runCatching null
            if (entry.size > maxBytes) return@runCatching null
            val bytes = zf.getInputStream(entry).use { it.readBytes() }
            if (bytes.size > maxBytes) return@runCatching null
            if (bytes.any { it == 0.toByte() }) return@runCatching null
            String(bytes, Charsets.UTF_8)
        }
    }.getOrNull()

    private fun unzipInto(zip: File, dest: File, allowPrivate: Boolean = false): RestoreResult {
        var count = 0
        var skipped = 0
        ZipInputStream(zip.inputStream().buffered()).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val rel = entry.name.replace('\\', '/')
                // 备份包可能是从别处拷来的：绝对路径、上跳目录、被排除的目录一律不落盘
                val excluded = EXCLUDED.any { rel.startsWith(it) } &&
                    !(allowPrivate && rel.startsWith("src/content/private-src/"))
                val unsafe = rel.startsWith("/") || rel.split('/').any { it == ".." } || excluded
                if (entry.isDirectory || unsafe) {
                    skipped++
                    zis.closeEntry()
                    continue
                }
                val target = File(dest, rel)
                target.parentFile?.mkdirs()
                target.outputStream().buffered().use { out -> zis.copyTo(out) }
                zis.closeEntry()
                count++
            }
        }
        return RestoreResult(count, skipped)
    }
}

/**
 * 备份口令加密：PBKDF2(HMAC-SHA256, 100k) + AES-GCM。
 * 文件头 `BDK1` + 16 字节 salt + 12 字节 IV + 密文（GCM 自带 tag）。
 */
object BackupCrypto {

    private val MAGIC = byteArrayOf('B'.code.toByte(), 'D'.code.toByte(), 'K'.code.toByte(), '1'.code.toByte())
    private const val ITERATIONS = 100_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    fun encrypt(data: ByteArray, password: String): ByteArray {
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keyOf(password, salt))
        val body = cipher.doFinal(data)
        return MAGIC + salt + cipher.iv + body
    }

    /** 只看信封头与长度，不碰口令（T4.3③ 自检用） */
    fun looksLikeEnvelope(data: ByteArray): Boolean =
        data.size > MAGIC.size + SALT_BYTES + IV_BYTES &&
            data.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

    fun decrypt(data: ByteArray, password: String): ByteArray {
        require(data.size > MAGIC.size + SALT_BYTES + IV_BYTES) { "不是有效的加密备份文件" }
        require(data.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) { "不是有效的加密备份文件" }
        val salt = data.copyOfRange(MAGIC.size, MAGIC.size + SALT_BYTES)
        val iv = data.copyOfRange(MAGIC.size + SALT_BYTES, MAGIC.size + SALT_BYTES + IV_BYTES)
        val body = data.copyOfRange(MAGIC.size + SALT_BYTES + IV_BYTES, data.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keyOf(password, salt), GCMParameterSpec(TAG_BITS, iv))
        return runCatching { cipher.doFinal(body) }
            .getOrElse { throw IllegalStateException("口令不对，或者文件已损坏") }
    }

    private fun keyOf(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)
        val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(raw, "AES")
    }
}