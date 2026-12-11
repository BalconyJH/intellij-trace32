package io.github.balconyjh.trace32.cmm.core

import org.junit.Assert.assertTrue
import org.junit.Test

/** Semantic regressions that run without an IntelliJ application. */
class CmmModelTest {
    @Test
    fun labelsAndEvents() {
        val text = "ON ERROR GOTO failed\r\nGOSUB initMem\r\nGOTO missing\r\n" +
            "SUBROUTINE initMem\r\n(\r\n RETURN\r\n)\r\nfailed:\r\nENDDO\r\n"
        val model = CmmModel.parse(text)
        check(model.symbols().count { !it.macro } == 2, "label and SUBROUTINE definitions")
        check(resolve(model, "failed", false, 0)?.start == text.indexOf("failed:"), "ON ERROR target resolves forward")
        check(resolve(model, "initMem", false, 0)?.start == text.indexOf("initMem", text.indexOf("SUBROUTINE")), "GOSUB subroutine resolves")
        check(resolve(model, "missing", false, 0) == null, "unknown label remains unresolved")
        check(CmmModel.parse("GOTO 102.\nGOTO &target\n").references().none { !it.macro }, "line-number and dynamic targets are not labels")
        check(CmmModel.parse("PRINT GOTO target\n").references().isEmpty(), "argument named GOTO is not a branch")
    }

    @Test
    fun macrosAndScopes() {
        val text = "PRIVATE &value &Value\n&value=1\nPRINT &value &Value &missing\n" +
            "IF TRUE()\n(\n PRIVATE &value\n PRINT &value\n)\nPRINT &value\n" +
            "&implicit=1\n&implicit=2\nPRINT \"&implicit &Value\"\n"
        val model = CmmModel.parse(text)
        val value = resolve(model, "&value", true, 0)
        check(value != null && value.start == text.indexOf("&value"), "assignment resolves to explicit declaration")
        val upper = resolve(model, "&Value", true, 0)
        check(upper != null && upper.start == text.indexOf("&Value"), "case-distinct macro resolves separately")
        check(resolve(model, "&missing", true, 0) == null, "unknown macro remains unresolved")
        val inner = text.indexOf("&value", text.indexOf(" PRIVATE"))
        val innerReference = model.references().first { it.name == "&value" && it.start > inner }
        check(model.resolve(innerReference)?.start == inner, "nested lexical declaration shadows outer")
        val outerReference = model.references().first { it.name == "&value" && it.start > text.indexOf(")\nPRINT") }
        check(model.resolve(outerReference)?.start == checkNotNull(value).start, "inner scope does not leak")
        check(model.symbols().count { it.name == "&implicit" } == 1, "reassignments are not duplicate definitions")
        check(model.references().any { it.name == "&implicit" && text[it.start - 1] == '\"' }, "string interpolation has macro reference")
        check(CmmModel.parse("PRINT &future\nPRIVATE &future\n").resolve(CmmModel.Reference(6, 13, "&future", true)) == null, "future declaration is not visible before execution")
    }

    @Test
    fun eventActionSlots() {
        val source = "ON ERROR DO recover.cmm\nGLOBALON CMD custom DO custom.cmm\n" +
            "ON TIME 0.2s DO delayed.cmm\nGLOBALON TIME &delay DO timed.cmm\n" +
            "start: ON ERROR \\\n DO continued.cmm\n" +
            "ON ERROR GOTO failed\nON CMD DO GOSUB handler\nON TIME 1.s JUMPTO failed\n" +
            "failed:\nSUBROUTINE handler\n"
        val model = CmmModel.parse(source)
        check(model.scriptPaths().map { it.path } == listOf("recover.cmm", "custom.cmm", "delayed.cmm", "timed.cmm", "continued.cmm"),
                "documented event action slots, timed events, inline labels and continuation")
        check(model.references().count { !it.macro } == 3,
                "only actual event branch actions introduce label references")
        check(resolve(model, "handler", false, 0)?.start == source.lastIndexOf("handler"),
                "CMD event argument named DO is not mistaken for an action")
        for (path in model.scriptPaths()) {
            check(source.substring(path.start, path.end) == path.path, "event path source offsets")
        }

        for (fake in listOf("ON ERROR PRINT DO fake.cmm", "ON ERROR PRINT GOTO fake",
                "GLOBALON CMD custom EXECute PRINT DO fake.cmm", "GLOBALON CMD custom EXECute PRINT GOTO fake",
                "ON ERROR PRINT \"DO fake.cmm\"", "GLOBALON CMD custom EXECute PRINT \"GOTO fake\"",
                "ON CMD DO", "ON TIME", "ON ERROR", "GLOBALON CMD custom EXECute DO fake.cmm")) {
            val ignored = CmmModel.parse(fake + "\n")
            check(ignored.scriptPaths().isEmpty(), "non-action DO cannot introduce a script path: " + fake)
            check(ignored.references().none { !it.macro },
                    "non-action GOTO cannot introduce a label reference: " + fake)
        }

        val aliases = "ChDir.DO first.cmm\nCD.DO second.cmm\ncd.do third.cmm\n" +
            "ChDir.RUN unsupported.cmm\nCD.RUN unsupported.cmm\nChDir.PEDIT edit.cmm\n"
        check(CmmCatalog.canonicalName("CD.DO").equals("ChDir.DO", ignoreCase = true), "CD.DO is the catalog's documented alias")
        check(CmmModel.parse(aliases).scriptPaths().map { it.path } == listOf("first.cmm", "second.cmm", "third.cmm"),
                "only documented ChDir.DO/CD.DO script-call aliases are accepted")
    }

