package io.github.balconyjh.trace32.cmm

import org.junit.Test

/** Command-position completion and binding-preserving rename regressions. */
class CmmCompletionRenameTest {
    private var checks = 0

    @Test
    fun completionAndRenameRegressions() {
        path("DO chi", "chi", false)
        path("DO ", "", false)
        path("DO \"sub dir/chi", "sub dir/chi", true)
        path("DO 'sub dir/chi", "sub dir/chi", true)
        path("RUN C:\\scripts\\chi", "C:/scripts/chi", false)
        path("CD.DO chi", "chi", false)
        path("ChDir.DO chi", "chi", false)
        noPath("ChDir.RUN chi")
        noPath("CD.RUN chi")
        path("ON ERROR DO chi", "chi", false)
        path("GLOBALON CMD custom DO chi", "chi", false)
        path("ON CMD DO DO chi", "chi", false)
        path("ON TIME 5.0s DO chi", "chi", false)
        path("again: DO chi", "chi", false)
        path("DO \\\n    chi", "chi", false)
        path("ON ERROR \\\n DO chi", "chi", false)
        noPath("PRINT DO chi")
        noPath("PRINT \"please DO chi")
        noPath("ON ERROR PRINT DO chi")
        noPath("GLOBALON CMD custom EXECute PRINT DO chi")
        noPath("// DO chi")
        noPath("DO chi // comment")
        noPath("DO \"child.cmm\" argument")
        noPath("DO 'child.cmm' argument")
        noPath("DO child.cmm argument")
        noPath("PRINT 1. \\\n DO chi")
        noPath("DO")

        conflict("PRIVATE &a &b\nPRINT &a &b\n", "&a", "b", true, "same scope declaration collision")
        conflict("first:\nGOTO first\nsecond:\n", "first", "second", true, "duplicate label collision")
        conflict("GOTO first\nfirst:\n", "first:", "longer", false, "valid label rename updates forward jump")
        conflict("PRIVATE &a &A\nPRINT &a &A\n", "&a", "A", true, "exact-case existing name collides")
        conflict("PRIVATE &a\nPRINT &(a) &a\n", "&a", "fresh", false, "valid quoted and bare macro rename")
        conflict("PRIVATE &(a)\nPRINT \"&(a) &a\"\n&a=1\n", "&(a)", "fresh", false,
                "parenthesized declaration and both string reference forms")
        conflict("PRIVATE &a\nPRINT &a\n", "&a", "a", false, "unchanged name is accepted")
        conflict("PRIVATE &a\nPRINT &b\n", "&a", "b", true, "rename cannot capture an unresolved reference")
        conflict("IF TRUE()\n(\n PRIVATE &a\n PRINT &a\n)\nIF TRUE()\n(\n PRIVATE &b\n PRINT &b\n)\n",
                "&a", "b", false, "disjoint sibling scopes are allowed")
        conflict("PRIVATE &a\nIF TRUE()\n(\n PRIVATE &b\n PRINT &a &b\n)\n", "&a", "b", true,
                "nested declaration cannot capture renamed uses")
        conflict("PRIVATE &b\nIF TRUE()\n(\n PRIVATE &a\n PRINT &b &a\n)\n", "&a", "b", true,
                "rename cannot capture existing outer uses")
        conflict("PRIVATE &A\nPRINT &A\n", "&A", "a", false, "case-only rename allowed without collision")
        val direct = "PRIVATE &a &b\n"
        check(CmmRenameProcessor.conflict(direct, direct.indexOf("&a"), "b", false) != null,
                "declaration-only guard catches duplicate without usage mutation")
        println("PASS $checks completion/rename checks")
    }

    private fun path(source: String, expected: String, quoted: Boolean) {
        val context = checkNotNull(CmmCompletionContributor.pathContext(source, source.length)) { "Missing path context: $source" }
        check(context.typed == expected && context.quoted == quoted,
                "script path context: " + source.replace('\n', ' '))
        check(quoted && "\"'".indexOf(source[context.start]) >= 0
                || !quoted && source.substring(context.start).startsWith(expected.replace('/', '\\'))
                || source.substring(context.start) == expected, "path insertion range")
    }

    private fun noPath(source: String) {
        check(CmmCompletionContributor.pathContext(source, source.length) == null,
                "no path completion: " + source.replace('\n', ' '))
    }

    private fun conflict(text: String, target: String, name: String, expected: Boolean, message: String) {
        check((CmmRenameProcessor.conflict(text, text.indexOf(target), name) != null) == expected, message)
    }

    private fun check(value: Boolean, message: String) {
        checks++
        if (!value) throw AssertionError(message)
    }
}
