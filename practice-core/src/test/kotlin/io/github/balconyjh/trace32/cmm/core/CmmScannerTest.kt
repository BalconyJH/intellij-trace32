package io.github.balconyjh.trace32.cmm.core

import io.github.balconyjh.trace32.cmm.core.CmmScanner.Kind.*
import java.util.Random
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scanner regressions and deterministic restart fuzzing without an IDE SDK. */
class CmmScannerTest {
    @Test
    fun commentsAndQuotedDelimiters() {
        assertTokens("; full line\r\nPRINT \"a;b//c\" // trailing\n", listOf(
                token(COMMENT, "; full line"), token(KEYWORD, "PRINT"),
                token(STRING, "\"a;b//c\""), token(COMMENT, "// trailing")))
    }

    @Test
    fun backslashesAndEscapedQuotes() {
        assertTokens("PRINT \"C:\\folder\\\"\nPRINT \"She said \"\"Hi!\"\"\"\n", listOf(
                token(KEYWORD, "PRINT"), token(STRING, "\"C:\\folder\\\""),
                token(KEYWORD, "PRINT"), token(STRING, "\"She said \"\"Hi!\"\"\"")))
    }

    @Test
    fun characterLiteralsAndUnterminatedStrings() {
        assertTokens("PRINT ' ' ';' \"unterminated\nPRINT 1\n", listOf(
                token(KEYWORD, "PRINT"), token(STRING, "' '"), token(STRING, "';'"),
                token(STRING, "\"unterminated"), token(KEYWORD, "PRINT"), token(NUMBER, "1")))
    }

    @Test
    fun caseSensitiveMacrosAndBooleanOperators() {
        assertTokens("PRIVATE &x &X &_value\nIF &x&&&X\n", listOf(
                token(KEYWORD, "PRIVATE"), token(MACRO, "&x"), token(MACRO, "&X"), token(MACRO, "&_value"),
                token(KEYWORD, "IF"), token(MACRO, "&x"), token(OPERATOR, "&&"), token(MACRO, "&X")))
    }

    @Test
    fun columnZeroLabelsAndMemoryAddresses() {
        assertTokens("start:\n GOTO start\n  not_label:\nData.Set D:0x100 %Long 0xFF\n", listOf(
                token(LABEL, "start:"), token(KEYWORD, "GOTO"), token(IDENTIFIER, "start"),
                token(IDENTIFIER, "not_label"), token(OPERATOR, ":"), token(COMMAND, "Data.Set"),
                token(IDENTIFIER, "D"), token(OPERATOR, ":"), token(NUMBER, "0x100"), token(OPERATOR, "%"),
                token(IDENTIFIER, "Long"), token(NUMBER, "0xFF")))
    }

    @Test
    fun numericUnitsExponentsAndRanges() {
        assertTokens("PRINT 0xFE 0b1010 12. 1.5 1MHz 1s 2e-3 0x0--0xFF\n", listOf(
                token(KEYWORD, "PRINT"), token(NUMBER, "0xFE"), token(NUMBER, "0b1010"), token(NUMBER, "12."),
                token(NUMBER, "1.5"), token(NUMBER, "1MHz"), token(NUMBER, "1s"), token(NUMBER, "2e-3"),
                token(NUMBER, "0x0"), token(OPERATOR, "--"), token(NUMBER, "0xFF")))
    }

    @Test
    fun commandsFunctionsAndBlockDelimiters() {
        assertTokens("SYStem.CPU CortexA53\nIF (STATE.RUN())\n(\nPRINT OS.PPD()\n)\n", listOf(
                token(COMMAND, "SYStem.CPU"), token(IDENTIFIER, "CortexA53"), token(KEYWORD, "IF"),
                token(LPAREN, "("), token(FUNCTION, "STATE.RUN"), token(LPAREN, "("), token(RPAREN, ")"),
                token(RPAREN, ")"), token(LPAREN, "("), token(KEYWORD, "PRINT"), token(FUNCTION, "OS.PPD"),
                token(LPAREN, "("), token(RPAREN, ")"), token(RPAREN, ")")))
    }

    @Test
    fun expressionSemicolonsAndTrailingComments() {
        assertTokens("Var.View flags[3];ast.count;i // comment\r\nPRINT 1 ; normal\n", listOf(
                token(COMMAND, "Var.View"), token(IDENTIFIER, "flags"), token(OPERATOR, "["), token(NUMBER, "3"),
                token(OPERATOR, "]"), token(OPERATOR, ";"), token(IDENTIFIER, "ast.count"), token(OPERATOR, ";"),
                token(IDENTIFIER, "i"), token(COMMENT, "// comment"), token(KEYWORD, "PRINT"),
                token(NUMBER, "1"), token(COMMENT, "; normal")))
    }

    @Test
    fun continuedExpressionStatements() {
        assertTokens("Var.View a \\\r\n ; b\r\nPRINT 1 ; comment", listOf(
                token(COMMAND, "Var.View"), token(IDENTIFIER, "a"), token(OPERATOR, "\\"), token(OPERATOR, ";"),
                token(IDENTIFIER, "b"), token(KEYWORD, "PRINT"), token(NUMBER, "1"), token(COMMENT, "; comment")))
    }

