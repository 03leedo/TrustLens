package com.example.termproject.analysis

import com.example.termproject.BuildConfig
import com.example.termproject.data.model.AiPrediction
import com.example.termproject.data.model.ExifSummary
import com.example.termproject.data.model.RemoteAnalysisSummary
import com.example.termproject.data.remote.GeminiApiService
import com.example.termproject.data.remote.GeminiContent
import com.example.termproject.data.remote.GeminiPart
import com.example.termproject.data.remote.GeminiRequest
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class GeminiReportClient {
    private val service: GeminiApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://generativelanguage.googleapis.com/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GeminiApiService::class.java)
    }

    suspend fun generateReport(
        prediction: AiPrediction,
        remote: RemoteAnalysisSummary,
        exif: ExifSummary,
    ): String? {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isBlank()) return null

        return runCatching {
            val request = GeminiRequest(
                contents = listOf(
                    GeminiContent(
                        parts = listOf(GeminiPart(buildPrompt(prediction, remote, exif))),
                    ),
                ),
            )
            service.generateReport(BuildConfig.GEMINI_MODEL, apiKey, request)
                .candidates
                .firstOrNull()
                ?.content
                ?.parts
                ?.firstOrNull()
                ?.text
                ?.trim()
                ?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun buildPrompt(
        prediction: AiPrediction,
        remote: RemoteAnalysisSummary,
        exif: ExifSummary,
    ): String =
        """
        아래 값은 앱 내부 모델과 외부 API가 이미 계산한 분석 결과입니다.
        새로운 판별을 추가하지 말고, 주어진 값만 바탕으로 한국어 최종 리포트를 3~5문장으로 요약하세요.

        AI 생성 의심도: ${prediction.fakeScore?.let { "${(it * 100).toInt()}%" } ?: "모델 미탑재"}
        AI 모델 상태: ${prediction.status}
        웹 유사 이미지: ${remote.webMatch ?: "분석 대기"}
        텍스트 포함 여부: ${remote.textDetected ?: "분석 대기"}
        OCR 텍스트: ${remote.ocrText.ifBlank { "없음" }}
        EXIF 존재 여부: ${exif.hasMetadata}
        촬영 기기: ${exif.device}
        촬영 시간: ${exif.capturedAt}
        GPS 존재 여부: ${exif.hasGps}
        """.trimIndent()
}
