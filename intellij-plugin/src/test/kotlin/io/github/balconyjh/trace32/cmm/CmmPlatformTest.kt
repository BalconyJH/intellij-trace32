package io.github.balconyjh.trace32.cmm

import com.intellij.codeInsight.CodeInsightSettings
import com.intellij.codeInsight.completion.CompletionType
import com.intellij.codeInsight.editorActions.TypedHandlerDelegate
import com.intellij.codeInsight.lookup.Lookup
import com.intellij.ide.plugins.PluginManagerCore
import com.intellij.lang.LanguageCommenters
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.lang.folding.LanguageFolding
import com.intellij.navigation.NavigationItem
import com.intellij.openapi.actionSystem.IdeActions
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.extensions.PluginId
import com.intellij.openapi.fileTypes.FileTypeRegistry
import com.intellij.openapi.fileTypes.SyntaxHighlighterFactory
import com.intellij.openapi.module.Module
import com.intellij.openapi.options.ConfigurationException
import com.intellij.openapi.roots.ModuleRootManager
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiReference
import com.intellij.psi.codeStyle.CodeStyleManager
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.searches.ReferencesSearch
import com.intellij.refactoring.BaseRefactoringProcessor
import com.intellij.testFramework.IndexingTestUtil
import com.intellij.testFramework.LightProjectDescriptor
import com.intellij.testFramework.LightVirtualFile
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.testFramework.fixtures.TempDirTestFixture
import com.intellij.testFramework.fixtures.impl.TempDirTestFixtureImpl
import com.intellij.testFramework.utils.parameterInfo.MockCreateParameterInfoContext
import com.intellij.testFramework.utils.parameterInfo.MockUpdateParameterInfoContext
import com.intellij.ui.components.ActionLink
import com.intellij.util.indexing.FindSymbolParameters
import com.intellij.util.ui.UIUtil
import com.jetbrains.jsonSchema.ide.JsonSchemaService
import io.github.balconyjh.trace32.cmm.core.CmmScanner
import io.github.balconyjh.trace32.cmm.lsp.CmmLspClientDescriptor
import io.github.balconyjh.trace32.cmm.lsp.CmmLspIntegrationProvider
import io.github.balconyjh.trace32.config.T32ConfigFileType
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import javax.swing.JCheckBox

/** Real platform fixtures exercise plugin registration, editors, PSI edits, and file indexes. */
class CmmPlatformTest : BasePlatformTestCase() {
    private val physicalTempDir = TempDirTestFixtureImpl()
    private var previousAutocomplete = false

    override fun createTempDirTestFixture(): TempDirTestFixture = physicalTempDir

    // Install the physical root before project startup activities inspect module roots.
    override fun getProjectDescriptor() = object : LightProjectDescriptor() {
        override fun createDirForSources(module: Module): VirtualFile = physicalTempDir.findOrCreateDir("")
    }

    override fun setUp() {
        super.setUp()
        val roots = ModuleRootManager.getInstance(module).contentRoots
        assertEquals(1, roots.size)
        assertEquals(myFixture.tempDirFixture.getFile(""), roots[0])
        assertEquals("file", roots[0].fileSystem.protocol)
        previousAutocomplete = CodeInsightSettings.getInstance().AUTOCOMPLETE_ON_CODE_COMPLETION
        CodeInsightSettings.getInstance().AUTOCOMPLETE_ON_CODE_COMPLETION = false
        CmmSettings.getInstance(project).loadState(CmmSettings.Data())
    }

    override fun tearDown() {
        try {
            CodeInsightSettings.getInstance().AUTOCOMPLETE_ON_CODE_COMPLETION = previousAutocomplete
            CmmSettings.getInstance(project).loadState(CmmSettings.Data())
        } finally {
            super.tearDown()
        }
    }

    fun testDescriptorAndFileAssociations() {
        val plugin = checkNotNull(PluginManagerCore.getPlugin(PluginId.getId("io.github.balconyjh.trace32"))) {
            "The plugin descriptor must be loaded by the platform"
        }
        assertEquals("Toolkit for Lauterbach TRACE32", plugin.name)
        for (name in listOf("script.cmm", "SCRIPT.CMM", "template.cmmt", "TEMPLATE.CMMT")) {
            assertSame(name, CmmFileType.INSTANCE, FileTypeRegistry.getInstance().getFileTypeByFileName(name))
        }
        assertEquals("//", LanguageCommenters.INSTANCE.forLanguage(CmmLanguage.INSTANCE).lineCommentPrefix)
    }

