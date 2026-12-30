// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import java.io.File

/**
 * A Kotlin file as the tests that check conventions read it: without comments and imports, and with an
 * imported name written out, so `AndroidColor.RED` is `Color.RED` and a bare `Italic` is `FontStyle.Italic`.
 */
internal class SourceFile(
    val path: String,
    text: String,
) {
    constructor(file: File, root: File) : this(file.relativeTo(root).path, file.readText())

    val name = path.substringAfterLast(File.separatorChar)
    private val lines = text.lines()
    private val code = writeOutImports(lines.joinToString("\n") { NOT_CODE.replace(it, "") })

    /** Every match of [pattern], which may span lines */
    fun find(pattern: Regex): List<Use> =
        pattern
            .findAll(code)
            .map { match ->
                val index = code.substring(0, match.range.first).count { it == '\n' }
                Use("$path:${index + 1}", lines[index].trim(), match.value.replace(SPACE, ""))
            }.toList()

    private fun writeOutImports(code: String): String {
        val names =
            lines
                .mapNotNull { IMPORT.matchEntire(it)?.destructured }
                // CommonR and the like stay: they tell the modules' resources apart
                .filter { (_, name) -> name != "R" }
                .associate { (owner, name, alias) -> alias.ifEmpty { name } to owner + name }
                .filter { (written, meant) -> written != meant }
        if (names.isEmpty()) return code
        return Regex("""(?<![\w.])(${names.keys.joinToString("|")})\b""").replace(code) { names.getValue(it.value) }
    }

    /** @property token the matched code without white space */
    class Use(
        val where: String,
        val line: String,
        val token: String,
    )

    companion object {
        private val SPACE = Regex("""\s""")

        private val NOT_CODE = Regex("""^\s*(//|/?\*|import ).*|\s// .*""")

        /** The class a name is imported from (with its dot, and without `Companion`), the name, and its alias */
        private val IMPORT = Regex("""import (?:[a-z]\w*\.)*(?:[A-Z]\w*\.)*?((?:[A-Z]\w*\.)?)(?:Companion\.)?(\w+)(?: as (\w+))?""")
    }
}
