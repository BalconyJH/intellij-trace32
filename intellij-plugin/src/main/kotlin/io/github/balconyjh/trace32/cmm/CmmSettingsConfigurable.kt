package io.github.balconyjh.trace32.cmm

import com.intellij.openapi.fileChooser.FileChooser
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.options.ConfigurationException
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogPanel
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.COLUMNS_SHORT
import com.intellij.ui.dsl.builder.Cell
import com.intellij.ui.dsl.builder.RightGap
import com.intellij.ui.dsl.builder.Row
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.columns
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.dsl.builder.selected
import com.intellij.ui.dsl.builder.toMutableProperty
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import kotlin.reflect.KMutableProperty0

class CmmSettingsConfigurable(private val project: Project) : BoundConfigurable("CMM Scripts") {
    override fun createPanel(): DialogPanel {
        val settings = CmmSettings.getInstance(project)
        return panel {
            groupRowsRange("Script directories") {
                row("System (~~):") {
                    directoryField(settings::systemDirectory)
                }
                row("Temporary (~~~):") {
                    directoryField(settings::temporaryDirectory)
                }.rowComment("Relative paths start at the project root.")
            }
            groupRowsRange("Language server (t32ls)") {
                lateinit var enabled: Cell<JBCheckBox>
                row {
                    enabled = checkBox("Enable t32ls").bindSelected(settings::lspEnabled).gap(RightGap.SMALL)
                    browserLink("Installation guide", "https://github.com/BalconyJH/intellij-trace32/blob/main/docs/lsp.md#installation")
                }.rowComment("Adds cross-file definitions, references, and semantic highlighting.")
                row("Executable:") {
                    textFieldWithBrowseButton(FileChooserDescriptorFactory.singleFile(), project)
                        .bindPath(settings::serverExecutable)
                        .errorOnApply("Select an existing t32ls executable file.") { field ->
                            field.isEnabled && !isRegularFile(field.text.trim())
                        }
                }.enabledIf(enabled.selected)
                row("Protocol trace:") {
                    comboBox(CmmSettings.TRACE_LEVELS).bind(
                        { it.item as String }, { box, value -> box.item = value }, settings::traceLevel.toMutableProperty()
                    )
                }.enabledIf(enabled.selected)
            }
        }
    }

    private fun Row.directoryField(property: KMutableProperty0<String>) {
        val base = project.basePath
        val field = cell(TextFieldWithBrowseButton())
            .bindPath(property, CmmScriptDirectory::settingText)
            .errorOnApply("Select an existing directory or leave the field empty.") {
                it.text.isNotBlank() && CmmScriptDirectory.resolve(base, it.text)?.let(Files::isDirectory) != true
            }.component
        field.addActionListener {
            val fs = LocalFileSystem.getInstance()
            val initial = CmmScriptDirectory.resolve(base, field.text)?.let(fs::findFileByNioFile)
                ?: base?.let(fs::findFileByPath)
            FileChooser.chooseFile(FileChooserDescriptorFactory.singleDir(), project, field, initial) { selected ->
                field.text = CmmScriptDirectory.fromSelection(base, selected.toNioPath())
            }
        }
        link("Use project root") { field.text = "." }.enabled(base != null)
    }

    private fun Cell<TextFieldWithBrowseButton>.bindPath(
        property: KMutableProperty0<String>,
        readText: (String) -> String = { it.trim() }
    ) = columns(COLUMNS_SHORT)
        .align(AlignX.FILL)
        .resizableColumn()
        .bind({ readText(it.text) }, { field, value -> field.text = value }, property.toMutableProperty())
        .applyToComponent { disposable?.let { Disposer.register(it, this) } }

    private fun isRegularFile(value: String): Boolean = try {
        value.isNotEmpty() && Files.isRegularFile(Path.of(value))
    } catch (_: InvalidPathException) {
        false
    }

    override fun apply() {
        val panel = createComponent() as DialogPanel
        val error = panel.validateAll().firstOrNull { !it.okEnabled }
        if (error != null) {
            error.component?.requestFocusInWindow()
            throw ConfigurationException(error.message)
        }
        if (panel.isModified()) {
            panel.apply()
            project.messageBus.syncPublisher(CmmSettings.TOPIC).settingsChanged()
        }
    }
}
