package ai.antigem.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalDrawerButtonsTest {
    @Test fun unsetValueFallsBackToDefault() {
        assertEquals(TerminalDrawerButtons.DEFAULT, TerminalDrawerButtons.parse(null))
        assertEquals(TerminalDrawerButtons.DEFAULT, TerminalDrawerButtons.parse(""))
    }

    @Test fun allOffRoundTripsInsteadOfFallingBackToDefault() {
        val saved = TerminalDrawerButtons.serialize(emptyList())
        assertEquals(TerminalDrawerButtons.NONE, saved)
        assertTrue(TerminalDrawerButtons.parse(saved).isEmpty())
    }

    @Test fun invalidIdsDuplicatesAndWhitespaceAreDropped() {
        assertEquals(
            listOf(TerminalDrawerButtons.SETTINGS, TerminalDrawerButtons.CLOSE_ALL),
            TerminalDrawerButtons.parse(" settings, bogus ,closeAll,settings ")
        )
    }

    @Test fun customOrderRoundTrips() {
        val order = listOf(
            TerminalDrawerButtons.CLOSE_ALL,
            TerminalDrawerButtons.SETTINGS,
            TerminalDrawerButtons.NEW_SESSION,
            TerminalDrawerButtons.KEYBOARD
        )
        assertEquals(order, TerminalDrawerButtons.parse(TerminalDrawerButtons.serialize(order)))
    }
}
