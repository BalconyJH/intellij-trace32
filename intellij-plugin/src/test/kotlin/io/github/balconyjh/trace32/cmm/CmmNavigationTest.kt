package io.github.balconyjh.trace32.cmm

import io.github.balconyjh.trace32.cmm.navigation.CmmNavigationData
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import org.junit.Test

/** Content-index and static script resolution tests; does not require a running IDE. */
class CmmNavigationTest {
    private var checks = 0

    @Test
    fun navigationRegressions() {
        val source = "PRIVATE &name &directory\n&directory=OS.PPD()\n" +
            "IF TRUE()\n(\n PRIVATE &(name)\n)\n" +
            "SUBROUTINE initialize\n(\n RETURN\n)\n" +
            "DO \"&directory/child.cmm\"\nRUN static\nDO &runtime\nDO \"prefix&suffix.cmm\"\n" +
            "ON ERROR DO \"~~/recover.cmm\"\nfailed:\nENDDO\n"
        val data = CmmNavigationData.indexText(source)
        val macros = data.getValue("symbol:&name")
        check(macros.size == 2, "project index preserves scoped duplicate macro names")
        check(macros[0].offset == source.indexOf("&name"), "symbol offsets are source offsets")
        check(macros[1].value == "&name", "parenthesized macro is indexed canonically")
        check(macros.all(CmmNavigationData.Entry::macro), "macro symbol type retained")
        check(data.containsKey("symbol:initialize"), "subroutine project symbol")
        check(data.containsKey("symbol:failed"), "label project symbol")
        val calls = data.getValue(CmmNavigationData.CALLS_KEY)
        check(calls.size == 3, "dynamic macro calls excluded from static graph")
        check(calls.any { it.value == "./child.cmm" }, "known OS.PPD macro becomes static call")
        check(calls.any { it.value == "static" }, "extensionless call preserved for resolver")
        check(calls.any { it.value == "~~/recover.cmm" }, "configured root stays symbolic in content index")
        check(CmmNavigationData.indexText("PRINT 1\n").isEmpty(), "non-navigation file creates no index keys")
        for (entries in data.values) {
            val buffer = ByteArrayOutputStream()
            CmmNavigationData.EXTERNALIZER.save(DataOutputStream(buffer), entries)
            check(CmmNavigationData.EXTERNALIZER.read(DataInputStream(ByteArrayInputStream(buffer.toByteArray()))) == entries,
                    "index serialization preserves data")
        }
        val unicode = listOf(CmmNavigationData.Entry("\u811a\u672c/" + "a".repeat(70_000) + ".cmm", 123, false))
        val buffer = ByteArrayOutputStream()
        CmmNavigationData.EXTERNALIZER.save(DataOutputStream(buffer), unicode)
        check(CmmNavigationData.EXTERNALIZER.read(DataInputStream(ByteArrayInputStream(buffer.toByteArray()))) == unicode,
                "index serialization supports Unicode and long values without modified-UTF limits")
        check(expand("child.cmm") == "C:/project/scripts/child.cmm", "relative script path root")
        check(expand("~~~~/child.cmm") == "C:/project/scripts/child.cmm", "present script directory root")
        check(expand("~~/demo/child.cmm") == "C:/T32/demo/child.cmm", "system root resolution")
        check(expand("~~~/generated.cmm") == "C:/Temp/generated.cmm", "temporary root resolution")
        check(expand("D:\\scripts\\child.cmm") == "D:/scripts/child.cmm", "absolute Windows path")
        check(expand("//server/share/child.cmm") == "//server/share/child.cmm", "UNC path retained")
        check(expand("&runtime/child.cmm") == null, "runtime macro root not guessed")
        check(expand("~/child.cmm") == null, "unknown tilde root not guessed")
        check(CmmNavigationData.expandedPath("C:/project", "~~/child.cmm", "", "") == null, "unconfigured system root remains unresolved")
        check(CmmNavigationData.expandedPath("C:/project", "~~~/child.cmm", "", "") == null, "unconfigured temporary root remains unresolved")
        check(CmmNavigationData.expandedPath("/", "child.cmm", "", "") == "/child.cmm", "filesystem root preserved")
        println("PASS $checks navigation regression checks")
    }

    private fun expand(path: String): String? {
        return CmmNavigationData.expandedPath("C:\\project\\scripts", path, "C:\\T32", "C:\\Temp")
    }

    private fun check(condition: Boolean, name: String) {
        checks++
        if (!condition) throw AssertionError(name)
    }
}
