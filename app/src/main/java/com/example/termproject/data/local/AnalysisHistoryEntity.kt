package com.example.termproject.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.termproject.data.model.AnalysisResult
import com.example.termproject.data.model.ExifSummary

@Entity(tableName = "analysis_history")
data class AnalysisHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val imageUri: String,
    val aiScore: Float?,
    val aiStatus: String,
    val textDetected: Boolean?,
    val ocrText: String,
    val webMatch: Boolean?,
    val exifExists: Boolean,
    val exifDevice: String,
    val exifCapturedAt: String,
    val exifGpsExists: Boolean,
    val finalReport: String,
    val createdAt: Long,
) {
    fun toResult(): AnalysisResult =
        AnalysisResult(
            id = id,
            imageUri = imageUri,
            aiScore = aiScore,
            aiStatus = aiStatus,
            textDetected = textDetected,
            ocrText = ocrText,
            webMatch = webMatch,
            exif = ExifSummary(
                hasMetadata = exifExists,
                device = exifDevice,
                capturedAt = exifCapturedAt,
                hasGps = exifGpsExists,
            ),
            finalReport = finalReport,
            createdAt = createdAt,
        )
}

fun AnalysisResult.toEntity(): AnalysisHistoryEntity =
    AnalysisHistoryEntity(
        id = id,
        imageUri = imageUri,
        aiScore = aiScore,
        aiStatus = aiStatus,
        textDetected = textDetected,
        ocrText = ocrText,
        webMatch = webMatch,
        exifExists = exif.hasMetadata,
        exifDevice = exif.device,
        exifCapturedAt = exif.capturedAt,
        exifGpsExists = exif.hasGps,
        finalReport = finalReport,
        createdAt = createdAt,
    )