    @Test
    fun folding() {
        val text = "IF (STATE.RUN())\n( // block\n PRINT \"( )\"\n WHILE TRUE()\n (\n  PRINT 1. ; )\n )\n)\nPRINT FUNC(1.)\n"
        val model = CmmModel.parse(text)
        check(model.folds().size == 2, "only nested multiline statement blocks fold")
        check(model.folds()[0].start == text.indexOf("( //"), "outer block starts at statement parenthesis")
        for (fold in model.folds()) {
            check(text[fold.start] == '(' && text[fold.end - 1] == ')', "fold includes matching delimiters")
        }
        val commentsOnly = CmmModel.parse("PRINT \"(\"\n; (\n// )\nPRINT ')'; )\n")
        check(commentsOnly.folds().size == 1, "comment run folds without interpreting its parentheses")
        check(CmmModel.parse("REPEAT\n(\n PRINT 1.\n) WHILE TRUE()\n").folds().size == 1, "REPEAT close with condition folds")
    }

    @Test
    fun scriptPaths() {
        val text = "PRIVATE &directory\n&directory=OS.PPD()\nDO \"&directory/prepare.cmm\"\n" +
            "RUN \"sub folder/launch.cmm\" arg\nDO C:\\project\\script.cmm\n" +
            "ON ERROR DO recover.cmm\nGLOBALON CMD custom DO \"~~/tools/reset.cmm\"\n" +
            "&directory=OS.PWD()\nDO \"&directory/later.cmm\"\nDO &runtime\nDO noextension\n"
        val model = CmmModel.parse(text)
        val paths = model.scriptPaths()
        check(paths.size == 8, "script commands and event actions have paths")
        check(paths[0].path == "./prepare.cmm", "OS.PPD assignment resolves directory alias")
        check(text.substring(paths[0].start, paths[0].end) == "&directory/prepare.cmm", "path range preserves source without quotes")
        check(paths[1].path == "sub folder/launch.cmm", "spaces inside quoted path preserved")
        check(paths[2].path == "C:\\project\\script.cmm", "Windows unquoted path preserved")
        check(paths[3].path == "recover.cmm", "event script path extracted")
        check(paths[4].path == "~~/tools/reset.cmm", "Lauterbach TRACE32® root is not guessed")
        check(paths[5].path == "&directory/later.cmm", "reassignment invalidates directory alias")
        check(paths[6].path == "&runtime", "runtime-only macro path retained unresolved")
        check(paths[7].path == "noextension", "missing extension retained for IDE resolver")
        val scoped = "PRIVATE &dir\n&dir=OS.PPD()\nIF TRUE()\n(\n PRIVATE &dir\n DO \"&dir/x.cmm\"\n)\nDO \"&dir/y.cmm\"\n"
        check(CmmModel.parse(scoped).scriptPaths()[0].path == "&dir/x.cmm", "shadowed directory alias is not inherited")
        check(CmmModel.parse(scoped).scriptPaths()[1].path == "./y.cmm", "outer directory alias restored after block")
        val conditionalMutation = "PRIVATE &dir\n&dir=OS.PPD()\nIF TRUE()\n(\n &dir=OS.PWD()\n)\nDO \"&dir/x.cmm\"\n"
        check(CmmModel.parse(conditionalMutation).scriptPaths()[0].path == "&dir/x.cmm", "conditional mutation invalidates a previously static directory alias")
        val returnedDirectory = "PRIVATE &dir\n&dir=OS.PPD()\nRETURNVALUES &dir\nDO \"&dir/x.cmm\"\n"
        check(CmmModel.parse(returnedDirectory).scriptPaths()[0].path == "&dir/x.cmm", "returned values invalidate directory alias")
    }

