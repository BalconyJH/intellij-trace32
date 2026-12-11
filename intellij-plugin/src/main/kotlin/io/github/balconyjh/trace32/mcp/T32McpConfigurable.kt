package io.github.balconyjh.trace32.mcp

import com.intellij.openapi.components.service
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.options.ConfigurationException
import com.intellij.platform.ide.progress.ModalTaskOwner
import com.intellij.platform.ide.progress.runWithModalProgressBlocking
import com.intellij.openapi.ui.DialogPanel
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.dsl.builder.*
import java.nio.file.Files
import java.nio.file.Path

class T32McpConfigurable : BoundConfigurable("t32mcp") {
    private val bridge = service<T32McpBridge>()
    private val options = bridge.state

    override fun createPanel(): DialogPanel = panel {
        lateinit var enabled: Cell<JBCheckBox>
        row {
            enabled = checkBox("Expose t32mcp tools").bindSelected(options::enabled)
        }.rowComment("Connected MCP clients can use the tools allowed by this host configuration.")
        row("Executable:") {
            textFieldWithBrowseButton(FileChooserDescriptorFactory.singleFile())
                .bindText(options::executable).align(AlignX.FILL)
        }.enabledIf(enabled.selected)
        row("Host configuration:") {
            textFieldWithBrowseButton(FileChooserDescriptorFactory.singleFile())
                .bindText(options::config).align(AlignX.FILL)
        }.enabledIf(enabled.selected).rowComment("Relative manifest paths start in the configuration file's directory.")
        row { comment("Restart the IDE after changing the available tools to refresh Exposed Tools.") }
    }

    override fun apply() {
        super.apply()
        if (options == bridge.state) return
        if (options.enabled) {
            for ((label, value) in listOf("executable" to options.executable, "host configuration" to options.config)) {
                val path = runCatching { Path.of(value) }.getOrNull()
                if (path == null || !path.isAbsolute || !Files.isRegularFile(path)) {
                    throw ConfigurationException("Select an existing $label file using an absolute path.")
                }
            }
        }
        try {
            runWithModalProgressBlocking(ModalTaskOwner.guess(), "Checking t32mcp configuration") { bridge.configure(options) }
        } catch (e: IllegalStateException) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            throw ConfigurationException(e.message ?: "Could not start t32mcp.")
        }
    }

    override fun reset() {
        val saved = bridge.state
        options.enabled = saved.enabled
        options.executable = saved.executable
        options.config = saved.config
        super.reset()
    }

    override fun isModified() = super.isModified() || options != bridge.state
}
