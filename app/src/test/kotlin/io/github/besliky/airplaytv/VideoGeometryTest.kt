package io.github.besliky.airplaytv

import io.github.besliky.airplaytv.core.VideoGeometry
import io.github.besliky.airplaytv.core.VideoGeometry.Box
import io.github.besliky.airplaytv.core.VideoGeometry.Mode
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoGeometryTest {

    private fun tv(w: Int, h: Int, mode: Mode, rotation: Int = 0, x: Int = 0, y: Int = 0) =
        VideoGeometry.place(1920, 1080, w, h, mode, rotation, x, y)

    @Test
    fun fitCentresAPortraitPhone() {
        assertEquals(Box(711, 0, 498, 1080), tv(498, 1080, Mode.FIT))
    }

    @Test
    fun fillCoversTheScreen() {
        assertEquals(Box(0, -1542, 1920, 4164), tv(498, 1080, Mode.FILL))
    }

    @Test
    fun stretchIgnoresShapeAndPosition() {
        assertEquals(Box(0, 0, 1920, 1080), tv(498, 1080, Mode.STRETCH, x = 100, y = -100))
    }

    @Test
    fun originalKeepsStreamPixels() {
        assertEquals(Box(320, 180, 1280, 720), tv(1280, 720, Mode.ORIGINAL))
    }

    @Test
    fun positionReachesBothEdgesOfTheBars() {
        assertEquals(0, tv(498, 1080, Mode.FIT, x = -100).left)
        assertEquals(1920 - 498, tv(498, 1080, Mode.FIT, x = 100).left)
    }

    @Test
    fun positionPansACroppedPicture() {
        // moving the picture down shows its top edge, moving it up shows its bottom edge
        assertEquals(0, tv(498, 1080, Mode.FILL, y = 100).top)
        assertEquals(1080 - 4164, tv(498, 1080, Mode.FILL, y = -100).top)
    }

    @Test
    fun sidewaysRotationSwapsTheShape() {
        assertEquals(Box(0, 98, 1920, 885), tv(498, 1080, Mode.FIT, rotation = 90))
        assertEquals(tv(498, 1080, Mode.FIT, rotation = 90), tv(498, 1080, Mode.FIT, rotation = 270))
        assertEquals(tv(498, 1080, Mode.FIT), tv(498, 1080, Mode.FIT, rotation = 180))
    }

    @Test
    fun unknownSizesFillTheScreen() {
        assertEquals(Box(0, 0, 1920, 1080), tv(0, 0, Mode.FIT))
    }
}
