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
                " JPEG가 아닌 이미지는 새 JPEG 압축에 대한 반응을 표시하므로 해석 신뢰도가 더 낮습니다."
            }

            ElaSummary(
                score = score,
                status = when {
                    score >= HIGH_THRESHOLD -> "압축 불일치 강함"
                    score >= MEDIUM_THRESHOLD -> "압축 불일치 일부"
                    else -> "압축 차이 신호 낮음"
                },
                detail = when {
                    score >= HIGH_THRESHOLD -> "압축 차이가 큰 영역이 보입니다. Heatmap에서 밝은 영역을 확인하되 조작 여부를 단정할 수는 없습니다."
                    score >= MEDIUM_THRESHOLD -> "일부 영역의 압축 차이가 감지되었습니다. Heatmap은 조작 확률이 아니라 압축 차이 위치를 보여줍니다."
                    else -> "압축 차이 신호가 약합니다. 합성 흔적이 없다는 뜻은 아니며, 한 번에 저장된 합성·AI·PNG 이미지는 낮게 나올 수 있습니다."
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
