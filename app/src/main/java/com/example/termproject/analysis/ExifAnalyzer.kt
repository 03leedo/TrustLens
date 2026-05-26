package com.example.termproject.analysis

import android.content.Context
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.example.termproject.data.model.ExifSummary

class ExifAnalyzer(private val context: Context) {
    fun analyze(imageUri: Uri): ExifSummary =
        runCatching {
            context.contentResolver.openInputStream(imageUri)?.use { stream ->
                val exif = ExifInterface(stream)
                val maker = exif.getAttribute(ExifInterface.TAG_MAKE).orEmpty()
                val model = exif.getAttribute(ExifInterface.TAG_MODEL).orEmpty()
                val capturedAt = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL).orEmpty()
                val hasGps = !exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE).isNullOrBlank() &&
                    !exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE).isNullOrBlank()
                val device = listOf(maker, model)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                    .ifBlank { "없음" }
                val hasMetadata = device != "없음" || capturedAt.isNotBlank() || hasGps

                ExifSummary(
                    hasMetadata = hasMetadata,
                    device = device,
                    capturedAt = capturedAt.ifBlank { "없음" },
                    hasGps = hasGps,
                )
            } ?: emptySummary()
        }.getOrElse { emptySummary() }

    private fun emptySummary(): ExifSummary =
        ExifSummary(
            hasMetadata = false,
            device = "없음",
            capturedAt = "없음",
            hasGps = false,
        )
}
