package io.github.balconyjh.trace32.config

import com.intellij.codeInsight.completion.CompletionContributor
import com.intellij.codeInsight.completion.CompletionParameters
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.openapi.editor.Document
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.util.TextRange

internal object T32ConfigCatalog {
    val keys = mapOf(
        "OS" to listOf("ID", "SYS", "TMP", "HELP", "COREFCC"),
        "PBI" to listOf("USB", "NET", "NODE", "INSTANCE", "CORE", "PORT"),
        "RCL" to listOf("PORT", "PACKLEN", "REMOTEHOSTDENY"),
        "SCREEN" to listOf("TITLE", "HEADER", "FONT", "STYLE", "PALETTE"),
        "IC" to listOf("PORT"),
        "SIMULINK" to listOf("PORT"),
        "PRINTER" to emptyList(),
        "LICENSE" to emptyList()
    )
    val sections = keys.keys
    val variations = mapOf(
        "PBI" to listOf("ICD", "SIM", "MCISERVER"),
        "RCL" to listOf("NETTCP", "NETASSIST"),
        "IC" to listOf("NETASSIST"),
        "SIMULINK" to listOf("NETASSIST"),
        "SCREEN" to listOf("OFF"),
        "PRINTER" to listOf("WINDOWS")
    )
}

class T32ConfigCompletion : CompletionContributor(), DumbAware {
    override fun fillCompletionVariants(parameters: CompletionParameters, result: CompletionResultSet) {
        val document = parameters.editor.document
        val line = document.getLineNumber(parameters.offset)
        val before = document.getText(TextRange(document.getLineStartOffset(line), parameters.offset))
        val prefix = before.substringAfter('=', before)
        if (!prefix.all { it.isLetterOrDigit() || it == '_' }) return

        val section = enclosingSection(document, line)
        val choices = when {
            '=' in before && section == null -> T32ConfigCatalog.variations[before.substringBefore('=').uppercase()].orEmpty()
            '=' in before -> emptyList()
            section == null -> T32ConfigCatalog.sections
            else -> T32ConfigCatalog.keys[section].orEmpty()
        }
        val matches = result.withPrefixMatcher(prefix).caseInsensitive()
        for (choice in choices) matches.addElement(LookupElementBuilder.create(choice))
    }

    // A comment is transparent; only an empty line separates two configuration sections.
    private fun enclosingSection(document: Document, currentLine: Int): String? {
        var header: String? = null
        for (line in currentLine - 1 downTo 0) {
            val text = document.getText(TextRange(document.getLineStartOffset(line), document.getLineEndOffset(line)))
            if (text.isEmpty()) break
            if (!text.startsWith(';')) header = text.substringBefore('=').uppercase()
        }
        return header
    }
}
