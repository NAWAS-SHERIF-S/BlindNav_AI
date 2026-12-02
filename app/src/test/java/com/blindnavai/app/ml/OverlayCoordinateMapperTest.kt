package com.blindnavai.app.ml

import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayCoordinateMapperTest {

    @Test
    fun mapNormalizedBoxToFitCenterCanvas_centersPillarboxedPortraitFrame() {
        // 300x400 portrait source inside 600x400 wide canvas -> scale=1.0, drawn=300x400, offsetX=150
        val box = NormalizedBox(left = 0.0f, top = 0.25f, right = 1.0f, bottom = 0.75f)
        val mapped = OverlayCoordinateMapper.mapNormalizedBoxToFitCenterCanvas(
            box = box,
            sourceWidth = 300,
            sourceHeight = 400,
            canvasWidth = 600f,
            canvasHeight = 400f
        )

        assertEquals(150f, mapped.left, 0.01f)
        assertEquals(100f, mapped.top, 0.01f)
        assertEquals(450f, mapped.right, 0.01f)
        assertEquals(300f, mapped.bottom, 0.01f)
    }

    @Test
    fun mapNormalizedBoxToFitCenterCanvas_centersLetterboxedLandscapeFrame() {
        // 400x200 landscape source inside 400x400 square canvas -> scale=1.0, drawn=400x200, offsetY=100
        val box = NormalizedBox(left = 0.25f, top = 0.0f, right = 0.75f, bottom = 1.0f)
        val mapped = OverlayCoordinateMapper.mapNormalizedBoxToFitCenterCanvas(
            box = box,
            sourceWidth = 400,
            sourceHeight = 200,
            canvasWidth = 400f,
            canvasHeight = 400f
        )

        assertEquals(100f, mapped.left, 0.01f)
        assertEquals(100f, mapped.top, 0.01f)
        assertEquals(300f, mapped.right, 0.01f)
        assertEquals(300f, mapped.bottom, 0.01f)
    }
}
