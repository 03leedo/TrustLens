package com.example.termproject.analysis

import com.example.termproject.BuildConfig
import com.example.termproject.data.model.AiPrediction
import com.example.termproject.data.model.ElaSummary
import com.example.termproject.data.model.ExifSummary
import com.example.termproject.data.model.ImageConditionSummary
import com.example.termproject.data.model.RemoteAnalysisSummary
import com.example.termproject.data.remote.GeminiApiService
import com.example.termproject.data.remote.GeminiContent
import com.example.termproject.data.remote.GeminiPart
import com.example.termproject.data.remote.GeminiRequest
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import kotlin.math.roundToInt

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
        ela: ElaSummary,
        imageCondition: ImageConditionSummary,
    ): String? {
        val apiKey = BuildConfig.GEMINI_API_KEY
        if (apiKey.isBlank()) return null

        val conclusion = EvidenceConclusionPolicy.conclusion(
            aiScore = prediction.fakeScore,
            exactMatchCount = remote.exactMatches.size,
            webMatch = remote.webMatch,
            hasExif = exif.hasMetadata,
        )
        val summary = runCatching {
            val request = GeminiRequest(
                contents = listOf(
                    GeminiContent(parts = listOf(GeminiPart(buildPrompt(prediction, remote, exif, ela, imageCondition)))),
                ),
            )
            service.generateReport(BuildConfig.GEMINI_MODEL, apiKey, request)
                .candidates.firstOrNull()?.content?.parts?.firstOrNull()?.text
                ?.trim()?.takeIf(String::isNotBlank)
        }.getOrNull() ?: return null

        return "$summary\n$conclusion"
    }

    private fun buildPrompt(
        prediction: AiPrediction,
        remote: RemoteAnalysisSummary,
        exif: ExifSummary,
        ela: ElaSummary,
        imageCondition: ImageConditionSummary,
    ): String {
        val sources = remote.exactMatches.take(5).joinToString(" / ") { "${it.source}: ${it.title}" }
        return """
            아래 분석값만 사용해 한국어로 2~3문장의 간결한 근거 요약을 작성하세요.
            마지막 결론은 앱이 별도로 붙이므로 결론이나 진위 판정을 쓰지 마세요.
            '직접 촬영 확률' 같은 새 숫자를 만들지 말고, EXIF 없음이나 ELA만으로 합성 또는 편집 여부를 판단하지 마세요.
            AI 생성 확률이 매우 낮고, 동일 이미지 결과가 0건이며, EXIF 촬영 정보가 있으면 그 근거가 긍정적이라는 점은 분명히 요약하세요.

            AI 생성 확률: ${prediction.fakeScore?.let { "${(it * 100).roundToInt()}%" } ?: "분석 실패"}
            AI 분석 상태: ${prediction.status}
            동일 이미지 결과: ${remote.exactMatches.size}건
            주요 웹 출처: ${sources.ifBlank { "없음" }}
            웹 분석 상태: ${remote.status}
            ELA: ${ela.status} (${ela.detail})
            이미지 품질: ${imageCondition.status} (${imageCondition.detail})
            EXIF 존재: ${exif.hasMetadata}
            촬영 기기: ${exif.device}
            촬영 시간: ${exif.capturedAt}
        """.trimIndent()
    }
}
