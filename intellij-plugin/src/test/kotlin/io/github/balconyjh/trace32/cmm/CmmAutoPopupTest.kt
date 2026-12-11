package io.github.balconyjh.trace32.cmm

import com.intellij.openapi.module.Module
import com.intellij.openapi.roots.ModuleRootManager
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.testFramework.LightProjectDescriptor
import com.intellij.testFramework.fixtures.CompletionAutoPopupTestCase
import com.intellij.testFramework.fixtures.TempDirTestFixture
import com.intellij.testFramework.fixtures.impl.TempDirTestFixtureImpl
import com.intellij.testFramework.runInEdtAndWait

/** Type through the real editor pipeline and wait for the platform's completion popup. */
class CmmAutoPopupTest : CompletionAutoPopupTestCase() {
    private val physicalTempDir = TempDirTestFixtureImpl()

    override fun createTempDirTestFixture(): TempDirTestFixture = physicalTempDir

    // Install the physical root before project startup activities inspect module roots.
    override fun getProjectDescriptor() = object : LightProjectDescriptor() {
        override fun createDirForSources(module: Module): VirtualFile = physicalTempDir.findOrCreateDir("")
    }

    override fun setUp() {
        super.setUp()
        runInEdtAndWait {
            val roots = ModuleRootManager.getInstance(module).contentRoots
            assertEquals(1, roots.size)
            assertEquals(myFixture.tempDirFixture.getFile(""), roots[0])
            assertEquals("file", roots[0].fileSystem.protocol)
            CmmSettings.getInstance(project).loadState(CmmSettings.Data())
        }
    }

    fun testDotOpensCommandCompletion() {
        myFixture.configureByText("command.cmm", "SYStem<caret>")
        type(".")
        assertPopupContains("SYStem.CPU")
    }

    fun testAmpersandOpensMacroCompletionInTemplates() {
        myFixture.configureByText("macro.cmmt", "PRIVATE &value\nPRINT <caret>")
        type("&")
        assertPopupContains("&value")
    }

    fun testSlashOpensScriptPathCompletion() {
        myFixture.addFileToProject("scripts/child.cmm", "ENDDO\n")
        myFixture.configureByText("path.cmm", "DO \"scripts<caret>")
        type("/")
        assertPopupContains("child.cmm")
    }

    fun testBackslashOpensScriptPathCompletion() {
        myFixture.addFileToProject("scripts/child.cmm", "ENDDO\n")
        myFixture.configureByText("path.cmm", "DO \"scripts<caret>")
        type("\\")
        assertPopupContains("child.cmm")
    }

    private fun assertPopupContains(expected: String) {
        runInEdtAndWait {
            val lookup = checkNotNull(myFixture.lookup) {
                "Typing should open completion without an explicit completion action"
            }
            assertTrue("Missing completion variant: $expected",
                    lookup.items.any { it.lookupString == expected })
        }
    }
}
