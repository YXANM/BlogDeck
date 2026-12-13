package top.yxanm.blogdeck.data.site

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SitePlayerConfigTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val sample = """
        import type { MusicPlayerConfig } from "./types/config";

        export const siteConfig = {
            title: "云兮安梦",
        };

        export const musicPlayerConfig: MusicPlayerConfig = {
            id: "18528691361", // 网易云歌单 ID
            auto: false, // 进入页面是否自动播放
        };

        export const licenseConfig = {
            enable: true,
        };
    """.trimIndent()

    private fun repoWithConfig(text: String): File {
        val root = tmp.newFolder("repo")
        File(root, "src").mkdirs()
        File(root, SitePlayerConfig.REL_PATH).writeText(text)
        return root
    }

    @Test
    fun `读取现有配置`() {
        val config = SitePlayerConfig.parse(sample)
        assertTrue(config.enabled)
        assertEquals("18528691361", config.playlistId)
        assertFalse(config.autoPlay)
    }

    @Test
    fun `旧配置没有 enable 时默认开启`() {
        assertTrue(SitePlayerConfig.parse(sample).enabled)
    }

    @Test
    fun `写回只改播放器块并保留其余配置`() {
        val root = repoWithConfig(sample)
        val result = SitePlayerConfig.write(
            root,
            SitePlayerConfig.PlayerConfig(enabled = false, playlistId = "12345678901", autoPlay = true)
        )
        assertTrue(result.isSuccess)

        val text = File(root, SitePlayerConfig.REL_PATH).readText()
        assertTrue(text.contains("title: \"云兮安梦\""))
        assertTrue(text.contains("licenseConfig"))
        assertTrue(text.contains("enable: false"))
        assertTrue(text.contains("id: \"12345678901\""))
        assertTrue(text.contains("auto: true"))

        val config = SitePlayerConfig.read(root).getOrThrow()
        assertFalse(config.enabled)
        assertEquals("12345678901", config.playlistId)
        assertTrue(config.autoPlay)
    }

    @Test
    fun `空 id 可以随关闭一起写回`() {
        val root = repoWithConfig(sample)
        SitePlayerConfig.write(
            root,
            SitePlayerConfig.PlayerConfig(enabled = false, playlistId = "", autoPlay = false)
        ).getOrThrow()
        assertEquals("", SitePlayerConfig.read(root).getOrThrow().playlistId)
    }

    @Test
    fun `歌单链接与纯数字都能提取`() {
        assertEquals(
            "18528691361",
            SitePlayerConfig.normalizePlaylistId("https://music.163.com/#/playlist?id=18528691361&userid=1")
        )
        assertEquals(
            "123456",
            SitePlayerConfig.normalizePlaylistId("https://music.163.com/playlist?id=123456")
        )
        assertEquals("18528691361", SitePlayerConfig.normalizePlaylistId("  18528691361  "))
        assertEquals(null, SitePlayerConfig.normalizePlaylistId("https://music.163.com/#/playlist?id=abc"))
        assertEquals(null, SitePlayerConfig.normalizePlaylistId(""))
    }

    @Test
    fun `非法 id 不写回`() {
        val root = repoWithConfig(sample)
        val result = SitePlayerConfig.write(
            root,
            SitePlayerConfig.PlayerConfig(enabled = true, playlistId = "12ab", autoPlay = false)
        )
        assertTrue(result.isFailure)
        assertTrue(File(root, SitePlayerConfig.REL_PATH).readText().contains("18528691361"))
    }

    @Test
    fun `找不到配置块时明确报错`() {
        try {
            SitePlayerConfig.parse("export const siteConfig = { title: \"x\" };")
            fail("应当抛错")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("musicPlayerConfig"))
        }
    }

    @Test
    fun `文件不存在时读取失败`() {
        val root = tmp.newFolder("empty")
        assertTrue(SitePlayerConfig.read(root).isFailure)
    }
}