    fun testT32StartupFileDetection() {
        val type = T32ConfigFileType
        assertSame(type, FileTypeRegistry.getInstance().getFileTypeByFileName("config.t32"))
        for (name in listOf("arm.t32", "SIM.T32")) {
            val file = myFixture.tempDirFixture.createFile(name, "; generated\n\nOS=\nID=sample\n\nPBI=SIM\n")
            assertSame(name, type, file.fileType)
            myFixture.configureFromExistingVirtualFile(file)
            assertSame(type.language, myFixture.file.language)
            assertFalse(CmmLspIntegrationProvider.supports(file))
        }
        val include = myFixture.tempDirFixture.createFile("nested.t32", "\$INCLUDE shared.cfg\n")
        assertSame(type, include.fileType)
        for (name in listOf("license.t32", "other.t32", "settings.txt")) {
            val file = myFixture.tempDirFixture.createFile(name, if (name == "other.t32") "unrelated data\n" else "OS=\n")
            assertNotSame(name, type, file.fileType)
        }
    }

    fun testT32StartupHighlightingAndComments() {
        val text = "; comment\r\nOS=\r\nSYS=\${T32SYS}/path;a=b\r\n\r\n\$INCLUDE \${1}\r\n"
        val type = T32ConfigFileType
        val highlighter = SyntaxHighlighterFactory.getSyntaxHighlighter(type.language, project, null)
        val lexer = highlighter.highlightingLexer
        lexer.start(text)
        val tokens = ArrayList<String>()
        while (lexer.tokenType != null) {
            if (lexer.tokenType != com.intellij.psi.TokenType.WHITE_SPACE) {
                tokens.add("${lexer.tokenType}:${lexer.tokenText}")
                assertTrue(highlighter.getTokenHighlights(checkNotNull(lexer.tokenType)).isNotEmpty())
            }
            val restarted = highlighter.highlightingLexer
            restarted.start(text, lexer.tokenStart, text.length, lexer.state)
            assertEquals(lexer.tokenType, restarted.tokenType)
            assertEquals(lexer.tokenEnd, restarted.tokenEnd)
            lexer.advance()
        }
        assertContainsElements(tokens, "T32_COMMENT:; comment", "T32_SECTION:OS", "T32_KEY:SYS",
                "T32_PARAMETER:\${T32SYS}", "T32_VALUE:/path;a=b", "T32_DIRECTIVE:\$INCLUDE", "T32_PARAMETER:\${1}")
        myFixture.configureByText("config.t32", "OS=\n  ID=<caret>sample\n")
        myFixture.performEditorAction(IdeActions.ACTION_COMMENT_LINE)
        assertTrue(myFixture.editor.document.text.startsWith("OS=\n;"))
    }

    fun testT32StartupSectionCompletion() {
        myFixture.configureByText("config.t32", "RCL=NETTCP\n; still in RCL\n<caret>\n")
        myFixture.complete(CompletionType.BASIC, 1)
        val rclKeys = checkNotNull(myFixture.lookupElementStrings)
        assertContainsElements(rclKeys, "PORT", "REMOTEHOSTDENY")
        assertFalse("SYS" in rclKeys)
        myFixture.configureByText("config.t32", "OS=\nID=project\n\n; section starts here\n<caret>")
        myFixture.complete(CompletionType.BASIC, 1)
        assertContainsElements(checkNotNull(myFixture.lookupElementStrings), "PBI", "RCL", "SCREEN")
        myFixture.configureByText("config.t32", "RCL=NE<caret>")
        myFixture.complete(CompletionType.BASIC, 1)
        assertContainsElements(checkNotNull(myFixture.lookupElementStrings), "NETTCP", "NETASSIST")
    }

