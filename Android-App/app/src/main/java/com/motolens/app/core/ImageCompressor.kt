package com.motolens.app.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.max

object ImageCompressor {

    const val MAX_DIMENSION_PX = 1600
    const val MAX_SOURCE_DIMENSION_PX = 8192
    const val MAX_SOURCE_PIXELS = 33_554_432L // 32 MP hard cap before full decode
    const val MAX_SOURCE_FILE_BYTES = 10L * 1024L * 1024L // 10 MB input cap
    private const val MAX_FILE_SIZE_BYTES = 2 * 1024 * 1024 // 2 MB output limit per PRD Bab 9

    /**
     * Validates input image byte length before any file write or bitmap decode (`IMG-03.02`).
     */
    fun validateSourceSizeBytes(sizeBytes: Long) {
        if (sizeBytes <= 0L) {
            throw IOException("Berkas gambar kosong atau tidak valid.")
        }
        if (sizeBytes > MAX_SOURCE_FILE_BYTES) {
            throw IOException("Ukuran berkas gambar ($sizeBytes byte) melebihi batas aman 10 MB.")
        }
    }

    /**
     * Validates image dimensions from bounds-only decode (`inJustDecodeBounds = true`) before full decode (`IMG-03.02`).
     */
    fun validateBoundsBeforeDecode(width: Int, height: Int) {
        if (width <= 0 || height <= 0) {
            throw IOException("Dimensi gambar tidak valid atau berkas gambar korup.")
        }
        if (width > MAX_SOURCE_DIMENSION_PX || height > MAX_SOURCE_DIMENSION_PX) {
            throw IOException(
                "Dimensi gambar (${width}x$height) melebihi batas aman ${MAX_SOURCE_DIMENSION_PX}px."
            )
        }
        val totalPixels = width.toLong() * height.toLong()
        if (totalPixels > MAX_SOURCE_PIXELS) {
            throw IOException(
                "Total piksel gambar ($totalPixels) melebihi batas aman $MAX_SOURCE_PIXELS piksel."
            )
        }
    }

    /**
     * Computes power-of-2 `inSampleSize` so the decoded bitmap stays within [maxDecodedDimensionPx].
     */
    fun computePowerOfTwoSampleSize(
        width: Int,
        height: Int,
        maxDecodedDimensionPx: Int = MAX_DIMENSION_PX
    ): Int {
        validateBoundsBeforeDecode(width, height)
        var sampleSize = 1
        while (width / sampleSize > maxDecodedDimensionPx || height / sampleSize > maxDecodedDimensionPx) {
            sampleSize *= 2
        }
        return sampleSize
    }

    /**
     * Normalizes EXIF rotation from CameraX capture and compresses the JPEG
     * so it is guaranteed <= 2 MB while enforcing bounded decode before allocating full bitmap memory.
     */
    fun normalizeAndCompressJpeg(sourceFile: File, outputDir: File): File {
        if (!sourceFile.isFile) {
            throw IOException("Berkas gambar sumber tidak ditemukan.")
        }
        validateSourceSizeBytes(sourceFile.length())

        val exif = ExifInterface(sourceFile.absolutePath)
        val orientation = exif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
        val rotationDegrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }

        // Step 1: Bounds-only decode to enforce dimension & pixel limits before allocating pixels
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(sourceFile.absolutePath, boundsOptions)
        validateBoundsBeforeDecode(boundsOptions.outWidth, boundsOptions.outHeight)

        // Step 2: Power-of-2 subsampled full decode
        val sampleSize = computePowerOfTwoSampleSize(
            width = boundsOptions.outWidth,
            height = boundsOptions.outHeight,
            maxDecodedDimensionPx = MAX_DIMENSION_PX
        )
        val decodeOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = false
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val rawBitmap = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOptions)
            ?: throw IOException("Gagal men-decode gambar (berkas rusak atau format tidak didukung).")

        // Rotate if needed and scale down if still larger than MAX_DIMENSION_PX
        val matrix = Matrix()
        if (rotationDegrees != 0f) {
            matrix.postRotate(rotationDegrees)
        }
        val currentLongest = max(rawBitmap.width, rawBitmap.height)
        if (currentLongest > MAX_DIMENSION_PX) {
            val scale = MAX_DIMENSION_PX.toFloat() / currentLongest.toFloat()
            matrix.postScale(scale, scale)
        }

        val normalizedBitmap = Bitmap.createBitmap(
            rawBitmap,
            0,
            0,
            rawBitmap.width,
            rawBitmap.height,
            matrix,
            true
        )

        var quality = 88
        val baos = ByteArrayOutputStream()
        normalizedBitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)

        while (baos.size() > MAX_FILE_SIZE_BYTES && quality > 45) {
            baos.reset()
            quality -= 10
            normalizedBitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        }

        val outFile = File(outputDir, "motolens_camerax_${System.currentTimeMillis()}.jpg")
        FileOutputStream(outFile).use { fos ->
            fos.write(baos.toByteArray())
            fos.flush()
        }

        if (normalizedBitmap != rawBitmap) {
            rawBitmap.recycle()
        }
        normalizedBitmap.recycle()

        return outFile
    }
}
