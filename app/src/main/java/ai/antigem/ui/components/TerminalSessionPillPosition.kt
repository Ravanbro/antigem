package ai.antigem.ui.components

/**
 * Pixel bounds (inside the terminal's content area) the floating session pill may occupy. The top/left/right bounds
 * include the system safe insets, so the pill can never sit behind the status bar, display cutout or side system bars.
 */
internal data class TerminalPillBounds(
    val minX: Float,
    val maxX: Float,
    val minY: Float,
    val maxY: Float,
) {
    fun clamp(x: Float, y: Float): Pair<Float, Float> =
        x.coerceIn(minX, maxX) to y.coerceIn(minY, maxY)

    fun positionForRatio(ratioX: Float, ratioY: Float): Pair<Float, Float> =
        (minX + ratioX.coerceIn(0f, 1f) * (maxX - minX)) to
            (minY + ratioY.coerceIn(0f, 1f) * (maxY - minY))

    fun ratioForPosition(x: Float, y: Float): Pair<Float, Float> {
        val rx = if (maxX > minX) (x - minX) / (maxX - minX) else 0f
        val ry = if (maxY > minY) (y - minY) / (maxY - minY) else 0f
        return rx.coerceIn(0f, 1f) to ry.coerceIn(0f, 1f)
    }
}

internal fun terminalPillBounds(
    containerWidth: Float,
    containerHeight: Float,
    pillWidth: Float,
    pillHeight: Float,
    safeLeft: Float,
    safeTop: Float,
    safeRight: Float,
    marginX: Float,
    marginY: Float,
): TerminalPillBounds {
    val minX = safeLeft + marginX
    val maxX = maxOf(minX, containerWidth - pillWidth - safeRight - marginX)
    val minY = safeTop + marginY
    val maxY = maxOf(minY, containerHeight - pillHeight - marginY)
    return TerminalPillBounds(minX, maxX, minY, maxY)
}
