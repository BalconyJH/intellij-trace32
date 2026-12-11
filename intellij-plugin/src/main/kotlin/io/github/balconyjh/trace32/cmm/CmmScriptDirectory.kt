package io.github.balconyjh.trace32.cmm

import java.nio.file.InvalidPathException
import java.nio.file.Path
import kotlin.io.path.invariantSeparatorsPathString

internal object CmmScriptDirectory {
    private const val PROJECT_DIR = "\$PROJECT_DIR\$"

    fun settingText(input: String): String {
        val value = input.trim()
        return when {
            value == PROJECT_DIR -> "."
            value.startsWith("$PROJECT_DIR/") || value.startsWith("$PROJECT_DIR\\") ->
                "./" + value.substring(PROJECT_DIR.length + 1).replace('\\', '/')
            else -> value
        }
    }

    fun resolve(basePath: String?, value: String): Path? {
        if (value.isBlank()) return null
        return try {
            val path = Path.of(settingText(value))
            when {
                path.isAbsolute -> path.normalize()
                basePath == null || path.root != null -> null
                else -> Path.of(basePath).resolve(path).normalize()
            }
        } catch (_: InvalidPathException) {
            null
        }
    }

    fun fromSelection(basePath: String?, selected: Path): String {
        val base = basePath?.let { Path.of(it).normalize() }
        return if (base != null && selected.startsWith(base)) {
            base.relativize(selected).invariantSeparatorsPathString.ifEmpty { "." }
        } else {
            selected.invariantSeparatorsPathString
        }
    }
}