    @Test
    fun noInventedSymbols() {
        val text = "; PRIVATE &comment\n// fake:\nPRINT \"GOTO fake; PRIVATE &text\"\nPRINT \"DO false.cmm\"\n" +
            "Var.View source;field\nDO real.cmm ; GOTO absent\n"
        val model = CmmModel.parse(text)
        check(model.symbols().isEmpty(), "comments and strings do not declare symbols")
        check(model.references().size == 1 && model.references()[0].name == "&text", "only string macro interpolation is a reference")
        check(model.scriptPaths().size == 1 && model.scriptPaths()[0].path == "real.cmm", "comments and strings do not introduce script paths")
    }

    @Test
    fun malformedInput() {
        check(CmmModel.parse("").symbols().isEmpty(), "empty file")
        check(CmmModel.parse("GOTO\nDO\nPRIVATE\n(\n").references().isEmpty(), "incomplete edit is tolerated")
        check(CmmModel.parse("DO // comment\nDO ; comment\n").scriptPaths().isEmpty(), "missing path before comment is tolerated")
        check(CmmModel.parse("DO \"unfinished.cmm\n").scriptPaths().size == 1, "unfinished quoted path remains navigable")
    }

    @Test
    fun continuedCommands() {
        val text = "PRIVATE &first \\\r\n &second\r\nPRINT &second\r\nGOTO \\\n done\nDO \\\n \"prepare.cmm\"\ndone:\nENDDO\n"
        val model = CmmModel.parse(text)
        check(model.symbols().any { it.name == "&second" }, "continued declaration")
        check(resolve(model, "&second", true, 0) != null, "continued macro navigation")
        check(resolve(model, "done", false, 0)?.start == text.indexOf("done:"), "continued branch target")
        check(model.scriptPaths()[0].path == "prepare.cmm", "continued script path")
        check(text.substring(model.scriptPaths()[0].start, model.scriptPaths()[0].end) == "prepare.cmm", "continued path source offsets")
    }

    @Test
    fun parenthesizedAndRecursiveMacros() {
        val text = "PRIVATE &name &directory\n&&name=\"expanded\"\nPRINT &(name) \"&(name)\"\n" +
            "&(directory)=OS.PPD()\nCD.DO \"&(directory)/prepare.cmm\"\n" +
            "&&implicit=1\nPRINT &(implicit)\n"
        val model = CmmModel.parse(text)
        check(model.symbols().count { it.name == "&name" } == 1, "recursive assignment does not redeclare macro")
        for (ref in model.references()) {
            if (ref.name == "&name") check(model.resolve(ref)?.start == text.indexOf("&name"), "both macro spellings resolve to one declaration")
        }
        check(model.references().any { text.substring(it.start, it.end) == "&(name)" }, "parenthesized macro source range remains complete")
        check(model.scriptPaths()[0].path == "./prepare.cmm", "parenthesized directory macro and CD.DO alias resolve")
        check(resolve(model, "&implicit", true, 0) != null, "recursive assignment can define an implicit macro")
        check(CmmModel.parse("PRIVATE &(value)\nPRINT &value\n").symbols()[0].name == "&value", "declaration spelling normalizes symbol name")
        check(CmmModel.parse("List.Java `fake: ()`\n").symbols().isEmpty(), "quoted source symbol cannot declare PRACTICE label")
    }

    @Test
    fun commentFolds() {
        val text = "// first\r\n  // second\r\nPRINT 1 // trailing\r\n// alone\r\n\r\n; next\r\n; last\r\n"
        val folds = CmmModel.parse(text).folds()
        check(folds.size == 2, "only adjacent standalone comment lines form folds")
        check(text.substring(folds[0].start, folds[0].end) == "// first\r\n  // second", "comment fold exact range")
        check(text.substring(folds[1].start, folds[1].end) == "; next\r\n; last", "blank line separates comment runs")
    }

    private fun resolve(model: CmmModel, name: String, macro: Boolean, occurrence: Int): CmmModel.Symbol? {
        val reference = model.references().filter { it.macro == macro && it.name == name }
            .getOrNull(occurrence) ?: throw AssertionError("Missing reference $name")
        return model.resolve(reference)
    }

    private fun check(condition: Boolean, detail: String) {
        assertTrue(detail, condition)
    }
}
