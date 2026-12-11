package io.github.balconyjh.trace32.mcp

import com.intellij.mcpserver.McpTool
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.RoamingType
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.progress.runBlockingCancellable
import com.intellij.platform.ide.progress.ModalTaskOwner
import com.intellij.platform.ide.progress.runWithModalProgressBlocking
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.client.StdioClientTransport
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ListToolsRequest
import io.modelcontextprotocol.kotlin.sdk.types.PaginatedRequestParams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@Service(Service.Level.APP)
@State(name = "T32McpBridge", storages = [Storage(value = "t32mcp.xml", roamingType = RoamingType.DISABLED)])
class T32McpBridge(private val scope: CoroutineScope) : PersistentStateComponent<T32McpBridge.Options>, Disposable {
    data class Options(var enabled: Boolean = false, var executable: String = "", var config: String = "")

    private var options = Options()
    private var connection: T32McpConnection? = null

    @Synchronized override fun getState() = options.copy()

    @Synchronized override fun loadState(state: Options) {
        if (options == state) return
        connection?.close()
        connection = null
        options = state.copy()
    }

    @Synchronized private fun connection(): T32McpConnection? {
        if (!options.enabled) return null
        connection?.takeUnless { it.finished }?.let { return it }
        return start(options).also { connection = it }
    }

    private fun start(settings: Options): T32McpConnection {
        val config = Path.of(settings.config)
        val command = ProcessBuilder(settings.executable, "--config", config.toString()).directory(config.parent?.toFile())
        return T32McpConnection(scope, command)
    }

    internal suspend fun configure(settings: Options) {
        if (!settings.enabled) return loadState(settings)
        val candidate = start(settings)
        try {
            candidate.ready.await()
            candidate.failure?.let { throw IllegalStateException(it) }
            synchronized(this) {
                connection?.close()
                options = settings.copy()
                connection = candidate
            }
        } catch (e: Throwable) {
            candidate.close()
            throw e
        }
    }

    internal fun currentTools(): List<McpTool> {
        val host = connection() ?: return emptyList()
        if (!host.ready.isCompleted) {
            if (ApplicationManager.getApplication().isDispatchThread) {
                runWithModalProgressBlocking(ModalTaskOwner.guess(), "Connecting to t32mcp") { host.ready.await() }
            } else {
                runBlockingCancellable { host.ready.await() }
            }
        }
        return host.cached
    }
    internal suspend fun tools(): List<McpTool> {
        val host = connection() ?: return emptyList()
        host.ready.await()
        return host.cached
    }

    @Synchronized override fun dispose() {
        connection?.close()
        connection = null
    }
}

internal class T32McpConnection(scope: CoroutineScope, command: ProcessBuilder) {
    val ready = CompletableDeferred<Unit>()
    @Volatile var failure: String? = "t32mcp stopped before reporting its tools."
        private set
    @Volatile var cached: List<McpTool> = emptyList()
        private set
    @Volatile private var closed = false

    private val job = scope.launch(Dispatchers.IO) {
        var process: Process? = null
        val client = Client(Implementation(name = "T32 Integration", version = "1"))
        try {
            val host = command.start()
            process = host
            val startupOutput = AtomicReference("")
            val stderr = launch {
                host.errorStream.bufferedReader().use { reader ->
                    val buffer = CharArray(512)
                    while (true) {
                        val count = reader.read(buffer)
                        if (count < 0) break
                        if (!ready.isCompleted) startupOutput.set((startupOutput.get() + String(buffer, 0, count)).takeLast(1500))
                    }
                }
            }
            val transport = StdioClientTransport(host.inputStream.asSource().buffered(), host.outputStream.asSink().buffered())
            val tools = withTimeout(60_000) {
                try {
                    client.connect(transport)
                } catch (e: Exception) {
                    if (!host.isAlive) stderr.join()
                    throw IllegalStateException(startupOutput.get().trim().ifEmpty { e.message ?: "Handshake failed" }, e)
                }
                val tools = mutableListOf<McpTool>()
                val cursors = mutableSetOf<String>()
                var request = ListToolsRequest()
                while (true) {
                    val page = client.listTools(request)
                    tools += page.tools.map { tool -> T32McpTool(tool, client) { !closed && host.isAlive } }
                    val cursor = page.nextCursor ?: break
                    check(cursors.add(cursor)) { "t32mcp returned a repeated tool-list cursor" }
                    request = ListToolsRequest(PaginatedRequestParams(cursor = cursor))
                }
                tools.toList()
            }
            cached = tools
            failure = null
            ready.complete(Unit)
            host.onExit().await()
        } catch (e: Exception) {
            failure = e.message ?: "t32mcp stopped during discovery."
            if (!closed && e !is CancellationException) logger<T32McpConnection>().warn("Could not connect to t32mcp", e)
        } finally {
            closed = true
            cached = emptyList()
            ready.complete(Unit)
            withContext(NonCancellable) {
                process?.let { host ->
                    runCatching { host.outputStream.close() }
                    if (!host.waitFor(2, TimeUnit.SECONDS)) {
                        host.descendants().use { children -> children.forEach { it.destroyForcibly() } }
                        host.destroyForcibly()
                    }
                }
                runCatching { client.close() }
            }
        }
    }.also { worker -> worker.invokeOnCompletion { ready.complete(Unit) } }

    val finished get() = job.isCompleted

    fun close() {
        closed = true
        cached = emptyList()
        ready.complete(Unit)
        job.cancel()
    }
}
