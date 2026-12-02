package com.blindnavai.app.utilities

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.camera.core.ImageProxy
import kotlin.math.max

object ImageTransformMath {
    fun calculateInSampleSize(
        width: Int,
        height: Int,
        maxDimensionPx: Int
    ): Int {
        if (width <= 0 || height <= 0 || maxDimensionPx <= 0) return 1
        var inSampleSize = 1
        var currentMax = max(width, height)
        while ((currentMax / 2) >= maxDimensionPx) {
            inSampleSize *= 2
            currentMax /= 2
        }
        return inSampleSize
    }

    fun exifOrientationToDegrees(exifOrientation: Int): Int {
        return when (exifOrientation) {
            ExifInterface.ORIENTATION_ROTATE_90,
            ExifInterface.ORIENTATION_TRANSPOSE -> 90

            ExifInterface.ORIENTATION_ROTATE_180,
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180

            ExifInterface.ORIENTATION_ROTATE_270,
            ExifInterface.ORIENTATION_TRANSVERSE -> 270

            else -> 0
        }
    }

    fun isExifHorizontalFlip(exifOrientation: Int): Boolean {
        return exifOrientation == ExifInterface.ORIENTATION_FLIP_HORIZONTAL ||
            exifOrientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            exifOrientation == ExifInterface.ORIENTATION_TRANSVERSE
    }
}

object ImageUtils {
    /**
     * Converts a CameraX [ImageProxy] (RGBA_8888 or JPEG) into an upright [Bitmap]
     * matching display orientation, optionally downscaling to [maxDimensionPx].
     */
    fun imageProxyToUprightBitmap(
        imageProxy: ImageProxy,
        maxDimensionPx: Int = 2048
    ): Bitmap {
        val rawBitmap = imageProxy.toBitmap()
        val rotationDegrees = imageProxy.imageInfo.rotationDegrees
        return transformBitmap(
            source = rawBitmap,
            rotationDegrees = rotationDegrees,
            flipHorizontal = false,
            maxDimensionPx = maxDimensionPx
        )
    }

    /**
     * Safely decodes an imported image from an Android Photo Picker [Uri], respecting
     * EXIF orientation and bounding the maximum dimension to avoid OOM on large photos.
     */
    fun decodeUprightBitmapFromUri(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = 2560
    ): Result<Bitmap> = runCatching {
        val resolver = context.contentResolver

        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        } ?: throw IllegalArgumentException("Unable to read selected image.")

        val sampleSize = ImageTransformMath.calculateInSampleSize(
            width = boundsOptions.outWidth,
            height = boundsOptions.outHeight,
            maxDimensionPx = maxDimensionPx
        )

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: throw IllegalArgumentException("Failed to decode selected image.")

        val exifOrientation = resolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL

        transformBitmap(
            source = decoded,
            rotationDegrees = ImageTransformMath.exifOrientationToDegrees(exifOrientation),
            flipHorizontal = ImageTransformMath.isExifHorizontalFlip(exifOrientation),
            maxDimensionPx = maxDimensionPx
        )
    }

    private fun transformBitmap(
        source: Bitmap,
        rotationDegrees: Int,
        flipHorizontal: Boolean,
        maxDimensionPx: Int
    ): Bitmap {
        val currentMax = max(source.width, source.height)
        val scale = if (maxDimensionPx > 0 && currentMax > maxDimensionPx) {
            maxDimensionPx.toFloat() / currentMax.toFloat()
        } else {
            1f
        }

        if (rotationDegrees == 0 && !flipHorizontal && scale >= 0.999f) {
            return source
        }

        val matrix = Matrix().apply {
            if (flipHorizontal) {
                postScale(-1f, 1f)
            }
            if (rotationDegrees != 0) {
                postRotate(rotationDegrees.toFloat())
            }
            if (scale < 0.999f) {
                postScale(scale, scale)
            }
        }

        val transformed = Bitmap.createBitmap(
            source,
            0,
            0,
            source.width,
            source.height,
            matrix,
            true
        )
        if (transformed !== source) {
            source.recycle()
        }
        return transformed
    }
}
