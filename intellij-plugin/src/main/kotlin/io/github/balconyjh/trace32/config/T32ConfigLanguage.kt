package io.github.balconyjh.trace32.config

import com.intellij.codeInsight.generation.IndentedCommenter
import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.extapi.psi.PsiFileBase
import com.intellij.icons.AllIcons
import com.intellij.lang.ASTNode
import com.intellij.lang.Language
import com.intellij.lang.ParserDefinition
import com.intellij.lang.PsiParser
import com.intellij.lexer.Lexer
import com.intellij.openapi.fileTypes.FileTypeRegistry
import com.intellij.openapi.fileTypes.LanguageFileType
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.io.ByteSequence
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.FileViewProvider
import com.intellij.psi.tree.IFileElementType
import com.intellij.psi.tree.TokenSet

object T32ConfigLanguage : Language("T32Config") {
    override fun getDisplayName() = "T32 Startup Configuration"
}

object T32ConfigFileType : LanguageFileType(T32ConfigLanguage) {
    override fun getName() = "T32 Startup Configuration"
    override fun getDescription() = "T32 startup configuration"
    override fun getDefaultExtension() = "t32"
    override fun getIcon() = AllIcons.FileTypes.Config
}

class T32ConfigDetector : FileTypeRegistry.FileTypeDetector {
    override fun detect(file: VirtualFile, firstBytes: ByteSequence, firstCharsIfText: CharSequence?) =
        if (firstCharsIfText != null && file.extension.equals("t32", true) && !file.name.equals("license.t32", true)
            && isStartupConfig(firstCharsIfText)) T32ConfigFileType else null

    private fun isStartupConfig(text: CharSequence): Boolean {
        val first = text.removePrefix("\uFEFF").lineSequence().firstOrNull { it.isNotBlank() && !it.startsWith(';') }
            ?: return false
        return (first.contains('=') && first.substringBefore('=').uppercase() in T32ConfigCatalog.sections)
            || first.startsWith("\$INCLUDE ") || first.startsWith("\$INCLUDE\t")
    }

    override fun getDesiredContentPrefixLength() = 8192
}

class T32ConfigParserDefinition : ParserDefinition {
    private val fileType = IFileElementType(T32ConfigLanguage)
    override fun getFileNodeType() = fileType
    override fun createLexer(project: Project?): Lexer = T32ConfigLexer()
    override fun createParser(project: Project?) = PsiParser { root, builder ->
        val file = builder.mark()
        while (!builder.eof()) builder.advanceLexer()
        file.done(root)
        builder.treeBuilt
    }
    override fun createElement(node: ASTNode) = ASTWrapperPsiElement(node)
    override fun getCommentTokens() = TokenSet.create(T32ConfigTokens.COMMENT)
    override fun getStringLiteralElements() = TokenSet.EMPTY
    override fun createFile(viewProvider: FileViewProvider) = object : PsiFileBase(viewProvider, T32ConfigLanguage) {
        override fun getFileType() = T32ConfigFileType
    }
}

class T32ConfigCommenter : IndentedCommenter {
    override fun forceIndentedLineComment() = false
    override fun getLineCommentPrefix() = ";"
    override fun getBlockCommentPrefix(): String? = null
    override fun getBlockCommentSuffix(): String? = null
    override fun getCommentedBlockCommentPrefix(): String? = null
    override fun getCommentedBlockCommentSuffix(): String? = null
}