    @Test
    fun inlineLabelsAndAddresses() {
        assertTokens("label: PRINT 42\nD:0x100", listOf(
                token(LABEL, "label:"), token(KEYWORD, "PRINT"), token(NUMBER, "42"),
                token(IDENTIFIER, "D"), token(OPERATOR, ":"), token(NUMBER, "0x100")))
    }

    @Test
    fun parenthesizedMacrosAndWildcardNumbers() {
        assertTokens("PRINT &(value) 0y10x1 0xFFxx 0x0..0xFF\n", listOf(
                token(KEYWORD, "PRINT"), token(MACRO, "&(value)"), token(NUMBER, "0y10x1"),
                token(NUMBER, "0xFFxx"), token(NUMBER, "0x0"), token(OPERATOR, ".."), token(NUMBER, "0xFF")))
    }

    @Test
    fun recursiveMacros() {
        assertTokens("&&name=\"&source\"\n&&(_name) = 1\n", listOf(
                token(OPERATOR, "&"), token(MACRO, "&name"), token(OPERATOR, "="), token(STRING, "\"&source\""),
                token(OPERATOR, "&"), token(MACRO, "&(_name)"), token(OPERATOR, "="), token(NUMBER, "1")))
    }

    @Test
    fun backtickQuotedSymbols() {
        assertTokens("List.Java `<clinit>(); // text`\n", listOf(
                token(COMMAND, "List.Java"), token(STRING, "`<clinit>(); // text`")))
    }

    @Test
    fun binaryNumbersAndQualifiedAddressRanges() {
        assertTokens("PRINT 0y0011 0Y1X00 D:0x100..D:0x1FF\n", listOf(
                token(KEYWORD, "PRINT"), token(NUMBER, "0y0011"), token(NUMBER, "0Y1X00"),
                token(IDENTIFIER, "D"), token(OPERATOR, ":"), token(NUMBER, "0x100"), token(OPERATOR, ".."),
                token(IDENTIFIER, "D"), token(OPERATOR, ":"), token(NUMBER, "0x1FF")))
    }

    @Test
    fun documentedCatalogEntriesAndAliases() {
        check(CmmCatalog.isKeyword("pRiVaTe"), "Case-insensitive keywords")
        check(!CmmCatalog.isKeyword("CPU"), "Argument is not a keyword")
        check(CmmCatalog.entries().any { it.name == "OS.PPD" && it.function }, "Function catalog")
        check(CmmCatalog.entries().any { it.name == "SYStem.CPU" && !it.function }, "Command catalog")
        check(CmmCatalog.isKeyword("rpt"), "Documented repeat alias")
        check(CmmCatalog.canonicalName("sys.cpu") == "SYStem.CPU", "Segment alias resolves to canonical command")
        check(CmmCatalog.canonicalName("d.load.e") == "Data.Load.Elf", "Documented command segment aliases")
        check(CmmCatalog.find("d.l.e") == null, "Unspecified partial command is not accepted as an alias")
        check(CmmCatalog.entries().size >= 180, "Expanded documented catalog")
    }

    @Test
    fun deterministicRestartFuzzing() {
        val random = Random(0xC33)
        val alphabet = "abcDEF_012xy. &;/'\"`\\\r\n\t:=()[]+-!%"
        repeat(350) {
            val source = buildString {
                repeat(random.nextInt(250)) { append(alphabet[random.nextInt(alphabet.length)]) }
            }
            assertRestartable(source)
        }
    }

    @Test
    fun repositoryCorpusIsRestartable() {
        for (resource in listOf(
                "/corpus/child.cmm", "/corpus/continuations.cmm", "/corpus/control-flow.cmm",
                "/corpus/literals.cmm", "/corpus/paths.cmm", "/corpus/scopes.cmm",
                "/examples/child.cmm", "/examples/editor-demo.cmm")) {
            val stream = checkNotNull(javaClass.getResourceAsStream(resource)) { "Missing synthetic scanner fixture: $resource" }
            stream.bufferedReader(Charsets.UTF_8).use { reader ->
                assertRestartable(reader.readText())
            }
        }
    }

    private data class Expected(val kind: CmmScanner.Kind, val text: String)

    private fun token(kind: CmmScanner.Kind, text: String): Expected = Expected(kind, text)

    private fun assertTokens(source: String, expected: List<Expected>) {
        val actual = CmmScanner.scan(source)
            .filter { it.kind != WHITESPACE }
            .map { Expected(it.kind, source.substring(it.start, it.end)) }
        check(expected == actual, "Tokens differ for $source\nExpected: $expected\nActual: $actual")
        assertRestartable(source)
    }

    private fun assertRestartable(source: String) {
        val full = CmmScanner.scan(source)
        var end = 0
        for (token in full) {
            check(token.start == end && token.end > token.start, "Scanner lost text or made no progress")
            end = token.end
        }
        check(end == source.length, "Scanner did not reach end of input")
        for (i in full.indices) {
            val from = full[i]
            val restarted = CmmScanner(source, from.start, source.length, from.state)
            val tail = generateSequence(restarted::next).toList()
            check(full.subList(i, full.size) == tail, "Incremental restart differs at ${from.start} in $source")
        }
    }

    private fun check(condition: Boolean, message: String) {
        assertTrue(message, condition)
    }
}
