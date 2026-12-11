package io.github.balconyjh.trace32.mcp

import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.json.psi.JsonFile
import com.intellij.json.psi.JsonObject
import com.intellij.json.psi.JsonStringLiteral
import com.intellij.psi.PsiFile
import com.jetbrains.jsonSchema.extension.ContentAwareJsonSchemaFileProvider
import com.jetbrains.jsonSchema.extension.JsonSchemaFileProvider
import com.jetbrains.jsonSchema.extension.JsonSchemaProviderFactory
import com.jetbrains.jsonSchema.extension.SchemaType
import com.jetbrains.jsonSchema.impl.JsonSchemaVersion

class T32McpSchemaProviderFactory : JsonSchemaProviderFactory, ContentAwareJsonSchemaFileProvider, DumbAware {
    override fun getProviders(project: Project): List<JsonSchemaFileProvider> = providers

    override fun getSchemaFile(file: PsiFile): VirtualFile? {
        val virtualFile = file.virtualFile ?: return null
        if (file !is JsonFile || virtualFile.extension != "json" || virtualFile.length > 256 * 1024) return null
        if (providers.any { it.isAvailable(virtualFile) }) return null
        val obj = file.topLevelValue as? JsonObject ?: return null
        val schema = (obj.findProperty("schema")?.value as? JsonStringLiteral)?.value
        val resource = when (schema) {
            "t32mcp.host/v1" -> "host"
            "t32mcp.repo/v1" -> "repo"
            null -> if (file.name == "target.json" && obj.findProperty("per_support") != null) "target" else return null
            else -> return null
        }
        return schemaFile(resource)
    }

    private class Provider(
        private val resource: String,
        private val title: String,
        private vararg val filenames: String
    ) : JsonSchemaFileProvider {
        override fun getName() = "t32mcp $title"
        override fun isAvailable(file: VirtualFile) = file.name in filenames
        override fun getSchemaFile() = schemaFile(resource)
        override fun getSchemaType() = SchemaType.embeddedSchema
        override fun getSchemaVersion() = JsonSchemaVersion.SCHEMA_7
    }

    companion object {
        private val providers = listOf(
            Provider("host", "Host configuration", "t32mcp.config.json", "t32mcp.config.example.json"),
            Provider("repo", "Repository manifest", "t32mcp.repo.json"),
            Provider("target", "Target configuration", "t32mcp.target.json")
        )

        private fun schemaFile(resource: String): VirtualFile? =
            JsonSchemaProviderFactory.getResourceFile(T32McpSchemaProviderFactory::class.java, "/schemas/t32mcp/$resource.schema.json")
    }
}
