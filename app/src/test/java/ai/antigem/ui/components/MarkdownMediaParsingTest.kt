package ai.antigem.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Markdown image/video lines with local paths, encoded spaces, angle-bracket destinations and titles parse as media. */
class MarkdownMediaParsingTest {

    private fun image(line: String): MarkdownBlock.Image = parseMarkdownBlocks(line).filterIsInstance<MarkdownBlock.Image>().single()

    private fun video(line: String): MarkdownBlock.Video = parseMarkdownBlocks(line).filterIsInstance<MarkdownBlock.Video>().single()

    @Test
    fun bareLocalPathRendersAsImage() {
        val img = image("![Proof](/storage/emulated/0/Download/chatproof.png)")
        assertEquals("Proof", img.alt)
        assertEquals("/storage/emulated/0/Download/chatproof.png", img.url)
    }

    @Test
    fun barePathWithSpacesIsAccepted() {
        val img = image("![Proof](/storage/emulated/0/Project/Ticket Booking/chatproof.png)")
        assertEquals("Proof", img.alt)
        assertEquals("/storage/emulated/0/Project/Ticket Booking/chatproof.png", img.url)
    }

    @Test
    fun percentEncodedSpaceIsDecodedForTheResolver() {
        val img = image("![Proof](/storage/emulated/0/Project/Ticket%20Booking/chatproof.png)")
        assertEquals("Proof", img.alt)
        assertEquals("/storage/emulated/0/Project/Ticket Booking/chatproof.png", img.url)
    }

    @Test
    fun angleBracketPathWithSpacesIsAccepted() {
        val img = image("![Proof](</storage/emulated/0/Project/Ticket Booking/chatproof.png>)")
        assertEquals("Proof", img.alt)
        assertEquals("/storage/emulated/0/Project/Ticket Booking/chatproof.png", img.url)
    }

    @Test
    fun pathWithParenthesesIsKept() {
        val img = image("![Proof](/storage/emulated/0/Download/chatproof(1).png)")
        assertEquals("/storage/emulated/0/Download/chatproof(1).png", img.url)
        val angled = image("![Proof](</storage/emulated/0/Download/chatproof(2).png>)")
        assertEquals("/storage/emulated/0/Download/chatproof(2).png", angled.url)
    }

    @Test
    fun pathWithApostropheIsKept() {
        val img = image("![Proof](/storage/emulated/0/Download/Bob's photo.png)")
        assertEquals("/storage/emulated/0/Download/Bob's photo.png", img.url)
        val videoClip = video("![Clip](/storage/emulated/0/Download/Bob's clip.mp4)")
        assertEquals("/storage/emulated/0/Download/Bob's clip.mp4", videoClip.url)
        val withTitle = image("""![Proof](/storage/emulated/0/Download/Bob's photo.png "Title")""")
        assertEquals("/storage/emulated/0/Download/Bob's photo.png", withTitle.url)
    }

    @Test
    fun titleIsNotPartOfTheUrl() {
        val img = image("""![Proof](/storage/emulated/0/Download/chatproof.png "Ticket proof")""")
        assertEquals("Proof", img.alt)
        assertEquals("/storage/emulated/0/Download/chatproof.png", img.url)
        val angled = image("""![Proof](</storage/emulated/0/Project/Ticket Booking/chatproof.png> 'Ticket proof')""")
        assertEquals("/storage/emulated/0/Project/Ticket Booking/chatproof.png", angled.url)
        val bareWithSpaces = image("""![Proof](/storage/emulated/0/Project/Ticket Booking/chatproof.png "Ticket proof")""")
        assertEquals("/storage/emulated/0/Project/Ticket Booking/chatproof.png", bareWithSpaces.url)
    }

    @Test
    fun videoPathsWithSpacesAndEncodingAreAccepted() {
        val angled = video("![Clip](</storage/emulated/0/Project/Ticket Booking/clip.mp4>)")
        assertEquals("Clip", angled.alt)
        assertEquals("/storage/emulated/0/Project/Ticket Booking/clip.mp4", angled.url)
        val encoded = video("![Clip](/storage/emulated/0/Project/Ticket%20Booking/clip.mp4)")
        assertEquals("/storage/emulated/0/Project/Ticket Booking/clip.mp4", encoded.url)
        assertTrue(video("![Clip](/storage/emulated/0/Download/clip(1).mp4)").url.endsWith("clip(1).mp4"))
        val bareWithSpaces = video("""![Clip](/storage/emulated/0/Project/Ticket Booking/clip.mp4 "Clip title")""")
        assertEquals("/storage/emulated/0/Project/Ticket Booking/clip.mp4", bareWithSpaces.url)
    }
}