    fun testRegisteredHighlightingAndDiagnostics() {
        val file = configure("PRIVATE &value\nPRINT \"&value\"\nGOTO <caret>missing\n")
        val highlighter = SyntaxHighlighterFactory.getSyntaxHighlighter(CmmLanguage.INSTANCE, project, file.virtualFile)
        assertInstanceOf(highlighter, CmmSyntaxHighlighter::class.java)
        for (kind in listOf(CmmScanner.Kind.COMMENT, CmmScanner.Kind.MACRO, CmmScanner.Kind.STRING,
                CmmScanner.Kind.COMMAND, CmmScanner.Kind.KEYWORD, CmmScanner.Kind.LABEL)) {
            assertTrue(kind.name, highlighter.getTokenHighlights(CmmTypes.of(kind)).isNotEmpty())
        }
        assertTrue("The registered annotator should report the unresolved local target",
                myFixture.doHighlighting(HighlightSeverity.WARNING)
                        .any { info -> info.description?.contains("missing") == true })
    }

    fun testLosslessPsiAndLocalReferences() {
        val text = "PRIVATE &directory &value\n&directory=OS.PPD()\n&value=1\n" +
            "ON ERROR GOTO failed\nIF &value\n(\n PRINT \"&(value) &value\"\n)\n" +
            "DO \"&directory/child.cmm\"\nfailed:\nENDDO\n"
        myFixture.addFileToProject("child.cmm", "ENDDO\n")
        val file = configure(text)
        assertEquals(text, file.text)
        assertReference(file, text.indexOf("GOTO failed") + 5, text.indexOf("failed:"))
        assertReference(file, text.indexOf("IF &value") + 4, text.indexOf("&value"))
        assertReference(file, text.indexOf("&(value)") + 2, text.indexOf("&value"))
        val reference = checkNotNull(file.findReferenceAt(text.indexOf("child.cmm") + 2))
        assertEquals("child.cmm", assertInstanceOf(reference.resolve(), PsiFile::class.java).name)
    }

    fun testCommandAliasesAndCaseInsensitiveCompletion() {
        assertCompletion("system.c<caret>", "SYStem.CPU", true)
        assertCompletion("SYS.C<caret>", "SYStem.CPU", true)
        assertCompletion("<caret>\n", "SYStem.CPU", true)
    }

    fun testAutoPopupHandlerLeavesOtherInputAndLanguagesToThePlatform() {
        val handler = TypedHandlerDelegate.EP_NAME.extensionList
            .filterIsInstance<CmmAutoPopupHandler>().first()
        val practice = configure("PRINT <caret>")
        for (typed in charArrayOf('a', ' ', ':', '(')) {
            assertSame(TypedHandlerDelegate.Result.CONTINUE,
                    handler.checkAutoPopup(typed, project, myFixture.editor, practice))
        }
        val plainText = myFixture.configureByText("plain.txt", "text<caret>")
        for (typed in charArrayOf('.', '&', '/', '\\')) {
            assertSame(TypedHandlerDelegate.Result.CONTINUE,
                    handler.checkAutoPopup(typed, project, myFixture.editor, plainText))
        }
    }

    fun testMacroAndLabelCompletionContexts() {
        assertCompletion("PRIVATE &value\nPRINT \"&va<caret>", "&value", true)
        assertCompletion("PRIVATE &value\nPRINT &(va<caret>", "value", true)
        assertCompletion("PRIVATE &Value\nPRINT &va<caret>", "&Value", false)
        assertCompletion("PRIVATE &Value\nPRINT &Va<caret>", "&Value", true)
        assertCompletion("failed:\nON ERROR GOTO fa<caret>", "failed", true)
        assertCompletion("Failed:\nGOTO fa<caret>", "Failed", false)
        assertCompletion("Failed:\nGOTO Fa<caret>", "Failed", true)
        assertCompletion("IF TRUE()\n(\n PRIVATE &inner\n)\nPRINT &in<caret>", "&inner", false)
        assertCompletion("PRIVATE &first \\\n &second\nPRINT &se<caret>", "&second", true)
    }

    fun testCompletionExcludesCommentsAndUnrelatedStrings() {
        assertCompletion("// SYStem.C<caret>", "SYStem.CPU", false)
        assertCompletion("PRINT \"SYStem.C<caret>", "SYStem.CPU", false)
        myFixture.addFileToProject("child.cmm", "ENDDO\n")
        assertCompletion("PRINT \"please DO chi<caret>", "child.cmm", false)
    }

    fun testOptionsAndScriptPathCompletion() {
        myFixture.addFileToProject("child.cmm", "ENDDO\n")
        assertCompletion("Data.Load.Elf file.elf /NoC<caret>", "/NoCODE", true)
        assertCompletion("ON ERROR \\\n DO chi<caret>", "child.cmm", true)
    }

