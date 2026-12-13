package top.yxanm.blogdeck.data.backup

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** T3.6 备份：排除项、轮转、恢复、明文加密 */
class BackupStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var repo: File
    private lateinit var out: File

    private fun makeRepo() {
        repo = File(tmp.root, "myblog").apply { mkdirs() }
        out = BackupStore.dirFor(repo)
        File(repo, "src/content/posts").mkdirs()
        File(repo, "src/content/private-src").mkdirs()
        File(repo, "src/content/posts/hello.md").writeText("# hello\n")
        File(repo, "astro.config.mjs").writeText("export default {}\n")
        File(repo, "src/content/private-src/secret.md").writeText("password: 1234\n不该入库\n")
        // 这些都不该进备份
        File(repo, ".git").mkdirs()
        File(repo, ".git/HEAD").writeText("ref: refs/heads/main\n")
        File(repo, "node_modules/pkg").mkdirs()
        File(repo, "node_modules/pkg/index.js").writeText("x\n")
        File(repo, "dist").mkdirs()
        File(repo, "dist/index.html").writeText("<html></html>")
    }

    @Test
    fun `备份排除 git 依赖 产物 与私密明文`() = runBlocking {
        makeRepo()
        val created = BackupStore.create(repo, out, password = "hunter22").getOrThrow()
        val names = zipNames(created.zip)
        assertTrue(names.contains("src/content/posts/hello.md"))
        assertTrue(names.contains("astro.config.mjs"))
        assertFalse(names.toString(), names.any { it.startsWith(".git/") })
        assertFalse(names.toString(), names.any { it.startsWith("node_modules/") })
        assertFalse(names.toString(), names.any { it.startsWith("dist/") })
        assertFalse(names.toString(), names.any { it.startsWith("src/content/private-src/") })
    }

    @Test
    fun `私密明文单独加密，包内不含明文`() = runBlocking {
        makeRepo()
        val created = BackupStore.create(repo, out, password = "hunter22").getOrThrow()
        val enc = created.privateFile!!
        assertTrue(enc.isFile)
        val raw = enc.readBytes()
        assertFalse(String(raw, Charsets.ISO_8859_1).contains("password"))
        // 能解开，且解出来的 zip 里是明文源
        val restored = BackupStore.restorePrivate(enc, repo, "hunter22").getOrThrow()
        assertEquals(1, restored.files)
        assertTrue(File(repo, "src/content/private-src/secret.md").exists())
    }

    @Test
    fun `没有口令时不生成明文包`() = runBlocking {
        makeRepo()
        val created = BackupStore.create(repo, out, password = null).getOrThrow()
        assertEquals(null, created.privateFile)
        assertTrue(BackupStore.list(out).single().hasPrivate.not())
    }

    @Test
    fun `只保留最近 10 份，旧的一份和它的明文包一起删`() = runBlocking {
        makeRepo()
        // 手工造 12 份旧备份（名字按时间递增，才能判断「最近」）
        repeat(12) { i ->
            val name = String.format("blog-20260101-%06d.zip", i)
            val f = File(out.apply { mkdirs() }, name)
            f.writeText("zip")
            File(out, name.removeSuffix(".zip") + BackupStore.PRIVATE_SUFFIX).writeText("enc")
        }
        assertEquals(12, BackupStore.list(out).size)
        BackupStore.prune(out, keep = 10)
        val left = BackupStore.list(out)
        assertEquals(10, left.size)
        assertEquals("blog-20260101-000011.zip", left.first().name)
        assertFalse(File(out, "blog-20260101-000000.zip").exists())
        assertFalse(File(out, "blog-20260101-000000-private.bdk").exists())
    }

    @Test
    fun `误删文章能从备份恢复回来`() = runBlocking {
        makeRepo()
        val created = BackupStore.create(repo, out, password = "hunter22").getOrThrow()
        val article = File(repo, "src/content/posts/hello.md")
        article.delete()
        val privateFile = File(repo, "src/content/private-src/secret.md")
        privateFile.delete()

        val result = BackupStore.restore(created.zip, repo).getOrThrow()
        assertEquals(2, result.files)
        assertEquals("# hello\n", article.readText())
        // 主包不含明文，所以 private-src 不会被「恢复」，要单独用加密包
        assertFalse(privateFile.exists())
        BackupStore.restorePrivate(created.privateFile!!, repo, "hunter22").getOrThrow()
        assertTrue(privateFile.exists())
    }

    @Test
    fun `恢复只覆盖同名文件，不动备份里没有的文件`() = runBlocking {
        makeRepo()
        val created = BackupStore.create(repo, out, password = "hunter22").getOrThrow()
        File(repo, "src/content/posts/hello.md").writeText("# 被我改坏了\n")
        val onlyLocal = File(repo, "src/content/posts/local-only.md").apply { writeText("keep me\n") }

        BackupStore.restore(created.zip, repo).getOrThrow()
        assertEquals("# hello\n", File(repo, "src/content/posts/hello.md").readText())
        assertTrue(onlyLocal.exists())
    }

    @Test
    fun `备份里有上跳路径时不落盘到仓库外面`() = runBlocking {
        makeRepo()
        val evil = File(tmp.root, "evil.zip")
        ZipOutputStream(evil.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("../../pwned.txt"))
            z.write("bad".toByteArray())
            z.closeEntry()
            z.putNextEntry(ZipEntry("src/content/posts/good.md"))
            z.write("ok".toByteArray())
            z.closeEntry()
        }
        val result = BackupStore.restore(evil, repo).getOrThrow()
        assertEquals(1, result.files)
        assertFalse(File(tmp.root.parentFile, "pwned.txt").exists())
        assertTrue(File(repo, "src/content/posts/good.md").exists())
    }

    @Test
    fun `口令错了解不开明文包`() = runBlocking {
        makeRepo()
        val created = BackupStore.create(repo, out, password = "hunter22").getOrThrow()
        val result = BackupStore.restorePrivate(created.privateFile!!, repo, "wrong-pass")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("口令"))
    }

    @Test
    fun `同一个口令两次加密得到不同密文`() {
        val a = BackupCrypto.encrypt("同一段内容".toByteArray(), "hunter22")
        val b = BackupCrypto.encrypt("同一段内容".toByteArray(), "hunter22")
        assertFalse(a.contentEquals(b))
        assertEquals("同一段内容", String(BackupCrypto.decrypt(a, "hunter22"), Charsets.UTF_8))
    }

    @Test
    fun `备份目录在仓库同级`() {
        makeRepo()
        assertEquals(File(tmp.root, "backups").absolutePath, BackupStore.dirFor(repo).absolutePath)
    }

    private fun zipNames(zip: File): List<String> {
        val names = ArrayList<String>()
        java.util.zip.ZipInputStream(zip.inputStream()).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                names += e.name
                zis.closeEntry()
            }
        }
        return names
    }
}