package ai.antigem.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class TerminalSessionPillPositionTest {
    private fun bounds(
        containerWidth: Float = 1000f,
        containerHeight: Float = 2000f,
        pillWidth: Float = 200f,
        pillHeight: Float = 80f,
        safeLeft: Float = 0f,
        safeTop: Float = 100f,
        safeRight: Float = 0f,
        marginX: Float = 10f,
        marginY: Float = 8f,
    ) = terminalPillBounds(
        containerWidth, containerHeight, pillWidth, pillHeight,
        safeLeft, safeTop, safeRight, marginX, marginY
    )

    @Test
    fun defaultRatioIsTopRightBelowTheStatusBar() {
        val b = bounds()
        val (x, y) = b.positionForRatio(1f, 0f)
        assertEquals(1000f - 200f - 10f, x, 0.001f)
        assertEquals(100f + 8f, y, 0.001f)
    }

    @Test
    fun clampingKeepsThePillOutOfTheStatusBarAndInsideTheScreen() {
        val b = bounds(safeLeft = 20f, safeTop = 120f, safeRight = 30f)
        val (xTop, yTop) = b.clamp(-500f, -500f)
        assertEquals(30f, xTop, 0.001f)
        assertEquals(128f, yTop, 0.001f)

        val (xBottom, yBottom) = b.clamp(5000f, 5000f)
        assertEquals(1000f - 200f - 30f - 10f, xBottom, 0.001f)
        assertEquals(2000f - 80f - 8f, yBottom, 0.001f)
    }

    @Test
    fun ratioRoundTripKeepsThePosition() {
        val b = bounds()
        val (x, y) = b.positionForRatio(0.35f, 0.7f)
        val (rx, ry) = b.ratioForPosition(x, y)
        assertEquals(0.35f, rx, 0.001f)
        assertEquals(0.7f, ry, 0.001f)
    }

    @Test
    fun tinyContainerStaysAtSafeOriginInsteadOfGoingNegative() {
        val b = bounds(containerWidth = 100f, containerHeight = 100f, safeLeft = 10f, safeTop = 50f)
        val (x, y) = b.clamp(-10f, -10f)
        assertEquals(20f, x, 0.001f)
        assertEquals(58f, y, 0.001f)
        assertEquals(20f, b.maxX, 0.001f)
        assertEquals(58f, b.maxY, 0.001f)
    }
}
