package top.yxanm.blogdeck.data.post

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * T3.2 插图的纯逻辑回归：落位、引用路径、文件名清理、缺图判定。
 * 放在 JVM 单测里跑，不依赖真机（真机只验证「复制 + 构建出图」）。
 */
class PostImagesTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val top = "src/content/posts/zz-img.md"
    private val bundle = "src/content/posts/guide/index.md"
    private val secret = "src/content/private-src/别偷看.md"

    @Test
    fun `加密文章只给 public 一种落位`() {
        assertEquals(listOf(ImagePlacement.Public), PostImages.allowedPlacements(secret))
        assertEquals(ImagePlacement.entries, PostImages.allowedPlacements(top))
        // 就算传进来别的落位，也被强制改写
        assertEquals(ImagePlacement.Public, PostImages.placementFor(secret, ImagePlacement.SameDir))
        assertEquals(ImagePlacement.SrcAssets, PostImages.placementFor(top, ImagePlacement.SrcAssets))
    }

    @Test
    fun `引用路径三种落位`() {
        assertEquals("./刀光.jpg", PostImages.linkOf(top, ImagePlacement.SameDir, "刀光.jpg"))
        assertEquals("/images/刀光.jpg", PostImages.linkOf(top, ImagePlacement.Public, "刀光.jpg"))
        // 顶层文章：src/content/posts → src，退两级
        assertEquals("../../assets/images/pet.png", PostImages.linkOf(top, ImagePlacement.SrcAssets, "pet.png"))
        // bundle 多一级目录，要多退一层
        assertEquals("../../../assets/images/pet.png", PostImages.linkOf(bundle, ImagePlacement.SrcAssets, "pet.png"))
    }

    @Test
    fun `文件名清理：中文与大写压成小写英文`() {
        // 空格 + 大写 + 大写扩展名 → img-1.png
        assertEquals("img-1.png", PostImages.sanitizeName("IMG 1.PNG", "jpg").first)
        assertEquals("1000004330.png", PostImages.sanitizeName("1000004330.png", "png").first)
        assertFalse(PostImages.sanitizeName("1000004330.png", "png").second)

        val (name, renamed) = PostImages.sanitizeName("刀光 测试.JPG", "jpg")
        assertTrue(renamed)
        assertFalse(name.any { it.code > 127 })
        assertTrue(name.endsWith(".jpg"))

        // 纯中文 → 退化成一个稳定的 ASCII 名，不会是空 stem
        val (cn, cnRenamed) = PostImages.sanitizeName("刀光.jpg", "jpg")
        assertTrue(cnRenamed)
        assertTrue(cn.matches(Regex("""[a-z0-9\-_]+\.jpg""")))
    }

    @Test
    fun `同名已存在时自动加序号`() {
        val dir = tmp.newFolder("images")
        File(dir, "a.png").writeText("x")
        assertEquals("a-2.png", PostImages.freeName(dir, "a.png"))
        File(dir, "a-2.png").writeText("x")
        assertEquals("a-3.png", PostImages.freeName(dir, "a.png"))
        assertEquals("b.png", PostImages.freeName(dir, "b.png"))
    }

    @Test
    fun `只抓正文里的本地图片，跳过围栏和注释`() {
        val body = """
            ![a](./a.png)
            ```md
            ![fake](./fake.png)
            ```
            [//]: # (![hidden](./hidden.png))
            ![b](../../../assets/images/pet.png "标题")
            普通链接 [x](./not-image.md)
        """.trimIndent()
        assertEquals(listOf("./a.png", "../../../assets/images/pet.png"), PostImages.linksIn(body))
    }

    @Test
    fun `外链和锚点不算缺图`() {
        val root = tmp.newFolder("repo")
        assertNull(PostImages.resolveLocal(root, top, "https://x.test/a.png"))
        assertNull(PostImages.resolveLocal(root, top, "#section"))
        assertEquals(
            File(root, "src/content/posts/a.png").canonicalPath,
            PostImages.resolveLocal(root, top, "./a.png")!!.canonicalPath
        )
        assertEquals(File(root, "public/images/a.png"), PostImages.resolveLocal(root, top, "/images/a.png"))
        // `/_astro/…` 是构建产物，不该判成缺图
        assertNull(PostImages.resolveLocal(root, top, "/_astro/x.b2i2iwor.webp"))
    }

    @Test
    fun `中文或大写路径会被标出来`() {
        assertTrue(PostImages.hasNonAsciiOrUpper("./刀光.jpg"))
        assertTrue(PostImages.hasNonAsciiOrUpper("/images/A.png"))
        assertFalse(PostImages.hasNonAsciiOrUpper("/images/a.png"))
        assertFalse(PostImages.hasNonAsciiOrUpper("/_astro/x.b2i2iwor.webp"))
    }
}