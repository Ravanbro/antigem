package ai.antigem.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageCopyTest {

    @Test
    fun defaultCopyIsOnlyTheAnswer() {
        val raw = "<!-- thought -->用户只回了数字 2，需要看之前的问题。<!-- /thought -->\n2"
        assertEquals("2", MessageCopy.answer(raw))
        assertEquals("用户只回了数字 2，需要看之前的问题。", MessageCopy.parts(raw).thinking)
    }

    @Test
    fun stripsTaggedThinkingAndDurationMarkers() {
        val raw = "<!-- thought:streaming:1200 -->plan<!-- /thought -->\n\n**Answer**"
        assertEquals("**Answer**", MessageCopy.answer(raw))
        assertEquals("plan", MessageCopy.thinking(raw))
        assertEquals("2", MessageCopy.answer("<thought>secret</thought>2"))
        assertEquals("2", MessageCopy.answer("<thinking>secret</thinking>\n2"))
        assertFalse(MessageCopy.answer("<thought>secret</thought>2").contains("secret"))
    }

    @Test
    fun unclosedOrPartialThoughtNeverLeaksIntoTheCopy() {
        assertEquals("", MessageCopy.answer("<!-- thought:streaming -->still thinking"))
        assertEquals("still thinking", MessageCopy.thinking("<!-- thought:streaming -->still thinking"))
        assertEquals("", MessageCopy.answer("<!-- thought -->"))
        assertEquals("", MessageCopy.answer("<!-- thought:streaming"))
        assertEquals("answer", MessageCopy.answer("<!-- thought -->secret<!-- /thought -->answer"))
        assertEquals("", MessageCopy.answer("<!-- thought -->secret"))
        assertEquals("", MessageCopy.answer("<!-- thought -->secret<!-- /thought"))
        assertEquals("secret", MessageCopy.thinking("<!-- thought -->secret<!-- /thought"))
    }

    @Test
    fun multipleBlocksKeepOrderAndAnswerSurvives() {
        val raw = "<!-- thought -->one<!-- /thought -->a\n<!-- thought -->two<!-- /thought -->b"
        assertEquals("a\nb", MessageCopy.answer(raw))
        assertEquals("one\n\ntwo", MessageCopy.thinking(raw))
    }

    @Test
    fun normalTextThatMentionsABlockOpeningStays() {
        assertEquals("Use <thinking> tags here", MessageCopy.answer("Use <thinking> tags here"))
        assertEquals("2 < 3", MessageCopy.answer("2 < 3"))
        assertEquals("<!-- comment --> kept", MessageCopy.answer("<!-- comment --> kept"))
    }

    @Test
    fun memoryBlocksAreStrippedFromTheAnswerAndThinkingFallsBackToMessageField() {
        val raw = "<!-- thought -->plan<!-- /thought -->\nanswer\n```antigem-memory\nfile: a.md\n---\nnote\n```"
        assertEquals("answer", MessageCopy.answer(raw))
        assertEquals("plan", MessageCopy.parts(raw, "field thought").thinking)
        assertEquals("field thought", MessageCopy.parts("answer", "field thought").thinking)
    }

    @Test
    fun bothAddsLabelsOnlyWhenBothPartsExist() {
        val raw = "<!-- thought -->plan<!-- /thought -->\nanswer"
        val both = MessageCopy.both(raw)
        assertEquals("Thinking:\nplan\n\nAnswer:\nanswer", both)
        assertTrue(both.contains("Thinking:"))
        assertTrue(both.contains("Answer:"))
        assertFalse(both.contains("<!--"))
        assertEquals("answer", MessageCopy.both("answer"))
        assertEquals("Thinking:\nplan", MessageCopy.both("<!-- thought -->plan<!-- /thought -->"))
    }
}
