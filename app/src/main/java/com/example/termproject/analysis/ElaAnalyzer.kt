package com.example.termproject.analysis

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.termproject.data.model.ElaSummary
import java.io.File
import java.io.FileOutputStream

class ElaAnalyzer(private val context: Context) {
    fun analyze(imageUri: Uri): ElaSummary =
        runCatching {
            val original = context.contentResolver.openInputStream(imageUri)?.use(BitmapFactory::decodeStream)
                ?: return ElaSummary(null, "ELA 분석 실패", "이미지를 읽을 수 없습니다.")
            val ela = ElaImageProcessor.analyze(original)
                ?: return ElaSummary(null, "ELA 분석 실패", "재압축 이미지를 생성할 수 없습니다.")
            val score = ela.score
            val timestamp = System.currentTimeMillis()
            val heatmapUri = saveBitmap(ela.heatmap, "ela_heatmap_$timestamp.png")
            val overlayUri = saveBitmap(ela.overlay, "ela_overlay_$timestamp.png")
            val formatNotice = if (isJpeg(imageUri)) {
                ""
            } else {
                " 이 파일은 JPEG가 아니어서, ELA 결과는 원본 압축 이력보다 앱이 새로 만든 JPEG 압축 차이에 더 가깝습니다."
            }

            ElaSummary(
                score = score,
                status = when {
                    score >= HIGH_THRESHOLD -> "압축 불일치 강함"
                    score >= MEDIUM_THRESHOLD -> "압축 불일치 일부"
                    else -> "압축 차이 신호 낮음"
                },
                detail = when {
                    score >= HIGH_THRESHOLD -> "이미지 안에서 JPEG 압축 반응이 크게 다른 영역이 보입니다. 밝게 표시된 부분은 다시 확인할 위치이며, 그 자체가 합성 또는 편집 확률은 아닙니다."
                    score >= MEDIUM_THRESHOLD -> "일부 영역에서 압축 반응 차이가 보입니다. 재저장, 강한 압축, 그림자, 질감 차이에서도 나타날 수 있으므로 AI 생성 분석과 웹 유통 정보와 함께 참고하세요."
                    else -> "압축 반응 차이가 작게 나타났습니다. 다만 AI 생성 이미지, PNG, 또는 이미 편집·합성된 뒤 하나의 새 이미지로 저장된 파일은 전체가 비슷하게 압축되어 ELA 차이가 작게 보일 수 있습니다."
                } + formatNotice,
                heatmapUri = heatmapUri,
                overlayUri = overlayUri,
            )
        }.getOrElse {
            ElaSummary(null, "ELA 분석 실패", it.localizedMessage ?: "알 수 없음")
        }

    private fun saveBitmap(bitmap: Bitmap, fileName: String): String =
        runCatching {
            val directory = File(context.filesDir, ELA_DIRECTORY).apply { mkdirs() }
            val file = File(directory, fileName)
            FileOutputStream(file).use { output ->
                bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, output)
            }
            Uri.fromFile(file).toString()
        }.getOrDefault("")

    private fun isJpeg(imageUri: Uri): Boolean {
        val mimeType = context.contentResolver.getType(imageUri)
        if (mimeType.equals("image/jpeg", ignoreCase = true)) return true
        val path = imageUri.lastPathSegment.orEmpty().lowercase()
        return path.endsWith(".jpg") || path.endsWith(".jpeg")
    }

    private companion object {
        const val ELA_DIRECTORY = "ela_visuals"
        const val PNG_QUALITY = 100
        const val MEDIUM_THRESHOLD = 0.18f
        const val HIGH_THRESHOLD = 0.36f
    }
}
