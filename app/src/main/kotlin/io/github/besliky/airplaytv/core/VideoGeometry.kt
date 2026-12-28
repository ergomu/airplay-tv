package io.github.besliky.airplaytv.core

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Where the mirrored picture goes on the screen. The stream already follows the phone: when the
 * phone turns, the sender sends a new picture size. [rotation] is an extra turn on top of that,
 * for a screen that is mounted sideways or upside down.
 */
object VideoGeometry {

    enum class Mode(val key: String) {
        /** The whole picture, as large as possible, with bars where the shapes differ. */
        FIT("fit"),
        /** No bars; what does not fit on the screen is cut off. */
        FILL("fill"),
        /** No bars, nothing cut off, the shape is distorted. */
        STRETCH("stretch"),
        /** One stream pixel is one pixel of the app's window. */
        ORIGINAL("original");

        companion object {
            fun fromKey(key: String?): Mode = entries.firstOrNull { it.key == key } ?: FIT
        }
    }

    /** 0 is "Auto": show the stream the way the phone sends it. */
    val ROTATIONS = listOf(0, 90, 180, 270)

    const val POSITION_LIMIT = 100
    const val POSITION_STEP = 10

    /** The picture's bounding box on the screen, after rotation. It may reach beyond the screen. */
    data class Box(val left: Int, val top: Int, val width: Int, val height: Int)

    /**
     * [posX] and [posY] run from -100 to 100 and move the picture right and down: across the bars
     * when it is smaller than the screen, across the cut-off part when it is larger.
     */
    fun place(
        screenWidth: Int,
        screenHeight: Int,
        videoWidth: Int,
        videoHeight: Int,
        mode: Mode,
        rotation: Int,
        posX: Int,
        posY: Int,
    ): Box {
        if (screenWidth <= 0 || screenHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) {
            return Box(0, 0, screenWidth, screenHeight)
        }
        val sideways = rotation == 90 || rotation == 270
        val w = if (sideways) videoHeight else videoWidth
        val h = if (sideways) videoWidth else videoHeight
        val scaleX = screenWidth.toDouble() / w
        val scaleY = screenHeight.toDouble() / h
        val (boxWidth, boxHeight) = when (mode) {
            Mode.FIT -> minOf(scaleX, scaleY).let { (w * it).roundToInt() to (h * it).roundToInt() }
            Mode.FILL -> maxOf(scaleX, scaleY).let { (w * it).roundToInt() to (h * it).roundToInt() }
            Mode.STRETCH -> screenWidth to screenHeight
            Mode.ORIGINAL -> w to h
        }
        return Box(offset(screenWidth, boxWidth, posX), offset(screenHeight, boxHeight, posY), boxWidth, boxHeight)
    }

    private fun offset(screen: Int, box: Int, position: Int): Int {
        val free = screen - box
        val p = position.coerceIn(-POSITION_LIMIT, POSITION_LIMIT)
        return ((free + abs(free) * p / POSITION_LIMIT.toDouble()) / 2).roundToInt()
    }
}
