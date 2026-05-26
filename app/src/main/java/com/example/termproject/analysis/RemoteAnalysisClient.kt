package com.example.termproject.analysis

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.termproject.BuildConfig
import com.example.termproject.data.model.RemoteAnalysisSummary
import com.example.termproject.data.remote.ClovaOcrService
import com.example.termproject.data.remote.VisionAnnotateRequest
import com.example.termproject.data.remote.VisionApiService
import com.example.termproject.data.remote.VisionFeature
import com.example.termproject.data.remote.VisionImage
import com.example.termproject.data.remote.VisionRequest
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.UUID

class RemoteAnalysisClient(private val context: Context) {
    private val visionService: VisionApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://vision.googleapis.com/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(VisionApiService::class.java)
    }

    private val clovaService: ClovaOcrService by lazy {
        Retrofit.Builder()
            .baseUrl("https://example.com/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ClovaOcrService::class.java)
    }

    suspend fun analyze(imageUri: Uri): RemoteAnalysisSummary = coroutineScope {
        val vision = async { analyzeWithVision(imageUri) }
        val clova = async { analyzeWithClova(imageUri) }

        val visionResult = vision.await()
        val clovaResult = clova.await()
        val ocrText = clovaResult.text.ifBlank { visionResult.text }

        RemoteAnalysisSummary(
            textDetected = visionResult.textDetected ?: ocrText.takeIf { it.isNotBlank() }?.let { true },
            ocrText = ocrText,
            webMatch = visionResult.webMatch,
            status = listOf(visionResult.status, clovaResult.status)
                .filter { it.isNotBlank() }
                .joinToString(" / "),
        )
    }

    private suspend fun analyzeWithVision(imageUri: Uri): VisionPartial {
        val apiKey = BuildConfig.GOOGLE_VISION_API_KEY
        if (apiKey.isBlank()) {
            return VisionPartial(status = "Google Vision API 키 미설정")
        }

        return runCatching {
            val bytes = context.contentResolver.openInputStream(imageUri)?.use { it.readBytes() }
                ?: return VisionPartial(status = "Vision 이미지 읽기 실패")
            val request = VisionRequest(
                requests = listOf(
                    VisionAnnotateRequest(
                        image = VisionImage(Base64.encodeToString(bytes, Base64.NO_WRAP)),
                        features = listOf(
                            VisionFeature("WEB_DETECTION"),
                            VisionFeature("TEXT_DETECTION"),
                        ),
                    ),
                ),
            )
            val response = visionService.analyzeImage(apiKey, request).responses.firstOrNull()
            val text = response?.fullTextAnnotation?.text.orEmpty()
            val webDetection = response?.webDetection
            val hasMatch = !webDetection?.fullMatchingImages.isNullOrEmpty() ||
                !webDetection?.partialMatchingImages.isNullOrEmpty()

            VisionPartial(
                textDetected = text.isNotBlank(),
                text = text,
                webMatch = hasMatch,
                status = "Google Vision 분석 완료",
            )
        }.getOrElse {
            VisionPartial(status = "Google Vision 실패: ${it.localizedMessage ?: "알 수 없음"}")
        }
    }

    private suspend fun analyzeWithClova(imageUri: Uri): ClovaPartial {
        val endpoint = BuildConfig.CLOVA_OCR_URL
        val secret = BuildConfig.CLOVA_OCR_SECRET
        if (endpoint.isBlank() || secret.isBlank()) {
            return ClovaPartial(status = "CLOVA OCR 키 미설정")
        }

        return runCatching {
            val mimeType = context.contentResolver.getType(imageUri).orEmpty()
            val format = mimeType.substringAfter("/", "jpg").ifBlank { "jpg" }
            val bytes = context.contentResolver.openInputStream(imageUri)?.use { it.readBytes() }
                ?: return ClovaPartial(status = "CLOVA 이미지 읽기 실패")
            val imageBody = bytes.toRequestBody(mimeType.ifBlank { "image/jpeg" }.toMediaType())
            val imagePart = MultipartBody.Part.createFormData(
                "file",
                "image.$format",
                imageBody,
            )
            val message = """
                {
                  "version": "V2",
                  "requestId": "${UUID.randomUUID()}",
                  "timestamp": ${System.currentTimeMillis()},
                  "images": [{"format": "$format", "name": "uploaded"}]
                }
            """.trimIndent().toRequestBody("application/json".toMediaType())

            val response = clovaService.detectText(endpoint, secret, message, imagePart)
            val text = response.images
                .flatMap { it.fields }
                .mapNotNull { it.inferText }
                .joinToString("\n")
            ClovaPartial(text = text, status = "CLOVA OCR 분석 완료")
        }.getOrElse {
            ClovaPartial(status = "CLOVA OCR 실패: ${it.localizedMessage ?: "알 수 없음"}")
        }
    }

    private data class VisionPartial(
        val textDetected: Boolean? = null,
        val text: String = "",
        val webMatch: Boolean? = null,
        val status: String = "",
    )

    private data class ClovaPartial(
        val text: String = "",
        val status: String = "",
    )
}
