package com.motolens.app.data.repository

import android.content.Context
import com.motolens.app.core.ImageCompressor
import com.motolens.app.core.IoDispatcher
import com.motolens.app.domain.model.CapturedPhotoRef
import com.motolens.app.domain.repository.InspectionMediaGateway
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Main-safe repository handling temporary CameraX JPEG capture storage, EXIF normalization,
 * and <= 2 MB compression off the main thread so the UI layer performs zero direct file I/O.
 */
@Singleton
class InspectionMediaRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : InspectionMediaGateway {

    override suspend fun saveAndCompressCapturedJpeg(rawJpegBytes: ByteArray): Result<CapturedPhotoRef> =
        withContext(ioDispatcher) {
            try {
                ImageCompressor.validateSourceSizeBytes(rawJpegBytes.size.toLong())
            } catch (e: IOException) {
                return@withContext Result.failure(e)
            }
            val rawFile = File(context.cacheDir, "raw_capture_${System.currentTimeMillis()}.jpg")
            try {
                rawFile.writeBytes(rawJpegBytes)
                val compressed = ImageCompressor.normalizeAndCompressJpeg(
                    sourceFile = rawFile,
                    outputDir = context.cacheDir
                )
                Result.success(
                    CapturedPhotoRef(
                        storagePath = compressed.absolutePath,
                        sizeBytes = compressed.length()
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                if (rawFile.exists()) {
                    rawFile.delete()
                }
            }
        }
}