    fun testSpacedPathCompletionInsertsQuotesInRealEditor() {
        myFixture.addFileToProject("file name.cmm", "ENDDO\n")
        assertCompletion("DO fi<caret>", "file name.cmm", true)
        val lookup = checkNotNull(myFixture.lookup)
        val item = lookup.items.first { it.lookupString == "file name.cmm" }
        lookup.currentItem = item
        myFixture.finishLookup(Lookup.NORMAL_SELECT_CHAR)
        myFixture.checkResult("DO \"file name.cmm\"<caret>")
    }

    fun testFoldingAndStructureProviders() {
        val file = configure("PRIVATE &value\nIF TRUE()\n(\n PRINT &value\n)\ndone:\nENDDO\n")
        val folding = checkNotNull(LanguageFolding.INSTANCE.forLanguage(CmmLanguage.INSTANCE))
        assertEquals(1, folding.buildFoldRegions(file.node, myFixture.editor.document).size)
        assertEquals(2, CmmStructureViewFactory.Node(file, null).children.size)
        assertNotNull(CmmStructureViewFactory().getStructureViewBuilder(file))
    }

    fun testRegisteredFormatterPreservesStatementContents() {
        val file = configure("IF TRUE()\n(\n\nPRINT \"a  b\"\n)\n\nlabel:\n  PRINT 1\n")
        WriteCommandAction.runWriteCommandAction(project,
            Runnable { CodeStyleManager.getInstance(project).reformat(file) })
        assertEquals("IF TRUE()\n(\n\n    PRINT \"a  b\"\n)\n\nlabel:\nPRINT 1\n", file.text)
    }

    fun testRegisteredLineCommentActionToggles() {
        val file = configure("<caret>PRINT 1\n")
        myFixture.performEditorAction(IdeActions.ACTION_COMMENT_LINE)
        PsiDocumentManager.getInstance(project).commitAllDocuments()
        assertTrue(file.text.startsWith("//"))
        myFixture.editor.caretModel.moveToOffset(0)
        myFixture.performEditorAction(IdeActions.ACTION_COMMENT_LINE)
        PsiDocumentManager.getInstance(project).commitAllDocuments()
        assertEquals("PRINT 1\n", file.text)
    }

    fun testParameterHintsUseEditorCaretAndPsi() {
        configure("PRINT STRing.MID(\"a,b\", 1., <caret>")
        val handler = CmmParameterInfoHandler()
        val create = MockCreateParameterInfoContext(myFixture.editor, myFixture.file)
        val owner = checkNotNull(handler.findElementForParameterInfo(create))
        assertEquals("STRing.MID", owner.text)
        val items = checkNotNull(create.itemsToShow)
        assertEquals(1, items.size)
        val update = MockUpdateParameterInfoContext(myFixture.editor, myFixture.file, items)
        update.parameterOwner = owner
        handler.updateParameterInfo(owner, update)
        assertEquals(2, update.currentParameter)
    }

    fun testRegisteredFindUsagesIncludesBothQuotedMacroForms() {
        val file = configure("PRIVATE &name\nPRINT \"&(name) &name\"\n")
        val declaration = declaration(file, "&name")
        assertTrue(CmmFindUsagesProvider().canFindUsagesFor(declaration))
        assertEquals(2, ReferencesSearch.search(declaration).findAll().size)
        assertEquals(2, myFixture.findUsages(declaration).size)
    }

    fun testPlatformRenameUpdatesRepeatedMacrosAndSupportsUndo() {
        val original = "PRIVATE &old\n&old=1.\nPRINT \"&old &(old)\" &old\n"
        val file = configure(original)
        myFixture.renameElement(declaration(file, "&old"), "longerName")
        val renamed = "PRIVATE &longerName\n&longerName=1.\nPRINT \"&longerName &(longerName)\" &longerName\n"
        assertEquals(renamed, file.text)
        assertReference(file, renamed.indexOf("&(longerName)") + 2, renamed.indexOf("&longerName"))
        myFixture.performEditorAction(IdeActions.ACTION_UNDO)
        PsiDocumentManager.getInstance(project).commitAllDocuments()
        assertEquals(original, file.text)
        myFixture.performEditorAction(IdeActions.ACTION_REDO)
        PsiDocumentManager.getInstance(project).commitAllDocuments()
        assertEquals(renamed, file.text)
    }

