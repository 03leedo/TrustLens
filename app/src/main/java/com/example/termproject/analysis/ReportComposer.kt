package com.example.termproject.analysis

import com.example.termproject.data.model.AiPrediction
import com.example.termproject.data.model.ElaSummary
import com.example.termproject.data.model.ExifSummary
import com.example.termproject.data.model.ImageConditionSummary
import com.example.termproject.data.model.RemoteAnalysisSummary
import kotlin.math.roundToInt

class ReportComposer {
    fun compose(
        prediction: AiPrediction,
        remote: RemoteAnalysisSummary,
        exif: ExifSummary,
        ela: ElaSummary,
        imageCondition: ImageConditionSummary,
    ): String {
        val ai = prediction.fakeScore
            ?.let { "AI 생성 확률은 ${(it * 100).roundToInt()}%로 분석되었습니다." }
            ?: "AI 생성 분석 결과를 가져오지 못했습니다."
        val web = when (remote.webMatch) {
            true -> "웹에서 동일 이미지 출처 ${remote.webResultCount ?: remote.exactMatches.size}건을 찾았습니다."
            false -> "웹에서 동일 이미지 출처를 찾지 못했습니다."
            null -> remote.status
        }
        val reference = "ELA는 '${ela.status}', 이미지 품질은 '${imageCondition.status}'로 참고하세요. " +
            if (exif.hasMetadata) "EXIF 촬영 정보가 남아 있습니다." else "EXIF 촬영 정보는 확인되지 않았습니다."
        val conclusion = EvidenceConclusionPolicy.conclusion(
            aiScore = prediction.fakeScore,
            exactMatchCount = remote.exactMatches.size,
            webMatch = remote.webMatch,
            hasExif = exif.hasMetadata,
        )
        return listOf(ai, web, reference, conclusion).joinToString("\n")
    }
}
