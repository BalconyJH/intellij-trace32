package io.github.balconyjh.trace32.cmm

import com.intellij.psi.tree.IElementType
import io.github.balconyjh.trace32.cmm.core.CmmScanner
import org.junit.Test

/** Editing regressions that do not require a live IntelliJ application. */
class CmmEditorTest {
    private var checks = 0

    private data class Token(val type: IElementType, val start: Int, val end: Int, val state: Int)

    @Test
    fun editorRegressions() {
        val source = "PRIVATE &name\nPRINT \"Hello &(name) and &name\" // comment\nPRINT `symbol`\n"
        val tokens = lex(source, 0, 0)
        check(tokens.count { it.type == CmmTypes.of(CmmScanner.Kind.MACRO) } == 3,
                "macros are individually colored inside quoted strings")
        check(tokens.any { source.substring(it.start, it.end) == "&(name)" }, "parenthesized macro span preserved")
        var cursor = 0
        for ((index, token) in tokens.withIndex()) {
            check(cursor == token.start, "highlight tokens losslessly cover input")
            cursor = token.end
            check(lex(source, token.start, token.state) == tokens.subList(index, tokens.size),
                    "highlight restarts reconstruct quote context")
        }
        check(cursor == source.length, "highlight covers final newline")
        val quotes = "PRINT \"Hello &name\""
        check(CmmQuoteHandler.quoteRole(quotes, 6) == 1, "opening quote classification")
        check(CmmQuoteHandler.quoteRole(quotes, quotes.length - 1) == -1, "closing quote after macro is not mistaken for a literal")
        check(CmmQuoteHandler.quoteRole("PRINT \"a\"\"b\"", 8) == 0, "doubled quote is an escape")
        check(CmmQuoteHandler.quoteRole("PRINT \"a\"\"", 9) == 0, "trailing doubled quote does not close a literal")
        check(CmmScanner.scan(source).filter { it.kind == CmmScanner.Kind.STRING }.any { source.substring(it.start, it.end).contains("&(name)") },
                "parser string tokens remain whole")
        check(CmmDocumentation.signature("DO")?.contains("<script>") == true, "script signature")
        check(CmmDocumentation.signature("SYS.CPU")?.contains("<cpu>") == true, "official alias documentation")
        check(CmmDocumentation.html("PRIVATE")?.contains("&lt;macro&gt;") == true, "documentation escapes signature HTML")
        check(CmmDocumentation.html("Vendor.Unknown") == null, "unknown command not invented")
        check(CmmDocumentation.options("D.Load.E").contains("/NoCODE"), "options use validated official aliases")
        check(CmmAnnotator.inspect("PRIVATE &value\nIF &value\n(\n PRINT \"ok\"\n)\n").isEmpty(), "valid macro block has no diagnostic")
        check(CmmAnnotator.inspect("PRINT \"unterminated\n").any { it.message.contains("Unterminated") }, "unterminated string diagnostic")
        check(CmmAnnotator.inspect("PRINT \"a\"\"b\"\n").isEmpty(), "doubled quote is not an unterminated literal")
        check(CmmAnnotator.inspect("PRINT unknown()\nVendor.Command &external\n").isEmpty(), "unknown runtime constructs remain accepted")
        check(CmmAnnotator.inspect("GOTO missing\n").size == 1, "static missing local target diagnostic")
        check(CmmAnnotator.inspect("GOTO prefix&suffix\nJUMPTO external\n").isEmpty(), "dynamic and stack targets are not falsely diagnosed")
        check(CmmAnnotator.inspect("same:\nPRINT 1\nsame:\n").any { it.message.contains("Duplicate") }, "duplicate label diagnostic")
        check(CmmAnnotator.inspect("IF TRUE()\n(\n").any { it.message.contains("opening") }, "unclosed block diagnostic")
        check(CmmAnnotator.inspect(")\n").any { it.message.contains("closing") }, "extra closing block diagnostic")
        val formatting = "IF TRUE()\n(\nPRINT \"a  b\"\n(\nDO \"my file.cmm\"\n)\n)\nlabel:\n  PRINT 1\n"
        val lines = CmmFormattingModelBuilder.lines(formatting, 4)
        check(lines.map(CmmFormattingModelBuilder.Line::spaces) == listOf(0, 0, 4, 4, 8, 4, 0, 0, 0), "nested block indentation and column-zero labels")
        check(lines[2].textRange.substring(formatting) == "PRINT \"a  b\"", "formatter line blocks preserve internal whitespace")
        val continued = "DO \\\n       \"child.cmm\"\n"
        check(CmmFormattingModelBuilder.lines(continued, 4)[1].spaces == 7, "continuation indentation preserved")
        val comments = "// one\n// two\nPRINT 1\n"
        check(CmmFormattingModelBuilder.lines(comments, 4).all { it.spaces == 0 }, "comment folds do not affect block indentation")
        println("PASS $checks editor regression checks")
    }

    private fun lex(text: String, start: Int, state: Int): List<Token> {
        val lexer = CmmHighlightingLexer()
        lexer.start(text, start, text.length, state)
        val result = ArrayList<Token>()
        while (lexer.tokenType != null) {
            result.add(Token(checkNotNull(lexer.tokenType), lexer.tokenStart, lexer.tokenEnd, lexer.state))
            lexer.advance()
        }
        return result
    }

    private fun check(condition: Boolean, message: String) {
        checks++
        if (!condition) throw AssertionError(message)
    }
}
