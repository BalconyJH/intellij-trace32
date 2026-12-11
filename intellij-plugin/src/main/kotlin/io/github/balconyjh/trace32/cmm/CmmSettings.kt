package io.github.balconyjh.trace32.cmm

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.project.Project
import com.intellij.util.messages.Topic
import kotlin.io.path.invariantSeparatorsPathString

/** Project paths also serve native completion/navigation when the optional LSP is disabled. */
@Service(Service.Level.PROJECT)
@State(name = "Trace32CmmSettings", storages = [Storage("trace32-cmm.xml")])
class CmmSettings : PersistentStateComponent<CmmSettings.Data> {
    data class Data(
        var lspEnabled: Boolean = false,
        var serverExecutable: String = "",
        var systemDirectory: String = "",
        var temporaryDirectory: String = "",
        var traceLevel: String = "off"
    )

    private var data = Data()

    var lspEnabled: Boolean
        get() = data.lspEnabled
        set(value) { data.lspEnabled = value }
    var serverExecutable: String
        get() = data.serverExecutable
        set(value) { data.serverExecutable = value }
    var traceLevel: String
        get() = data.traceLevel.takeIf { it in TRACE_LEVELS } ?: "off"
        set(value) { data.traceLevel = value }
    var systemDirectory: String
        get() = data.systemDirectory
        set(value) { data.systemDirectory = value }
    var temporaryDirectory: String
        get() = data.temporaryDirectory
        set(value) { data.temporaryDirectory = value }

    fun resolvedSystemDirectory(project: Project): String? =
        CmmScriptDirectory.resolve(project.basePath, systemDirectory)?.invariantSeparatorsPathString

    fun resolvedTemporaryDirectory(project: Project): String? =
        CmmScriptDirectory.resolve(project.basePath, temporaryDirectory)?.invariantSeparatorsPathString

    override fun getState(): Data = data
    override fun loadState(state: Data) { data = state.copy() }

    fun interface Listener {
        fun settingsChanged()
    }

    companion object {
        internal val TRACE_LEVELS = listOf("off", "messages", "verbose")
        @JvmField
        val TOPIC: Topic<Listener> = Topic.create("CMM script settings changed", Listener::class.java)

        @JvmStatic
        fun getInstance(project: Project): CmmSettings = project.getService(CmmSettings::class.java)
    }
}
