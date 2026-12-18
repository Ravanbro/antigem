package ai.antigem.data.ide

import ai.antigem.data.daemon.SearchMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectSearchTest {

    @Test fun literalSearchEscapesRegexCharacters() {
        val options = ProjectSearchOptions(caseSensitive = true, regex = false)
        val result = ProjectSearch.replaceAll("a.b axb a.b", "a.b", "X", options)
        assertNull(result.error)
        assertEquals("X axb X", result.content)
        assertEquals(2, result.matchCount)
    }

    @Test fun caseInsensitiveByDefault() {
        val result = ProjectSearch.replaceAll("Foo foo FOO", "foo", "bar")
        assertEquals("bar bar bar", result.content)
        assertEquals(3, result.matchCount)
    }

    @Test fun caseSensitiveOnlyMatchesExactCase() {
        val result = ProjectSearch.replaceAll("Foo foo FOO", "foo", "bar", ProjectSearchOptions(caseSensitive = true))
        assertEquals("Foo bar FOO", result.content)
        assertEquals(1, result.matchCount)
    }

    @Test fun regexModeSupportsGroupsAndAnchorsPerLine() {
        val result = ProjectSearch.replaceAll(
            "val a = 1\nval b = 2\nother = 3",
            "^val (\\w+) = (\\d+)$",
            "$1 := $2",
            ProjectSearchOptions(caseSensitive = true, regex = true)
        )
        assertEquals("a := 1\nb := 2\nother = 3", result.content)
        assertEquals(2, result.matchCount)
    }

    @Test fun replacementIsLiteralWhenQueryIsLiteral() {
        val result = ProjectSearch.replaceAll("x x", "x", "$1\\", ProjectSearchOptions(caseSensitive = true, regex = false))
        assertEquals("$1\\ $1\\", result.content)
        assertEquals(2, result.matchCount)
    }

    @Test fun lineEndingsArePreserved() {
        val result = ProjectSearch.replaceAll("one\r\none\none", "one", "two")
        assertEquals("two\r\ntwo\ntwo", result.content)
    }

    @Test fun invalidRegexReturnsErrorAndLeavesContentAlone() {
        val compiled = ProjectSearch.compile("(", ProjectSearchOptions(regex = true))
        assertTrue(compiled is CompiledSearchQuery.Invalid)
        val result = ProjectSearch.replaceAll("abc", "(", "x", ProjectSearchOptions(regex = true))
        assertNotNull(result.error)
        assertEquals("abc", result.content)
        assertEquals(0, result.matchCount)
    }

    @Test fun emptyQueryDoesNothing() {
        val compiled = ProjectSearch.compile("")
        assertEquals(CompiledSearchQuery.Empty, compiled)
        val result = ProjectSearch.replaceAll("abc", "", "x")
        assertEquals("abc", result.content)
        assertEquals(0, result.matchCount)
    }

    @Test fun changesPreviewKeepsFirstLinesWithLineNumbers() {
        val result = ProjectSearch.replaceAll("a\nfoo here\nbar\nfoo there\nfoo last", "foo", "baz", maxChanges = 2)
        assertEquals(3, result.matchCount)
        assertEquals(2, result.changes.size)
        assertEquals(LineChange(2, "foo here", "baz here"), result.changes[0])
        assertEquals(LineChange(4, "foo there", "baz there"), result.changes[1])
    }

    @Test fun groupsMatchesByFileSortedByPathAndLine() {
        val groups = ProjectSearch.groupMatches(
            listOf(
                SearchMatch("/p/src/b.kt", 9, "two"),
                SearchMatch("/p/src/a.kt", 5, "later"),
                SearchMatch("/p/src/a.kt", 2, "first"),
                SearchMatch("src/c.kt", 1, "relative")
            ),
            "/p/"
        )
        assertEquals(listOf("src/a.kt", "src/b.kt", "src/c.kt"), groups.map { it.relativePath })
        assertEquals(listOf(2, 5), groups[0].matches.map { it.lineNumber })
        assertEquals("/p/src/c.kt", groups[2].path)
    }

    @Test fun regexAnchorsWorkWithCrlfLineEndings() {
        val result = ProjectSearch.replaceAll(
            "one\r\ntwo\r\none\r\n",
            "^one$",
            "ONE",
            ProjectSearchOptions(caseSensitive = true, regex = true)
        )
        assertNull(result.error)
        assertEquals("ONE\r\ntwo\r\nONE\r\n", result.content)
        assertEquals(2, result.matchCount)
        assertEquals(LineChange(1, "one", "ONE"), result.changes[0])
    }

    @Test fun invalidReplacementGroupReturnsErrorAndLeavesContentAlone() {
        val result = ProjectSearch.replaceAll(
            "abc",
            "(a)",
            "$2",
            ProjectSearchOptions(caseSensitive = true, regex = true)
        )
        assertNotNull(result.error)
        assertEquals("abc", result.content)
        assertEquals(0, result.matchCount)
    }

    @Test fun groupMatchesEmptyReturnsEmpty() {
        assertTrue(ProjectSearch.groupMatches(emptyList(), "/p").isEmpty())
    }
}
