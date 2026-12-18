package ai.antigem.ui.components

/**
 * Turns an assistant reply into the text "Copy" puts on the clipboard.
 *
 * A reply's raw content can carry its thinking (`<!-- thought -->…<!-- /thought -->`, possibly still open while it
 * streams, or `<thought>` / `<thinking>` tags) and hidden memory blocks. The default copy is only the visible answer;
 * [both] adds labels so a pasted reply still tells the thinking and the answer apart.
 */
object MessageCopy {
    private const val THINKING_LABEL = "Thinking:"
    private const val ANSWER_LABEL = "Answer:"

    // The app's own `<!-- thought… -->` marker may still be open (streaming) or cut off mid-tag; the angle tags must be
    // closed (`<thought>` may be open too, like the chat parser allows), so prose that merely mentions "<thinking>"
    // keeps the rest of its text.
    private val thoughtBlock = Regex(
        "<!--\\s*thought\\b(?:[^>\\r\\n]*-->([\\s\\S]*?)(?:<!--\\s*/thought\\s*-->|$)|[^>\\r\\n]*[\\s\\S]*$)" +
            "|<thought\\b(?:[^>\\r\\n]*>([\\s\\S]*?)(?:</thought\\s*>|$)|[^>\\r\\n]*[\\s\\S]*$)" +
            "|<thinking\\b[^>\\r\\n]*>([\\s\\S]*?)</thinking\\s*>",
        RegexOption.IGNORE_CASE
    )
    private val strayEnd = Regex("<!--\\s*/thought\\s*-->|</thought\\s*>|</thinking\\s*>", RegexOption.IGNORE_CASE)
    private val partialEnd = Regex("(?:<!--\\s*/thought[^>]*|</thought[^>]*|</thinking[^>]*)$", RegexOption.IGNORE_CASE)
    private val extraBlankLines = Regex("\\n{3,}")

    data class Parts(val answer: String, val thinking: String)

    /** Splits [content] into its clean answer and thinking; falls back to [thoughtText] when the content has no block. */
    fun parts(content: String, thoughtText: String? = null): Parts {
        val extracted = thoughtBlock.findAll(content)
            .mapNotNull { match ->
                val value = match.groups[1]?.value ?: match.groups[2]?.value ?: match.groups[3]?.value ?: ""
                value.replace(strayEnd, "").replace(partialEnd, "").trim().takeIf { it.isNotEmpty() }
            }
            .toList()
        val thinking = extracted.joinToString("\n\n").ifBlank { thoughtText?.trim().orEmpty() }
        val hadThought = thoughtBlock.containsMatchIn(content) || strayEnd.containsMatchIn(content)
        var answer = thoughtBlock.replace(content, "")
        answer = strayEnd.replace(answer, "")
        answer = partialEnd.replace(answer, "")
        answer = MemoryBlocks.strip(answer)
        if (hadThought) answer = answer.replace(extraBlankLines, "\n\n")
        return Parts(answer = answer.trim(), thinking = thinking)
    }

    /** Just the visible answer (thought blocks and memory blocks removed). */
    fun answer(content: String, thoughtText: String? = null): String = parts(content, thoughtText).answer

    /** Just the thinking text, without markers. */
    fun thinking(content: String, thoughtText: String? = null): String = parts(content, thoughtText).thinking

    /** Thinking and answer with plain labels, for pasting into another agent. */
    fun both(parts: Parts): String = when {
        parts.thinking.isBlank() -> parts.answer
        parts.answer.isBlank() -> "$THINKING_LABEL\n${parts.thinking}"
        else -> "$THINKING_LABEL\n${parts.thinking}\n\n$ANSWER_LABEL\n${parts.answer}"
    }

    fun both(content: String, thoughtText: String? = null): String = both(parts(content, thoughtText))
}
