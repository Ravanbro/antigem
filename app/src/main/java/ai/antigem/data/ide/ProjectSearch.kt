package ai.antigem.data.ide

import ai.antigem.data.daemon.SearchMatch

/** How the project-wide search reads the query. */
data class ProjectSearchOptions(
    val caseSensitive: Boolean = false,
    /** Treat the query as a regular expression; otherwise it is matched literally. */
    val regex: Boolean = false
)

/** A query compiled once and reused for searching and replacing. */
sealed class CompiledSearchQuery {
    object Empty : CompiledSearchQuery()
    data class Ok(val regex: Regex) : CompiledSearchQuery()
    data class Invalid(val message: String) : CompiledSearchQuery()
}

/** One line changed by a replacement (trimmed only when shown; the line itself is kept as it was). */
data class LineChange(val lineNumber: Int, val before: String, val after: String)

data class ReplaceResult(
    val content: String,
    val matchCount: Int,
    val changes: List<LineChange>,
    val error: String? = null
) {
    val ok: Boolean get() = error == null
}

/** All matches in one file, with the path relative to the project for display. */
data class FileMatchGroup(
    val path: String,
    val relativePath: String,
    val matches: List<SearchMatch>
)

/**
 * Pure search/replace logic shared by the IDE search panel and its tests. The bridge does the file walking with
 * ripgrep; this turns its matches into per-file groups and applies replacement per line (so `^` / `$` behave like
 * a line search, as ripgrep does, and line endings are left untouched).
 */
object ProjectSearch {

    fun compile(query: String, options: ProjectSearchOptions = ProjectSearchOptions()): CompiledSearchQuery {
        if (query.isEmpty()) return CompiledSearchQuery.Empty
        val flags = if (options.caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
        val pattern = if (options.regex) query else Regex.escape(query)
        return try {
            CompiledSearchQuery.Ok(Regex(pattern, flags))
        } catch (e: Exception) {
            CompiledSearchQuery.Invalid(e.message ?: "invalid regular expression")
        }
    }

    /** Replace every match of [query] line by line. An invalid regex/replacement leaves [content] untouched. */
    fun replaceAll(
        content: String,
        query: String,
        replacement: String,
        options: ProjectSearchOptions = ProjectSearchOptions(),
        maxChanges: Int = 3
    ): ReplaceResult = when (val compiled = compile(query, options)) {
        CompiledSearchQuery.Empty -> ReplaceResult(content, 0, emptyList())
        is CompiledSearchQuery.Invalid -> ReplaceResult(content, 0, emptyList(), compiled.message)
        is CompiledSearchQuery.Ok -> replaceAll(content, compiled.regex, replacement, options.regex, maxChanges)
    }

    /** Replace every match of an already compiled [regex] line by line, keeping the original line endings. */
    fun replaceAll(
        content: String,
        regex: Regex,
        replacement: String,
        regexMode: Boolean,
        maxChanges: Int = 3
    ): ReplaceResult {
        val out = StringBuilder(content.length)
        val changes = ArrayList<LineChange>()
        var matchCount = 0
        var lineNumber = 1
        var start = 0
        try {
            while (true) {
                val newline = content.indexOf('\n', start)
                val end = if (newline < 0) content.length else newline
                var lineEnd = end
                val hasCr = lineEnd > start && content[lineEnd - 1] == '\r'
                if (hasCr) lineEnd--
                val line = content.substring(start, lineEnd)
                var newLine = line
                val matches = regex.findAll(line).toList()
                if (matches.isNotEmpty()) {
                    matchCount += matches.size
                    newLine = if (regexMode) {
                        regex.replace(line, replacement)
                    } else {
                        regex.replace(line, Regex.escapeReplacement(replacement))
                    }
                    if (changes.size < maxChanges) changes += LineChange(lineNumber, line, newLine)
                }
                out.append(newLine)
                if (hasCr) out.append('\r')
                if (newline < 0) break
                out.append('\n')
                start = newline + 1
                lineNumber++
            }
        } catch (e: Exception) {
            return ReplaceResult(content, 0, emptyList(), e.message ?: "invalid replacement")
        }
        return ReplaceResult(out.toString(), matchCount, changes)
    }

    /** Groups matches by file (sorted by relative path, matches sorted by line) so the panel can show one section per file. */
    fun groupMatches(matches: List<SearchMatch>, projectRoot: String): List<FileMatchGroup> {
        if (matches.isEmpty()) return emptyList()
        val root = projectRoot.replace('\\', '/').trimEnd('/')
        val byPath = LinkedHashMap<String, MutableList<SearchMatch>>()
        for (match in matches) {
            val fullPath = resolvePath(match.path, projectRoot)
            byPath.getOrPut(fullPath) { ArrayList() }
                .add(if (fullPath == match.path) match else match.copy(path = fullPath))
        }
        return byPath.map { (path, list) ->
            FileMatchGroup(
                path = path,
                relativePath = relativePath(path, root),
                matches = list.sortedWith(compareBy<SearchMatch> { it.lineNumber }.thenBy { it.lineText })
            )
        }.sortedBy { it.relativePath.lowercase() }
    }

    private fun resolvePath(path: String, projectRoot: String): String {
        val normalized = path.replace('\\', '/')
        if (normalized.startsWith("/") || Regex("^[A-Za-z]:/").containsMatchIn(normalized)) return path
        val root = projectRoot.replace('\\', '/').trimEnd('/')
        return if (root.isNotEmpty()) "$root/${normalized.trimStart('/')}" else path
    }

    private fun relativePath(path: String, projectRoot: String): String {
        val normalized = path.replace('\\', '/')
        val root = projectRoot.replace('\\', '/').trimEnd('/')
        return if (root.isNotEmpty() && normalized.startsWith("$root/")) {
            normalized.removePrefix("$root/")
        } else {
            normalized
        }
    }
}
