package com.example.termproject.data.model

data class ExifSummary(
    val hasMetadata: Boolean,
    val device: String,
    val capturedAt: String,
    val hasGps: Boolean,
)
