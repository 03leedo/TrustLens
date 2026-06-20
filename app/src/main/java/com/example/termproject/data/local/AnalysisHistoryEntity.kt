package com.example.termproject.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.termproject.data.model.AnalysisResult
import com.example.termproject.data.model.ElaSummary
import com.example.termproject.data.model.ExactMatchResult
import com.example.termproject.data.model.ExifSummary
import com.example.termproject.data.model.ImageConditionSummary
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

@Entity(tableName = "analysis_history")
data class AnalysisHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val imageUri: String,
    val aiScore: Float?,
    val aiStatus: String,
    val webMatch: Boolean?,
    val webResultCount: Int?,
    val remoteStatus: String,
    val exactMatchesJson: String,
    val exifExists: Boolean,
    val exifDevice: String,
    val exifCapturedAt: String,
    val exifGpsExists: Boolean,
    val elaScore: Float?,
    val elaStatus: String,
    val elaDetail: String,
    val elaHeatmapUri: String,
    val elaOverlayUri: String,
    val conditionLabels: String,
    val conditionStatus: String,
    val conditionDetail: String,
    val finalReport: String,
    val createdAt: Long,
) {
    fun toResult(): AnalysisResult =
        AnalysisResult(
            id = id,
            imageUri = imageUri,
            aiScore = aiScore,
            aiStatus = aiStatus,
            webMatch = webMatch,
            webResultCount = webResultCount,
            remoteStatus = remoteStatus,
            exactMatches = exactMatchesJson.toExactMatches(),
            exif = ExifSummary(
                hasMetadata = exifExists,
                device = exifDevice,
                capturedAt = exifCapturedAt,
                hasGps = exifGpsExists,
            ),
            ela = ElaSummary(
                score = elaScore,
                status = elaStatus,
                detail = elaDetail,
                heatmapUri = elaHeatmapUri,
                overlayUri = elaOverlayUri,
            ),
            imageCondition = ImageConditionSummary(
                labels = conditionLabels.split(LABEL_SEPARATOR).filter(String::isNotBlank),
                status = conditionStatus,
                detail = conditionDetail,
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
        webMatch = webMatch,
        webResultCount = webResultCount,
        remoteStatus = remoteStatus,
        exactMatchesJson = GSON.toJson(exactMatches),
        exifExists = exif.hasMetadata,
        exifDevice = exif.device,
        exifCapturedAt = exif.capturedAt,
        exifGpsExists = exif.hasGps,
        elaScore = ela.score,
        elaStatus = ela.status,
        elaDetail = ela.detail,
        elaHeatmapUri = ela.heatmapUri,
        elaOverlayUri = ela.overlayUri,
        conditionLabels = imageCondition.labels.joinToString(LABEL_SEPARATOR),
        conditionStatus = imageCondition.status,
        conditionDetail = imageCondition.detail,
        finalReport = finalReport,
        createdAt = createdAt,
    )

private const val LABEL_SEPARATOR = "|"

private val GSON = Gson()

private fun String.toExactMatches(): List<ExactMatchResult> =
    runCatching {
        val type = object : TypeToken<List<ExactMatchResult>>() {}.type
        GSON.fromJson<List<ExactMatchResult>>(this, type).orEmpty()
    }.getOrDefault(emptyList())
