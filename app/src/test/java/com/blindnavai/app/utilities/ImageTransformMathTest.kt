package com.blindnavai.app.utilities

import android.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageTransformMathTest {

    @Test
    fun calculateInSampleSize_returnsPowerOfTwoWithinMaxDimension() {
        assertEquals(1, ImageTransformMath.calculateInSampleSize(1024, 768, 2048))
        assertEquals(2, ImageTransformMath.calculateInSampleSize(4096, 3072, 2048))
        assertEquals(4, ImageTransformMath.calculateInSampleSize(8192, 6144, 2048))
        assertEquals(1, ImageTransformMath.calculateInSampleSize(0, 0, 2048))
    }

    @Test
    fun exifOrientationToDegrees_mapsStandardExifConstants() {
        assertEquals(0, ImageTransformMath.exifOrientationToDegrees(ExifInterface.ORIENTATION_NORMAL))
        assertEquals(90, ImageTransformMath.exifOrientationToDegrees(ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(180, ImageTransformMath.exifOrientationToDegrees(ExifInterface.ORIENTATION_ROTATE_180))
        assertEquals(270, ImageTransformMath.exifOrientationToDegrees(ExifInterface.ORIENTATION_ROTATE_270))

        assertFalse(ImageTransformMath.isExifHorizontalFlip(ExifInterface.ORIENTATION_ROTATE_90))
        assertTrue(ImageTransformMath.isExifHorizontalFlip(ExifInterface.ORIENTATION_FLIP_HORIZONTAL))
        assertTrue(ImageTransformMath.isExifHorizontalFlip(ExifInterface.ORIENTATION_TRANSPOSE))
    }
}
