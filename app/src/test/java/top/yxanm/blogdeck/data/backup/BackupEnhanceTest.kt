package top.yxanm.blogdeck.data.backup

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * T4.3 的四件数据层能力：压缩策略、恢复前自检、单文件恢复、备份文件读取。
 */
class BackupEnhanceTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var repo: File
    private lateinit var out: File

    private fun makeRepo() {
        repo = File(tmp.root, "myblog").apply { mkdirs() }
        out = BackupStore.dirFor(repo)
        File(repo, "src/content/posts").mkdirs()
        File(repo, "src/content/private-src").mkdirs()
        File(repo, "src/content/posts/hello.md").writeText("# hello\n第二行\n")
        File(repo, "src/content/posts/other.md").writeText("other\n")
        File(repo, "astro.config.mjs").writeText("export default {}\n")
        File(repo, "assets/images").mkdirs()
        // 假装是 png：内容无所谓，只看扩展名是否直存
        File(repo, "assets/images/photo.png").writeBytes(ByteArray(2048) { (it % 251).toByte() })
        File(repo, "src/content/private-src/secret.md").writeText("password: 1234\n不该入库\n")
    }

    @Test
    fun `文本压缩、媒体直存，并各自计数`() = runBlocking {
        makeRepo()
        val created = BackupStore.create(repo, out, password = "hunter22").getOrThrow()
        ZipFile(created.zip).use { zf ->
            assertEquals(ZipEntry.DEFLATED, zf.getEntry("src/content/posts/hello.md").method)
            assertEquals(ZipEntry.STORED, zf.getEntry("assets/images/photo.png").method)
        }
        assertEquals(1, created.stored)
        assertTrue(created.deflated >= 3)
        assertTrue(BackupStore.shouldStore("a.JPG"))
        assertFalse(BackupStore.shouldStore("a.md"))
    }

    @Test
    fun `文件清单按路径排序且目录不列`() = runBlocking {
        makeRepo()
        val created = BackupStore.create(repo, out, password = null).getOrThrow()
        val paths = BackupStore.entries(created.zip).map { it.path }
        assertTrue(paths.contains("src/content/posts/hello.md"))
        assertTrue(paths.contains("assets/images/photo.png"))
        assertFalse(paths.any { it.endsWith("/") })
        assertEquals(paths.sorted(), paths)
        val png = BackupStore.entries(created.zip).first { it.path.endsWith("photo.png") }
        assertEquals(2048L, png.sizeBytes)
    }

    @Test
    fun `正常备份自检通过，偏移过的压缩包自检失败`() = runBlocking {
        makeRepo()
        val created = BackupStore.create(repo, out, password = "hunter22").getOrThrow()
        val ok = BackupStore.inspect(created.zip, created.privateFile)
        assertTrue(ok.problems.toString(), ok.ok)
        assertEquals(true, ok.privateOk)
        assertTrue(ok.entries >= 4)

        val broken = File(out, "blog-20260101-000000.zip")
        val raw = created.zip.readBytes()
        broken.writeBytes(raw.copyOfRange(0, raw.size / 2))
        val bad = BackupStore.inspect(broken)
        assertFalse(bad.ok)
        assertTrue(bad.problems.toString(), bad.problems.any { it.contains("读不出来") })
    }

    @Test
    fun `自检能发现上跳路径`() {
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
        val result = BackupStore.inspect(evil)
        assertFalse(result.ok)
        assertTrue(result.problems.toString(), result.problems.any { it.contains("可疑路径") })
    }

    @Test
    fun `明文包损坏时自检点名`() = runBlocking {
        makeRepo()
        val created = BackupStore.create(repo, out, password = "hunter22").getOrThrow()
        val badPrivate = File(out, "blog-20260101-000000-private.bdk").apply { writeBytes("BD".toByteArray()) }
        val result = BackupStore.inspect(created.zip, badPrivate)
        assertFalse(result.ok)
        assertEquals(false, result.privateOk)
        assertTrue(result.problems.toString(), result.problems.any { it.contains("明文包") })
    }

    @Test
    fun `单文件恢复只动那一个文件`() = runBlocking {
        makeRepo()
        val created = BackupStore.create(repo, out, password = null).getOrThrow()
        File(repo, "src/content/posts/hello.md").writeText("改坏了\n")
        File(repo, "src/content/posts/other.md").writeText("别动我\n")

        val result = BackupStore.restoreEntry(created.zip, "src/content/posts/hello.md", repo).getOrThrow()
        assertEquals(1, result.files)
        assertEquals("# hello\n第二行\n", File(repo, "src/content/posts/hello.md").readText())
        assertEquals("别动我\n", File(repo, "src/content/posts/other.md").readText())
    }

    @Test
    fun `单文件恢复拒绝上跳路径与备份里没有的名字`() = runBlocking {
        makeRepo()
        val created = BackupStore.create(repo, out, password = null).getOrThrow()
        assertTrue(BackupStore.restoreEntry(created.zip, "../evil.txt", repo).isFailure)
        assertTrue(BackupStore.restoreEntry(created.zip, "src/content/posts/nope.md", repo).isFailure)
        // private-src 本来就不进主包
        assertTrue(BackupStore.restoreEntry(created.zip, "src/content/private-src/secret.md", repo).isFailure)
    }

    @Test
    fun `读文本用于对比，二进制与超限返回 null`() = runBlocking {
        makeRepo()
        val created = BackupStore.create(repo, out, password = null).getOrThrow()
        assertEquals("# hello\n第二行\n", BackupStore.readTextEntry(created.zip, "src/content/posts/hello.md"))
        assertNull(BackupStore.readTextEntry(created.zip, "assets/images/photo.png"))
        assertNull(BackupStore.readTextEntry(created.zip, "src/content/posts/hello.md", maxBytes = 3))
        assertNull(BackupStore.readTextEntry(created.zip, "src/content/posts/none.md"))
    }
}
