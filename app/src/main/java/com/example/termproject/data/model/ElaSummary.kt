package com.example.termproject.data.model

data class ElaSummary(
    val score: Float?,
    val status: String,
    val detail: String,
    val heatmapUri: String = "",
    val overlayUri: String = "",
)
