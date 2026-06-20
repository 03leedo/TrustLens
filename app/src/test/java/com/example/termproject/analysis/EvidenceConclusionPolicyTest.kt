package com.example.termproject.analysis

import org.junit.Assert.assertTrue
import org.junit.Test

class EvidenceConclusionPolicyTest {
    @Test
    fun highAiScoreAvoidsDirectCaptureClaim() {
        val result = EvidenceConclusionPolicy.conclusion(
            aiScore = 0.82f,
            exactMatchCount = 0,
            webMatch = false,
            hasExif = false,
        )

        assertTrue(result.contains("AI 생성 가능성이 높게"))
        assertTrue(result.contains("직접 촬영본으로 보기 어렵습니다"))
    }

    @Test
    fun exactMatchExplainsRedistributionInsteadOfManipulation() {
        val result = EvidenceConclusionPolicy.conclusion(
            aiScore = 0.08f,
            exactMatchCount = 4,
            webMatch = true,
            hasExif = false,
        )

        assertTrue(result.contains("이미 유통된 이미지"))
        assertTrue(result.contains("재저장본"))
    }

    @Test
    fun veryLowAiNoExactMatchWithExifSuggestsDirectCaptureLikely() {
        val result = EvidenceConclusionPolicy.conclusion(
            aiScore = 0.0f,
            exactMatchCount = 0,
            webMatch = false,
            hasExif = true,
        )

        assertTrue(result.contains("AI 생성 가능성이 매우 낮고"))
        assertTrue(result.contains("직접 촬영본일 가능성이 높습니다"))
    }

    @Test
    fun lowAiNoExactMatchWithoutExifKeepsMetadataCaveat() {
        val result = EvidenceConclusionPolicy.conclusion(
            aiScore = 0.07f,
            exactMatchCount = 0,
            webMatch = false,
            hasExif = false,
        )

        assertTrue(result.contains("EXIF 촬영 정보가 없어"))
        assertTrue(result.contains("추가 확인이 필요합니다"))
    }

    @Test
    fun lowAiWithExifButWebSearchIncompleteMentionsSearchLimit() {
        val result = EvidenceConclusionPolicy.conclusion(
            aiScore = 0.07f,
            exactMatchCount = 0,
            webMatch = null,
            hasExif = true,
        )

        assertTrue(result.contains("직접 촬영본일 가능성이 높습니다"))
        assertTrue(result.contains("동일 이미지 검색이 완료되지 않아"))
    }
}