    fun testPlatformRenameRejectsCollisionWithoutMutation() {
        val original = "PRIVATE &first &second\nPRINT &first &second\n"
        val file = configure(original)
        org.junit.Assert.assertThrows(BaseRefactoringProcessor.ConflictsInTestsException::class.java) {
            myFixture.renameElement(declaration(file, "&first"), "second")
        }
        assertEquals(original, file.text)
    }

    fun testPlatformRenamePreservesLabelSyntaxAndForwardReferences() {
        val file = configure("GOTO before\nbefore:\nENDDO\n")
        myFixture.renameElement(declaration(file, "before:"), "after")
        assertEquals("GOTO after\nafter:\nENDDO\n", file.text)
        assertReference(file, file.text.indexOf("after"), file.text.indexOf("after:"))
    }

    fun testConfiguredScriptRootsAndCompletion() {
        val child = myFixture.addFileToProject("sdk/child.cmm", "ENDDO\n")
        val settings = CmmSettings.getInstance(project)
        settings.systemDirectory = child.virtualFile.parent.path
        settings.temporaryDirectory = child.virtualFile.parent.path
        val file = configure("DO \"~~/child.cmm\"\n")
        assertEquals(child.virtualFile, CmmReferences.resolvePath(file, "~~/child.cmm")?.virtualFile)
        assertEquals(child.virtualFile, CmmReferences.resolvePath(file, "~~~/child.cmm")?.virtualFile)
        myFixture.addFileToProject("local.cmm", "ENDDO\n")
        assertEquals("local.cmm", CmmReferences.resolvePath(file, "~~~~/local.cmm")?.name)
        assertCompletion("DO \"~~/chi<caret>", "child.cmm", true)
    }

    fun testProjectRelativeDirectoriesAcrossIdeFeatures() {
        val base = Path.of(checkNotNull(project.basePath))
        val child = myFixture.addFileToProject("sdk/target.cmm", "ENDDO\n") as CmmFile
        val parent = myFixture.addFileToProject("scripts/parent.cmm", "DO ~~~/target.cmm\n") as CmmFile
        val sdk = child.virtualFile.parent
        val settings = CmmSettings.getInstance(project)
        settings.systemDirectory = "."
        settings.temporaryDirectory = base.relativize(sdk.toNioPath()).toString()
        assertEquals(base, Path.of(CmmReferences.expandedPath(parent, "~~")))
        assertEquals(parent.virtualFile.parent.path, CmmReferences.expandedPath(parent, "~~~~"))
        assertEquals(child, CmmReferences.resolvePath(parent, "~~~/target"))
        assertCompletion("DO \"~~~/tar<caret>", "target.cmm", true)
        IndexingTestUtil.waitUntilIndexesAreReady(project)
        assertEquals(child.virtualFile, CmmCallHierarchyQueries.callees(parent).first().file)
        assertEquals(parent.virtualFile, CmmCallHierarchyQueries.callers(child,
                GlobalSearchScope.fileScope(project, parent.virtualFile)).first().file)
        val args = CmmLspClientDescriptor(project).createCommandLine().parametersList.list
        assertContainsElements(args, "--t32SystemDir=" + project.basePath, "--t32TempDir=" + sdk.path)
        settings.temporaryDirectory = ""
        assertNull(CmmReferences.resolvePath(parent, "~~~/target"))
        assertFalse(CmmLspClientDescriptor(project).createCommandLine().parametersList
                .list.any { it.startsWith("--t32TempDir=") })
    }

    fun testDirectoryChooserUsesPortableProjectPaths() {
        val paths = CmmScriptDirectory
        val base = Path.of(checkNotNull(myFixture.tempDirFixture.getFile("")).path)
        val sdk = base.resolve("shared scripts").resolve("sdk")
        val external = base.resolveSibling("external")
        assertEquals(".", paths.fromSelection(base.toString(), base))
        assertEquals("shared scripts/sdk", paths.fromSelection(base.toString(), sdk))
        assertEquals(external, Path.of(paths.fromSelection(base.toString(), external)))
        assertEquals(sdk, paths.resolve(base.toString(), "\$PROJECT_DIR\$/shared scripts/sdk"))
        assertEquals(external, paths.resolve(null, external.toString()))
        assertNull(paths.resolve(null, "sdk"))
        assertNull(paths.resolve(base.toString(), ""))
    }

