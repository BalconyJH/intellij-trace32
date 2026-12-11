package io.github.balconyjh.trace32.mcp

import com.intellij.mcpserver.McpToolCallResultContent
import com.intellij.mcpserver.McpToolsProvider
import com.intellij.testFramework.ApplicationRule
import org.junit.Assert.*
import org.junit.ClassRule
import org.junit.Test
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.nio.file.Files

class T32McpBridgeTest {
    companion object {
        @ClassRule @JvmField val application = ApplicationRule()
    }

    @Test
    fun testDisabledBridgeContributesNoTools() = runBlocking {
        val provider = McpToolsProvider.EP.extensionList.filterIsInstance<T32McpToolsProvider>().single()
        assertTrue(provider.getToolsAsync().isEmpty())
    }

    @Test
    fun testDiscoverAndCallStdioTool() = runBlocking {
        val script = Files.createTempFile("mcp fixture ", ".py")
        val resource = checkNotNull(javaClass.getResourceAsStream("/t32mcp/stdio_fixture.py"))
        resource.use { Files.newOutputStream(script).use(it::copyTo) }
        val python = if (System.getProperty("os.name").startsWith("Windows")) listOf("py", "-3") else listOf("python3")
        val host = T32McpConnection(this, ProcessBuilder(python + script.toString()))
        try {
            withTimeout(20_000) { host.ready.await() }
            val tool = host.cached.single()
            assertEquals("t32mcp_echo", tool.descriptor.name)
            assertEquals(setOf("text"), tool.descriptor.inputSchema.requiredProperties)
            for (text in listOf("hello", "fail")) {
                val args = buildJsonObject { put("text", text) }
                val result = tool.call(buildJsonObject {
                    put("text", text)
                    put("projectPath", "/project")
                })
                assertEquals(text, (result.content.single() as McpToolCallResultContent.Text).text)
                assertEquals(args, result.structuredContent)
                assertEquals(text == "fail", result.isError)
            }
            host.close()
            assertTrue(tool.call(buildJsonObject {}).isError)
        } finally {
            host.close()
            Files.deleteIfExists(script)
        }
    }
}
