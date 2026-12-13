package top.yxanm.blogdeck.data.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupChecklistTest {

    private fun allReady() = SetupFacts(
        termuxInstalled = true,
        runPermission = true,
        storageAccess = true,
        repoReady = true,
        hasToken = true,
        hasSecret = true
    )

    @Test
    fun `全新手机六项都没做`() {
        val facts = SetupFacts()
        assertEquals(6, SetupChecklist.pending(facts))
        assertEquals("6 项待办", SetupChecklist.summary(facts))
        assertEquals(SetupStep.TERMUX, SetupChecklist.firstPending(facts))
        assertTrue(SetupChecklist.evaluate(facts).none { it.done })
    }

    @Test
    fun `全部就绪时不显示分数`() {
        assertEquals(0, SetupChecklist.pending(allReady()))
        assertEquals("全部就绪", SetupChecklist.summary(allReady()))
        assertNull(SetupChecklist.firstPending(allReady()))
        assertTrue(SetupChecklist.evaluate(allReady()).all { it.done })
    }

    @Test
    fun `只装了 Termux 还差五项`() {
        val facts = SetupFacts(termuxInstalled = true)
        assertEquals(5, SetupChecklist.pending(facts))
        assertEquals(SetupStep.RUN_PERMISSION, SetupChecklist.firstPending(facts))
    }

    @Test
    fun `顺序固定为 装-授权-存储-仓库-凭证-口令`() {
        val order = SetupChecklist.evaluate(SetupFacts()).map { it.step }
        assertEquals(
            listOf(
                SetupStep.TERMUX,
                SetupStep.RUN_PERMISSION,
                SetupStep.STORAGE,
                SetupStep.REPO,
                SetupStep.TOKEN,
                SetupStep.SECRET
            ),
            order
        )
    }

    @Test
    fun `中间某一步没做时 firstPending 指向它`() {
        val facts = allReady().copy(repoReady = false)
        assertEquals(1, SetupChecklist.pending(facts))
        assertEquals(SetupStep.REPO, SetupChecklist.firstPending(facts))
    }

    @Test
    fun `已完成项的动作文案是已完成`() {
        val items = SetupChecklist.evaluate(allReady().copy(hasToken = false))
        assertEquals("已完成", items.first { it.step == SetupStep.TERMUX }.action)
        assertEquals("去处理", items.first { it.step == SetupStep.TOKEN }.action)
    }
}