    fun testT32McpJsonEditorAssociationsAndCompletion() {
        val plugin = checkNotNull(PluginManagerCore.getPlugin(PluginId.getId("io.github.balconyjh.trace32"))) {
            "The plugin descriptor must be loaded by the platform"
        }
        com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess.allowRootAccess(
                testRootDisposable, plugin.pluginPath.toString())
        val service = JsonSchemaService.Impl.get(project)
        for ((name, schemaName) in mapOf(
            "t32mcp.config.json" to "host", "t32mcp.config.example.json" to "host",
            "t32mcp.repo.json" to "repo", "t32mcp.target.json" to "target"
        )) {
            val file = myFixture.addFileToProject(name, "{}")
            assertTrue(service.getSchemaFilesForFile(file.virtualFile)
                    .any { schema -> schema.name == schemaName + ".schema.json" })
        }
        val custom = myFixture.addFileToProject("deployment.json", "{\"schema\":\"t32mcp.host/v1\"}")
        assertNotNull(service.getSchemaObject(custom)?.getPropertyByName("repositories"))
        val mismatch = myFixture.addFileToProject("invalid/t32mcp.repo.json", "{\"schema\":\"t32mcp.host/v1\"}")
        assertNotNull(service.getSchemaObject(mismatch)?.getPropertyByName("repo_id"))
        val target = myFixture.addFileToProject("target.json", "{\"per_support\":\"auto\"}")
        assertEquals("target.schema.json", service.getDynamicSchemaForFile(target)?.name)
        assertNull(service.getDynamicSchemaForFile(myFixture.addFileToProject("ordinary.json", "{}")))
        val manifest = myFixture.addFileToProject("editor/t32mcp.repo.json",
                "{\"schema\":\"t32mcp.repo/v1\",\"plugin\":{<caret>}}")
        myFixture.configureFromExistingVirtualFile(manifest.virtualFile)
        val manifestSchema = checkNotNull(service.getSchemaObject(myFixture.file)) {
            "Editor must load the bundled manifest schema"
        }
        assertNotNull(manifestSchema.getPropertyByName("plugin")?.getPropertyByName("command"))
        myFixture.complete(CompletionType.BASIC, 2)
        assertContainsElements(checkNotNull(myFixture.lookupElementStrings), "\"protocol\"", "\"command\"")
    }

    fun testNavigateSymbolReadsRealFileIndex() {
        val file = myFixture.addFileToProject("symbols.cmm", "PRIVATE &indexed\nentry:\nENDDO\n")
        IndexingTestUtil.waitUntilIndexesAreReady(project)
        val contributor = CmmSymbolContributor()
        val scope = GlobalSearchScope.projectScope(project)
        val names = HashSet<String>()
        contributor.processNames({ name ->
            names.add(name)
            true
        }, scope, null)
        assertTrue(names.contains("&indexed"))
        assertTrue(names.contains("entry"))
        val items = ArrayList<NavigationItem>()
        contributor.processElementsWithName("&indexed", { item ->
            items.add(item)
            true
        }, FindSymbolParameters.wrap("&indexed", scope))
        assertEquals(1, items.size)
        assertEquals("&indexed", items.first().name)
        assertTrue(items.first().canNavigate())
        assertTrue(items.first().presentation?.locationString?.contains(file.name) == true)

        myFixture.addFileToProject("more-symbols.cmm", "PRIVATE &indexed\nENDDO\n")
        IndexingTestUtil.waitUntilIndexesAreReady(project)
        items.clear()
        contributor.processElementsWithName("&indexed", { item ->
            items.add(item)
            true
        }, FindSymbolParameters.wrap("&indexed", scope))
        assertEquals(2, items.size)
        items.clear()
        contributor.processElementsWithName("&indexed", { item ->
            items.add(item)
            false
        }, FindSymbolParameters.wrap("&indexed", scope))
        assertEquals("Navigate Symbol must stop when its consumer rejects further results", 1, items.size)
    }

