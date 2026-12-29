package io.github.besliky.airplaytv

import io.github.besliky.airplaytv.core.VideoGeometry
import io.github.besliky.airplaytv.core.VideoGeometry.Box
import io.github.besliky.airplaytv.core.VideoGeometry.Case
import io.github.besliky.airplaytv.core.VideoGeometry.Mode
import io.github.besliky.airplaytv.core.VideoGeometry.Rotation
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoGeometryTest {

    private fun tv(w: Int, h: Int, mode: Mode, degrees: Int = 0) =
        VideoGeometry.place(1920, 1080, w, h, mode, degrees)

    private fun defaultMode(rotation: Rotation, w: Int, h: Int) = Case.of(rotation, w, h).defaultMode

    @Test
    fun autoKeepsTheShapeInPortraitAndStretchesInLandscape() {
        assertEquals(Mode.ORIGINAL, defaultMode(Rotation.AUTO, 498, 1080))
        assertEquals(Mode.STRETCH, defaultMode(Rotation.AUTO, 1920, 886))
    }

    @Test
    fun aFixedRotationDoesNotFollowThePhone() {
        for ((w, h) in listOf(498 to 1080, 1920 to 886)) {
            assertEquals(Mode.ORIGINAL, defaultMode(Rotation.ORIGINAL, w, h))
            assertEquals(Mode.STRETCH, defaultMode(Rotation.TURN_90, w, h))
            assertEquals(Mode.STRETCH, defaultMode(Rotation.TURN_180, w, h))
            assertEquals(Mode.STRETCH, defaultMode(Rotation.TURN_270, w, h))
        }
    }

    @Test
    fun originalKeepsStreamPixels() {
        assertEquals(Box(711, 0, 498, 1080), tv(498, 1080, Mode.ORIGINAL))
        assertEquals(Box(320, 180, 1280, 720), tv(1280, 720, Mode.ORIGINAL))
    }

    @Test
    fun originalNeverCutsOff() {
        assertEquals(Box(0, 0, 1920, 1080), tv(3840, 2160, Mode.ORIGINAL))
    }

    @Test
    fun originalTurnedSidewaysSwapsTheShape() {
        assertEquals(Box(420, 291, 1080, 498), tv(498, 1080, Mode.ORIGINAL, degrees = 90))
    }

    @Test
    fun stretchCoversTheScreen() {
        assertEquals(Box(0, 0, 1920, 1080), tv(498, 1080, Mode.STRETCH, degrees = 270))
    }

    @Test
    fun cropCoversTheScreenAndKeepsTheShape() {
        // wider than the screen: the sides are cut evenly
        assertEquals(Box(-210, 0, 2340, 1080), tv(1920, 886, Mode.CROP))
        // turned upright stream: the sides swap first
        assertEquals(Box(-210, 0, 2340, 1080), tv(886, 1920, Mode.CROP, degrees = 90))
    }

    @Test
    fun crop75CutsLessAndEnlargesLess() {
        // an upright 4K stream: three quarters of the screen's width, an eighth of black each side
        assertEquals(Box(240, -1018, 1440, 3117), tv(998, 2160, Mode.CROP_75))
    }

    @Test
    fun rotationCodesSurviveStorage() {
        for (rotation in Rotation.entries) assertEquals(rotation, Rotation.fromCode(rotation.code))
        assertEquals(Rotation.AUTO, Rotation.fromCode(45))
    }
}
