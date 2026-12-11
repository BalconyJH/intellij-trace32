package io.github.balconyjh.trace32.config

import com.intellij.lexer.LexerBase
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors as Colors
import com.intellij.openapi.fileTypes.SyntaxHighlighterBase
import com.intellij.openapi.fileTypes.SyntaxHighlighterFactory
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType

internal object T32ConfigTokens {
    val COMMENT = IElementType("T32_COMMENT", T32ConfigLanguage)
    val SECTION = IElementType("T32_SECTION", T32ConfigLanguage)
    val KEY = IElementType("T32_KEY", T32ConfigLanguage)
    val DIRECTIVE = IElementType("T32_DIRECTIVE", T32ConfigLanguage)
    val EQUALS = IElementType("T32_EQUALS", T32ConfigLanguage)
    val VALUE = IElementType("T32_VALUE", T32ConfigLanguage)
    val PARAMETER = IElementType("T32_PARAMETER", T32ConfigLanguage)
}

internal class T32ConfigLexer : LexerBase() {
    private var input: CharSequence = ""
    private var limit = 0
    private var start = 0
    private var end = 0
    private var state = LINE_START
    private var nextState = LINE_START
    private var type: IElementType? = null

    override fun start(buffer: CharSequence, startOffset: Int, endOffset: Int, initialState: Int) {
        input = buffer
        limit = endOffset
        end = startOffset
        nextState = initialState
        advance()
    }
    override fun getState() = state
    override fun getTokenType() = type
    override fun getTokenStart() = start
    override fun getTokenEnd() = end
    override fun getBufferSequence() = input
    override fun getBufferEnd() = limit

    override fun advance() {
        start = end
        state = nextState
        type = if (start < limit) readToken() else null
    }

    private fun readToken(): IElementType {
        val first = input[end++]
        if (first == '\n' || first == '\r') {
            if (first == '\r' && end < limit && input[end] == '\n') end++
            nextState = LINE_START
            return TokenType.WHITE_SPACE
        }
        if (state == LINE_START && first == ';') {
            while (end < limit && input[end] != '\r' && input[end] != '\n') end++
            return T32ConfigTokens.COMMENT
        }
        if (state != VALUE && first in " \t") {
            while (end < limit && input[end] in " \t") end++
            if (state == LINE_START) nextState = INDENTED
            return TokenType.WHITE_SPACE
        }
        if (state != VALUE && first == '=') {
            nextState = VALUE
            return T32ConfigTokens.EQUALS
        }
        if (state == LINE_START || state == INDENTED) {
            while (end < limit && input[end] !in " \t=\r\n") end++
            nextState = AFTER_KEY
            val key = input.subSequence(start, end).toString().uppercase()
            return when (key) {
                "\$INCLUDE" -> T32ConfigTokens.DIRECTIVE
                in T32ConfigCatalog.sections -> T32ConfigTokens.SECTION
                else -> T32ConfigTokens.KEY
            }
        }
        if (first == '$' && end < limit && input[end] == '{') {
            var close = end + 1
            while (close < limit && input[close] !in "}\r\n$") close++
            if (close > end + 1 && close < limit && input[close] == '}') {
                end = close + 1
                return T32ConfigTokens.PARAMETER
            }
        }
        while (end < limit && input[end] !in "\r\n$" && (state == VALUE || input[end] != '=')) end++
        return T32ConfigTokens.VALUE
    }

    private companion object {
        const val LINE_START = 0
        const val INDENTED = 1
        const val AFTER_KEY = 2
        const val VALUE = 3
    }
}

class T32ConfigHighlighterFactory : SyntaxHighlighterFactory() {
    override fun getSyntaxHighlighter(project: Project?, virtualFile: VirtualFile?) = object : SyntaxHighlighterBase() {
        override fun getHighlightingLexer() = T32ConfigLexer()
        override fun getTokenHighlights(tokenType: IElementType) = pack(when (tokenType) {
            T32ConfigTokens.COMMENT -> Colors.LINE_COMMENT
            T32ConfigTokens.SECTION, T32ConfigTokens.DIRECTIVE -> Colors.KEYWORD
            T32ConfigTokens.KEY -> Colors.INSTANCE_FIELD
            T32ConfigTokens.EQUALS -> Colors.OPERATION_SIGN
            T32ConfigTokens.VALUE -> Colors.STRING
            T32ConfigTokens.PARAMETER -> Colors.LOCAL_VARIABLE
            else -> null
        })
    }
}
