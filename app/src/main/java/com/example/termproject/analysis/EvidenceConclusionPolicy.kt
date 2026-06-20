package com.example.termproject.analysis

object EvidenceConclusionPolicy {
    fun conclusion(
        aiScore: Float?,
        exactMatchCount: Int,
        webMatch: Boolean?,
        hasExif: Boolean,
    ): String = when {
        isHighAi(aiScore) && hasExactMatch(exactMatchCount, webMatch) ->
            "AI 생성 가능성이 높고 동일 이미지도 웹에서 발견되어, 직접 촬영본보다는 생성 또는 재유통 이미지일 가능성이 큽니다. 최초 게시물 확인이 필요합니다."
        isHighAi(aiScore) ->
            "AI 생성 가능성이 높게 나타나 직접 촬영본으로 보기 어렵습니다."
        hasExactMatch(exactMatchCount, webMatch) && isLowAi(aiScore) ->
            "AI 생성 가능성은 낮지만 동일 이미지가 웹에서 발견되어, 직접 촬영 원본이라기보다 이미 유통된 이미지이거나 재저장본일 가능성이 있습니다."
        hasExactMatch(exactMatchCount, webMatch) ->
            "동일 이미지가 웹에서 발견되어 재유통 또는 재저장된 이미지일 가능성이 있으며, 최초 게시물 확인이 필요합니다."
        webMatch == false && isVeryLowAi(aiScore) && hasExif ->
            "AI 생성 가능성이 매우 낮고 동일 이미지 출처도 발견되지 않았으며 EXIF 촬영 정보가 남아 있어, 직접 촬영본일 가능성이 높습니다."
        webMatch == false && isLowAi(aiScore) && hasExif ->
            "AI 생성 가능성이 낮고 동일 이미지 출처도 발견되지 않았으며 EXIF 촬영 정보가 남아 있어, 직접 촬영본일 가능성이 높습니다."
        webMatch == false && isLowAi(aiScore) && !hasExif ->
            "AI 생성 가능성과 기존 웹 유통 신호는 낮지만, EXIF 촬영 정보가 없어 직접 촬영 여부는 추가 확인이 필요합니다."
        webMatch == false && aiScore == null && hasExif ->
            "동일 이미지 출처는 발견되지 않았고 EXIF 촬영 정보도 남아 있어 직접 촬영본일 가능성이 있습니다. 다만 AI 생성 분석은 완료되지 않아 판단 근거가 제한적입니다."
        webMatch == null && isLowAi(aiScore) && hasExif ->
            "AI 생성 가능성이 낮고 EXIF 촬영 정보가 남아 있어 직접 촬영본일 가능성이 높습니다. 다만 동일 이미지 검색이 완료되지 않아 웹 유통 여부는 확인하지 못했습니다."
        webMatch == false && hasExif ->
            "동일 이미지 출처가 발견되지 않았고 EXIF 촬영 정보가 남아 있어 직접 촬영본일 가능성이 있습니다."
        else ->
            "현재 확인된 근거만으로 이미지의 원본 여부를 확정하기는 어렵습니다."
    }

    private fun hasExactMatch(exactMatchCount: Int, webMatch: Boolean?): Boolean =
        exactMatchCount > 0 || webMatch == true

    private fun isHighAi(aiScore: Float?): Boolean =
        aiScore != null && aiScore >= 0.65f

    private fun isLowAi(aiScore: Float?): Boolean =
        aiScore != null && aiScore <= 0.25f

    private fun isVeryLowAi(aiScore: Float?): Boolean =
        aiScore != null && aiScore <= 0.05f
}
