package com.example.termproject.analysis

import android.content.Context
import android.net.Uri
import com.example.termproject.BuildConfig
import com.example.termproject.data.model.AiPrediction
import com.example.termproject.data.remote.HiveAiDetectionService
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class HiveAiDetectionClient(private val context: Context) {
    private val service: HiveAiDetectionService by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.thehive.ai/")
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(HiveAiDetectionService::class.java)
    }

    suspend fun detect(imageUri: Uri): AiPrediction {
        val apiKey = BuildConfig.HIVE_API_KEY
        if (apiKey.isBlank()) {
            return AiPrediction(
                fakeScore = null,
                status = "Hive API 키 미설정",
            )
        }

        return runCatching {
            val mimeType = context.contentResolver.getType(imageUri).ifNullOrBlank("image/jpeg")
            val extension = mimeType.substringAfter("/", "jpg").ifBlank { "jpg" }
            val bytes = context.contentResolver.openInputStream(imageUri)?.use { it.readBytes() }
                ?: return AiPrediction(null, "Hive 이미지 읽기 실패")
            val media = MultipartBody.Part.createFormData(
                "media",
                "upload.$extension",
                bytes.toRequestBody(mimeType.toMediaType()),
            )
            val response = service.detectAiGenerated(
                url = BuildConfig.HIVE_API_URL,
                authorization = "Bearer $apiKey",
                media = media,
            )
            val scores = response.extractHiveScores()
            val aiGenerated = listOfNotNull(
                scores.aiGenerated,
                scores.deepfake,
                scores.notAiGenerated?.let { 1f - it },
            ).maxOrNull()

            AiPrediction(
                fakeScore = aiGenerated?.coerceIn(0f, 1f),
                status = if (aiGenerated != null) {
                    "Hive V3 AI Detection 완료"
                } else {
                    "Hive V3 응답 파싱 대기"
                },
            )
        }.getOrElse {
            AiPrediction(
                fakeScore = null,
                status = "Hive V3 AI Detection 실패: ${it.localizedMessage ?: "알 수 없음"}",
            )
        }
    }

    private fun JsonObject.extractHiveScores(): HiveScores {
        val scores = HiveScores()
        collectScores(this, scores)
        return scores
    }

    private fun collectScores(element: JsonElement, scores: HiveScores) {
        when {
            element.isJsonObject -> collectObjectScores(element.asJsonObject, scores)
            element.isJsonArray -> element.asJsonArray.forEach { collectScores(it, scores) }
        }
    }

    private fun collectObjectScores(json: JsonObject, scores: HiveScores) {
        json.entrySet().forEach { (key, value) ->
            val normalizedKey = key.normalizeHiveLabel()
            value.asFloatOrNull()?.let { score ->
                when {
                    normalizedKey.isAiGeneratedLabel() -> scores.aiGenerated = maxOf(scores.aiGenerated ?: 0f, score)
                    normalizedKey.isNotAiGeneratedLabel() -> scores.notAiGenerated = maxOf(scores.notAiGenerated ?: 0f, score)
                    normalizedKey.contains("deepfake") -> scores.deepfake = maxOf(scores.deepfake ?: 0f, score)
                }
            }
        }

        val label = listOf("class", "label", "name")
            .firstNotNullOfOrNull { json.get(it)?.asStringOrNull() }
            ?.normalizeHiveLabel()
        val score = listOf("score", "confidence", "value", "probability")
            .firstNotNullOfOrNull { json.get(it)?.asFloatOrNull() }
        if (label != null && score != null) {
            when {
                label.isAiGeneratedLabel() -> scores.aiGenerated = maxOf(scores.aiGenerated ?: 0f, score)
                label.isNotAiGeneratedLabel() -> scores.notAiGenerated = maxOf(scores.notAiGenerated ?: 0f, score)
                label.contains("deepfake") -> scores.deepfake = maxOf(scores.deepfake ?: 0f, score)
            }
        }

        json.entrySet().forEach { (_, value) -> collectScores(value, scores) }
    }

    private fun JsonElement.asFloatOrNull(): Float? =
        runCatching {
            if (isJsonPrimitive && asJsonPrimitive.isNumber) asFloat else null
        }.getOrNull()

    private fun JsonElement.asStringOrNull(): String? =
        runCatching {
            if (isJsonPrimitive && asJsonPrimitive.isString) asString else null
        }.getOrNull()

    private fun String.normalizeHiveLabel(): String =
        lowercase()
            .replace("-", "_")
            .replace(" ", "_")

    private fun String.isAiGeneratedLabel(): Boolean =
        (contains("ai_generated") || contains("generated")) && !isNotAiGeneratedLabel()

    private fun String.isNotAiGeneratedLabel(): Boolean =
        contains("not_ai_generated") || contains("not_generated") || contains("human") || contains("natural")

    private fun String?.ifNullOrBlank(defaultValue: String): String =
        if (isNullOrBlank()) defaultValue else this

    private data class HiveScores(
        var aiGenerated: Float? = null,
        var notAiGenerated: Float? = null,
        var deepfake: Float? = null,
    )
}
