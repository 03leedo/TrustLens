package com.example.termproject.analysis

import com.example.termproject.data.model.AiPrediction
import com.example.termproject.data.model.ExifSummary
import com.example.termproject.data.model.RemoteAnalysisSummary

class ReportComposer {
    fun compose(
        prediction: AiPrediction,
        remote: RemoteAnalysisSummary,
        exif: ExifSummary,
    ): String {
        val aiSentence = prediction.fakeScore?.let { score ->
            when {
                score >= 0.75f -> "AI 생성 또는 편집 가능성이 높게 나타났습니다."
                score >= 0.45f -> "AI 생성 가능성은 중간 수준으로, 추가 검증이 필요합니다."
                else -> "AI 생성 가능성은 낮게 나타났습니다."
            }
        } ?: "AI 생성 여부는 아직 산출되지 않았습니다."

        val webSentence = when (remote.webMatch) {
            true -> "웹에서 유사 이미지가 발견되어 재사용 가능성을 확인해야 합니다."
            false -> "웹 유사 이미지는 발견되지 않았습니다."
            null -> "웹 유사 이미지 분석은 API 설정 후 사용할 수 있습니다."
        }

        val textSentence = when (remote.textDetected) {
            true -> "이미지 안에서 텍스트가 감지되었습니다."
            false -> "이미지 안에서 텍스트는 감지되지 않았습니다."
            null -> "OCR 분석은 API 설정 후 사용할 수 있습니다."
        }

        val exifSentence = if (exif.hasMetadata) {
            "EXIF 메타데이터가 남아 있어 촬영 기기나 촬영 시각을 참고할 수 있습니다."
        } else {
            "원본 촬영 정보를 확인할 EXIF 메타데이터가 없습니다."
        }

        return listOf(
            aiSentence,
            webSentence,
            textSentence,
            exifSentence,
            "종합적으로 AI 점수, 웹 재사용 흔적, OCR 결과, EXIF 정보를 함께 보고 판단하세요.",
        ).joinToString(separator = "\n")
    }
}