    fun testCallHierarchyUsesRealIndexAndHonorsScope() {
        val child = myFixture.addFileToProject("child.cmm", "DO \"parent.cmm\"\nENDDO\n") as CmmFile
        val parent = myFixture.addFileToProject("parent.cmm", "DO \"child.cmm\"\nDO &runtime\nENDDO\n") as CmmFile
        val other = myFixture.addFileToProject("other.cmm", "ON ERROR DO \"child.cmm\"\nENDDO\n") as CmmFile
        IndexingTestUtil.waitUntilIndexesAreReady(project)
        val callees = CmmCallHierarchyQueries.callees(parent)
        assertEquals(1, callees.size)
        assertEquals(child.virtualFile, callees.first().file)
        assertEquals(parent.virtualFile, CmmCallHierarchyQueries.callees(child).first().file)
        val callers = CmmCallHierarchyQueries.callers(child)
        assertEquals(2, callers.size)
        assertEquals(1, CmmCallHierarchyQueries.callers(child,
                GlobalSearchScope.fileScope(project, other.virtualFile)).size)
        assertEquals(parent.virtualFile, CmmCallHierarchyQueries.callers(child,
                GlobalSearchScope.fileScope(project, parent.virtualFile)).first().file)
    }

    fun testRenderSettingsPreview() {
        for (width in intArrayOf(700, 480)) {
            val form = CmmSettingsConfigurable(project)
            try {
                val panel = form.createComponent()
                form.reset()
                val frame = javax.swing.JPanel(java.awt.BorderLayout())
                frame.border = javax.swing.BorderFactory.createEmptyBorder(16, 18, 16, 18)
                frame.add(panel, java.awt.BorderLayout.NORTH)
                frame.setSize(width, frame.preferredSize.height + 12)
                UIUtil.uiTraverser(frame).preOrderDfsTraversal().filter(java.awt.Container::class.java)
                        .forEach(java.awt.Container::doLayout)
                for (link in UIUtil.findComponentsOfType(panel, ActionLink::class.java)) {
                    val bounds = javax.swing.SwingUtilities.convertRectangle(link.parent, link.bounds, frame)
                    assertTrue("Link outside settings preview at " + width + "px: " + link.text + " " + bounds,
                            bounds.width > 0 && frame.bounds.contains(bounds))
                }
                val image = java.awt.image.BufferedImage(width, frame.height, java.awt.image.BufferedImage.TYPE_INT_RGB)
                val graphics = image.createGraphics()
                graphics.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
                frame.printAll(graphics)
                graphics.dispose()
                val previewDirectory = System.getenv("TRACE32_PREVIEW_DIR")
                val dir = if (previewDirectory == null) {
                    java.nio.file.Files.createTempDirectory("trace32-settings-preview")
                } else {
                    java.nio.file.Files.createDirectories(java.nio.file.Path.of(previewDirectory))
                }
                javax.imageio.ImageIO.write(image, "png", dir.resolve("settings-" + width + ".png").toFile())
            } finally {
                form.disposeUIResources()
            }
        }
    }

