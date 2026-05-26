package com.example.termproject.data.model

data class AnalysisResult(
    val id: Long = 0,
    val imageUri: String,
    val aiScore: Float?,
    val aiStatus: String,
    val textDetected: Boolean?,
    val ocrText: String,
    val webMatch: Boolean?,
    val exif: ExifSummary,
    val finalReport: String,
    val createdAt: Long,
)
