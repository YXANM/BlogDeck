package top.yxanm.blogdeck.data.snippet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnippetStoreTest {

    private val sample = """
        {
          "version": 1,
          "categories": [
            {
              "id": "callout",
              "title": "提示块",
              "note": "命中 10 处",
              "items": [
                { "id": "note", "title": "note", "hint": "一般提示", "block": true, "body": ":::note\n{{caret}}\n:::" },
                { "id": "spoiler", "title": "spoiler", "block": false, "body": ":spoiler[{{caret}}]" }
              ]
            },
            {
              "id": "code",
              "title": "代码与公式",
              "items": [
                { "id": "js", "title": "js", "body": "```js\ncode\n```" }
              ]
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `解析出分类与条目`() {
        val list = SnippetStore.parse(sample)
        assertEquals(2, list.size)
        assertEquals("callout", list[0].id)
        assertEquals("提示块", list[0].title)
        assertEquals("命中 10 处", list[0].note)
        assertEquals(2, list[0].items.size)
        assertEquals(1, list[1].items.size)
        assertEquals("code", list[1].id)
        assertEquals("", list[1].note)
    }

    @Test
    fun `去掉光标记号并把偏移算对`() {
        val note = SnippetStore.parse(sample)[0].items[0]
        assertEquals(":::note\n\n:::", note.body)
        assertFalse(note.body.contains(SnippetStore.MARK))
        assertEquals(":::note\n".length, note.caret)
    }

    @Test
    fun `没有记号时光标落在末尾`() {
        val js = SnippetStore.parse(sample)[1].items[0]
        assertEquals("```js\ncode\n```", js.body)
        assertEquals(js.body.length, js.caret)
    }

    @Test
    fun `block 缺省为 true，显式 false 才原地插`() {
        val list = SnippetStore.parse(sample)
        assertTrue(list[0].items[0].block)
        assertFalse(list[0].items[1].block)
        assertTrue(list[1].items[0].block)
    }

    @Test
    fun `缺 title 或 body 的条目跳过，好条目照用`() {
        val broken = """
            {"categories":[{"id":"c","title":"C","items":[
              {"id":"ok","title":"ok","body":"x"},
              {"id":"no-title","body":"y"},
              {"id":"no-body","title":"空"},
              {"id":"blank-body","title":"空白","body":"   "}
            ]}]}
        """.trimIndent()
        val items = SnippetStore.parse(broken).single().items
        assertEquals(1, items.size)
        assertEquals("ok", items[0].id)
    }

    @Test
    fun `重复 id 只留第一条`() {
        val dup = """
            {"categories":[
              {"id":"a","title":"A","items":[
                {"id":"same","title":"先到的","body":"1"},
                {"id":"same","title":"后到的","body":"2"}
              ]},
              {"id":"b","title":"B","items":[{"id":"same","title":"跨类重复","body":"3"}]}
            ]}
        """.trimIndent()
        val list = SnippetStore.parse(dup)
        assertEquals(1, list.size)
        assertEquals(1, list[0].items.size)
        assertEquals("先到的", list[0].items[0].title)
    }

    @Test
    fun `缺 id 或 title 的分类整类跳过`() {
        val bad = """
            {"categories":[
              {"title":"没有 id","items":[{"id":"x","title":"x","body":"x"}]},
              {"id":"no-title","items":[{"id":"y","title":"y","body":"y"}]},
              {"id":"empty","title":"空分类","items":[]}
            ]}
        """.trimIndent()
        assertTrue(SnippetStore.parse(bad).isEmpty())
    }

    @Test
    fun `坏 JSON 不抛异常而是空清单`() {
        assertTrue(SnippetStore.parse("{ 这不是 json").isEmpty())
        assertTrue(SnippetStore.parse("").isEmpty())
        assertTrue(SnippetStore.parse("[]").isEmpty())
    }

    @Test
    fun `多余字段忽略`() {
        val extra = """
            {"categories":[{"id":"c","title":"C","whatever":123,"items":[
              {"id":"i","title":"i","body":"b","color":"red","caret":99}
            ]}]}
        """.trimIndent()
        val item = SnippetStore.parse(extra).single().items.single()
        assertEquals("i", item.id)
        assertEquals("b", item.body)
    }

    // ---- 插入排版 ----

    /** jsonBody 传的是 JSON 里的字符串字面量（含转义），方便把 `\n` 写清楚 */
    private fun itemOf(block: Boolean, jsonBody: String): SnippetItem {
        val json = """{"categories":[{"id":"c","title":"C","items":[
            {"id":"i","title":"i","block":$block,"body":$jsonBody}
        ]}]}"""
        return SnippetStore.parse(json).single().items.single()
    }

    private fun blockItem() = itemOf(true, "\":::note\\n{{caret}}\\n:::\"")

    private fun inlineItem() = itemOf(false, "\":spoiler[{{caret}}]\"")

    @Test
    fun `段尾插入块级片段补两个换行`() {
        val item = blockItem()
        val ins = SnippetStore.insertion(item, before = "正文一句", after = "")
        assertEquals("\n\n:::note\n\n:::", ins.text)
        assertEquals(2 + ":::note\n".length, ins.caret)
    }

    @Test
    fun `已经有一个换行时只补一个`() {
        val ins = SnippetStore.insertion(blockItem(), before = "正文\n", after = "")
        assertEquals("\n:::note\n\n:::", ins.text)
        assertEquals(1 + ":::note\n".length, ins.caret)
    }

    @Test
    fun `已经空了一行就不再补`() {
        val ins = SnippetStore.insertion(blockItem(), before = "正文\n\n", after = "")
        assertEquals(":::note\n\n:::", ins.text)
        assertEquals(":::note\n".length, ins.caret)
    }

    @Test
    fun `段首插入不补前缀，后面跟着正文才补后缀`() {
        val ins = SnippetStore.insertion(blockItem(), before = "", after = "后面的字")
        assertEquals(":::note\n\n:::\n\n", ins.text)
        assertEquals(":::note\n".length, ins.caret)
    }

    @Test
    fun `行内片段不动前后换行`() {
        val item = inlineItem()
        val ins = SnippetStore.insertion(item, before = "前", after = "后")
        assertEquals(":spoiler[]", ins.text)
        assertEquals(":spoiler[".length, ins.caret)
    }

    @Test
    fun `blockPrefix 与 blockSuffix 的边界`() {
        assertEquals("", SnippetStore.blankPrefix(""))
        assertEquals("\n\n", SnippetStore.blankPrefix("x"))
        assertEquals("\n", SnippetStore.blankPrefix("x\n"))
        assertEquals("", SnippetStore.blankPrefix("x\n\n"))
        assertEquals("", SnippetStore.blankSuffix(""))
        assertEquals("\n\n", SnippetStore.blankSuffix("x"))
        assertEquals("\n", SnippetStore.blankSuffix("\nx"))
        assertEquals("", SnippetStore.blankSuffix("\n\nx"))
    }
}