    fun testSettingsFormValidatesBeforeSavingAndRestoresSavedPaths() {
        val settings = CmmSettings.getInstance(project)
        settings.serverExecutable = "previous-t32ls"
        val changes = AtomicInteger()
        project.messageBus.connect(testRootDisposable).subscribe(CmmSettings.TOPIC, CmmSettings.Listener { changes.incrementAndGet() })
        val form = CmmSettingsConfigurable(project)
        try {
            val panel = form.createComponent()
            form.reset()
            val toggle = checkNotNull(UIUtil.findComponentOfType(panel, JCheckBox::class.java))
            val paths = UIUtil.findComponentsOfType(panel, TextFieldWithBrowseButton::class.java)
            val trace = checkNotNull(UIUtil.findComponentOfType(panel, javax.swing.JComboBox::class.java))
            assertEquals("CMM Scripts", form.displayName)
            assertFalse(trace.isEnabled)
            assertEquals(3, paths.size)
            val system = paths[0]
            val temporary = paths[1]
            val executable = paths[2]
            assertTrue(system.isEnabled)
            assertTrue(temporary.isEnabled)
            assertFalse(executable.isEnabled)
            assertEquals("previous-t32ls", executable.text)
            assertFalse(form.isModified)

            val root = checkNotNull(myFixture.tempDirFixture.getFile("")).path
            system.text = "  " + root + "  "
            toggle.doClick()
            assertTrue(executable.isEnabled)
            assertThrows(ConfigurationException::class.java, form::apply)
            assertFalse(settings.lspEnabled)
            assertEquals("", settings.systemDirectory)

            toggle.doClick()
            temporary.text = root + "/missing"
            assertThrows(ConfigurationException::class.java, form::apply)
            assertEquals(0, changes.get())
            temporary.text = ""
            form.apply()
            assertEquals(root, settings.systemDirectory)
            assertEquals("previous-t32ls", settings.serverExecutable)
            assertFalse(form.isModified)
            form.apply()
            assertEquals(1, changes.get())

            system.text = ""
            toggle.doClick()
            form.reset()
            assertEquals(root, system.text)
            assertFalse(toggle.isSelected)
            assertFalse(executable.isEnabled)
            assertFalse(form.isModified)

            val links = UIUtil.findComponentsOfType(panel, ActionLink::class.java)
                .filter { it.text == "Use project root" }
            assertEquals(2, links.size)
            links[1].doClick()
            assertEquals(".", temporary.text)
            assertEquals(root, system.text)
            assertEquals("", settings.temporaryDirectory)
            form.apply()
            assertEquals(".", settings.temporaryDirectory)
            toggle.doClick()
            assertTrue(trace.isEnabled)
            trace.selectedItem = "verbose"
            executable.text = myFixture.addFileToProject("bin/server", "").virtualFile.path
            form.apply()
            assertEquals("verbose", settings.traceLevel)
            assertContainsElements(CmmLspClientDescriptor(project).createCommandLine()
                    .parametersList.list, "--trace=verbose")
        } finally {
            form.disposeUIResources()
        }
    }

    fun testSettingsAndLspCommandDescriptor() {
        val settings = CmmSettings.getInstance(project)
        assertFalse(settings.lspEnabled)
        val file = configure("ENDDO\n")
        val directory = file.virtualFile.parent.path
        settings.serverExecutable = directory + "/server with spaces/t32ls.exe"
        settings.systemDirectory = directory + "/system"
        settings.temporaryDirectory = directory + "/temporary"
        val descriptor = CmmLspClientDescriptor(project)
        val command = descriptor.createCommandLine()
        assertEquals(settings.serverExecutable, command.exePath)
        assertTrue(command.parametersList.list.contains("--t32SystemDir=" + settings.systemDirectory))
        assertTrue(command.parametersList.list.contains("--t32TempDir=" + settings.temporaryDirectory))
        assertEquals("practice", descriptor.getLanguageId(file.virtualFile))
        assertTrue(descriptor.isSupportedFile(LightVirtualFile("script.CMMT")))
        assertFalse(descriptor.isSupportedFile(LightVirtualFile("unrelated.txt")))
        val restored = CmmSettings()
        restored.loadState(settings.getState())
        assertEquals(settings.getState(), restored.getState())
        settings.systemDirectory = "changed"
        assertTrue(settings.systemDirectory != restored.systemDirectory)
    }

    fun testLiveTemplatesArePackaged() {
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance()
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        checkNotNull(CmmFile::class.java.getResourceAsStream("/liveTemplates/CMM.xml")).use { stream ->
            assertEquals(6, factory.newDocumentBuilder().parse(stream).getElementsByTagName("template").length)
        }
    }

    private fun configure(text: String): CmmFile {
        return assertInstanceOf(myFixture.configureByText("test.cmm", text), CmmFile::class.java)
    }

    private fun assertCompletion(text: String, expected: String, present: Boolean) {
        configure(text)
        myFixture.complete(CompletionType.BASIC, 2)
        val variants = myFixture.lookupElementStrings
        assertEquals("Completion variants for $text: $variants", present, expected in variants.orEmpty())
    }

    private fun declaration(file: CmmFile, text: String): PsiElement {
        val leaf = checkNotNull(file.findElementAt(file.text.indexOf(text)))
        return assertInstanceOf(leaf.parent, CmmParserDefinition.Atom::class.java)
    }

    private fun assertReference(file: CmmFile, offset: Int, declarationOffset: Int) {
        val reference = checkNotNull(file.findReferenceAt(offset))
        val resolved = checkNotNull(reference.resolve())
        assertEquals(declarationOffset, resolved.textOffset)
    }
}
