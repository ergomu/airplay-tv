package io.github.besliky.airplaytv.core

import kotlin.math.roundToInt

/**
 * How the mirrored picture is shown. The stream already follows the phone: when the phone turns,
 * the sender sends a new picture size. A fixed rotation turns the picture on top of that.
 */
object VideoGeometry {

    enum class Mode(val key: String) {
        /**
         * The picture keeps its shape, one stream pixel per pixel of the app's window; a picture
         * larger than the screen is scaled down to fit, so nothing is ever cut off.
         */
        ORIGINAL("original"),
        /** The picture covers the whole screen, its shape distorted. */
        STRETCH("stretch"),
        /** The picture keeps its shape and covers the whole screen; what overflows is cut off evenly. */
        CROP("crop"),
        /** Three quarters of the [CROP] zoom: less is cut off and less is enlarged, with bars left over. */
        CROP_75("crop75");

        companion object {
            fun fromKey(key: String?): Mode? = entries.firstOrNull { it.key == key }
        }
    }

    /** The rotation setting. [code] is what is stored. */
    enum class Rotation(val code: Int, val degrees: Int) {
        /** Follow the phone, and choose the mode by the way it is held. */
        AUTO(0, 0),
        /** The stream as it comes, with its own shape whichever way the phone is held. */
        ORIGINAL(-1, 0),
        TURN_90(90, 90),
        TURN_180(180, 180),
        TURN_270(270, 270);

        companion object {
            fun fromCode(code: Int): Rotation = entries.firstOrNull { it.code == code } ?: AUTO
        }
    }

    /**
     * What the mode is chosen for. Each case has its own default and remembers the user's choice.
     */
    enum class Case(val key: String, val defaultMode: Mode) {
        AUTO_PORTRAIT("auto_portrait", Mode.ORIGINAL),
        AUTO_LANDSCAPE("auto_landscape", Mode.STRETCH),
        ORIGINAL("original", Mode.ORIGINAL),
        TURN_90("90", Mode.STRETCH),
        TURN_180("180", Mode.STRETCH),
        TURN_270("270", Mode.STRETCH);

        companion object {
            fun of(rotation: Rotation, videoWidth: Int, videoHeight: Int): Case = when (rotation) {
                Rotation.AUTO -> if (videoWidth > videoHeight) AUTO_LANDSCAPE else AUTO_PORTRAIT
                Rotation.ORIGINAL -> ORIGINAL
                Rotation.TURN_90 -> TURN_90
                Rotation.TURN_180 -> TURN_180
                Rotation.TURN_270 -> TURN_270
            }
        }
    }

    /** The picture's bounding box on the screen, after rotation. */
    data class Box(val left: Int, val top: Int, val width: Int, val height: Int)

    fun place(
        screenWidth: Int,
        screenHeight: Int,
        videoWidth: Int,
        videoHeight: Int,
        mode: Mode,
        degrees: Int,
    ): Box {
        if (mode == Mode.STRETCH || screenWidth <= 0 || screenHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) {
            return Box(0, 0, screenWidth, screenHeight)
        }
        val sideways = degrees == 90 || degrees == 270
        val w = if (sideways) videoHeight else videoWidth
        val h = if (sideways) videoWidth else videoHeight
        val scaleX = screenWidth.toDouble() / w
        val scaleY = screenHeight.toDouble() / h
        val cover = maxOf(scaleX, scaleY)
        val scale = when (mode) {
            Mode.CROP -> cover
            Mode.CROP_75 -> maxOf(minOf(scaleX, scaleY), cover * 0.75)
            else -> minOf(1.0, scaleX, scaleY)
        }
        val width = (w * scale).roundToInt()
        val height = (h * scale).roundToInt()
        return Box((screenWidth - width) / 2, (screenHeight - height) / 2, width, height)
    }
}
