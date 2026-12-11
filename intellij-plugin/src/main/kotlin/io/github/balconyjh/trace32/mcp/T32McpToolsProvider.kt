package io.github.balconyjh.trace32.mcp

import com.intellij.mcpserver.McpTool
import com.intellij.mcpserver.McpToolCallResult
import com.intellij.mcpserver.McpToolCallResultContent
import com.intellij.mcpserver.McpToolCategory
import com.intellij.mcpserver.McpToolDescriptor
import com.intellij.mcpserver.McpToolSchema
import com.intellij.mcpserver.McpToolsProvider
import com.intellij.openapi.components.service
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.ContentBlock
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.Tool
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

class T32McpToolsProvider : McpToolsProvider {
    override fun getTools(): List<McpTool> = service<T32McpBridge>().currentTools()
    override suspend fun getToolsAsync(): List<McpTool> = service<T32McpBridge>().tools()
}

internal class T32McpTool(private val tool: Tool, private val client: Client, private val active: () -> Boolean) : McpTool {
    override val descriptor = McpToolDescriptor(
        name = "t32mcp_${tool.name}",
        title = tool.title ?: tool.name,
        description = tool.description.orEmpty(),
        displayDescription = tool.description.orEmpty(),
        category = category,
        fullyQualifiedName = "io.github.balconyjh.trace32.mcp.${tool.name}",
        inputSchema = tool.inputSchema.toIdeSchema(),
        outputSchema = tool.outputSchema?.toIdeSchema(),
        annotations = tool.annotations
    )

    override suspend fun call(args: JsonObject): McpToolCallResult {
        if (!active()) return McpToolCallResult.error("The t32mcp connection has changed. Reconnect the MCP client.")
        return try {
            // CLion adds projectPath for IDE routing even when the upstream tool has no such argument.
            val upstream = if ("projectPath" in args && tool.inputSchema.properties?.containsKey("projectPath") != true) {
                JsonObject(args - "projectPath")
            } else args
            val result = client.callTool(CallToolRequest(CallToolRequestParams(name = tool.name, arguments = upstream)))
            val content = result.content.map { block ->
                val text = if (block is TextContent) block.text else Json.encodeToString(ContentBlock.serializer(), block)
                McpToolCallResultContent.Text(text)
            }
            McpToolCallResult(content.toTypedArray(), result.structuredContent, result.isError == true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            McpToolCallResult.error(e.message ?: "t32mcp call failed")
        }
    }

    private fun ToolSchema.toIdeSchema() = McpToolSchema.ofPropertiesSchema(
        properties ?: JsonObject(emptyMap()), required.orEmpty().toSet(), defs.orEmpty(), "\$defs"
    )

    private companion object {
        val category = McpToolCategory("t32mcp", "io.github.balconyjh.trace32.mcp", false, false, "t32mcp", "Tools from the configured t32mcp host")
    }
}
