package com.example.termproject.data.model

data class RemoteAnalysisSummary(
    val textDetected: Boolean?,
    val ocrText: String,
    val webMatch: Boolean?,
    val status: String,
)
