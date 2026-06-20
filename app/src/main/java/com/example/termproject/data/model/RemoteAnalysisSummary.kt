package com.example.termproject.data.model

data class RemoteAnalysisSummary(
    val webMatch: Boolean?,
    val webResultCount: Int?,
    val status: String,
    val exactMatches: List<ExactMatchResult> = emptyList(),
)
