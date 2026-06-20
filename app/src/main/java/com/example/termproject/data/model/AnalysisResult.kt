package com.example.termproject.data.model

data class AnalysisResult(
    val id: Long = 0,
    val imageUri: String,
    val aiScore: Float?,
    val aiStatus: String,
    val webMatch: Boolean?,
    val webResultCount: Int?,
    val remoteStatus: String,
    val exactMatches: List<ExactMatchResult>,
    val exif: ExifSummary,
    val ela: ElaSummary,
    val imageCondition: ImageConditionSummary,
    val finalReport: String,
    val createdAt: Long,
)
