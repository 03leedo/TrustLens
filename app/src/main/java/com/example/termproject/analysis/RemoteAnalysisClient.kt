package com.example.termproject.analysis

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.termproject.BuildConfig
import com.example.termproject.data.model.ExactMatchResult
import com.example.termproject.data.model.RemoteAnalysisSummary
import com.example.termproject.data.remote.ExactMatchProxyService
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

class RemoteAnalysisClient(private val context: Context) {
    private val service: ExactMatchProxyService by lazy {
        Retrofit.Builder()
            .baseUrl("https://workers.dev/")
            .client(
                OkHttpClient.Builder()
                    .connectTimeout(20, TimeUnit.SECONDS)
                    .writeTimeout(60, TimeUnit.SECONDS)
                    .readTimeout(120, TimeUnit.SECONDS)
                    .callTimeout(180, TimeUnit.SECONDS)
                    .build(),
            )
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ExactMatchProxyService::class.java)
    }

    suspend fun analyze(imageUri: Uri): RemoteAnalysisSummary {
        val endpoint = BuildConfig.EXACT_MATCH_WORKER_URL
        if (endpoint.isBlank()) return unavailable("Cloudflare Worker URL 미설정")
        val bytes = prepareImage(imageUri)
            ?: return unavailable("Google Lens 검색용 이미지를 읽지 못했습니다.")

        return runCatching {
            val response = service.findExactMatches(
                endpoint = endpoint,
                image = bytes.toRequestBody("image/jpeg".toMediaType()),
            )
            if (!response.isSuccessful) {
                return unavailable(httpError(response.code(), response.errorBody()?.string()))
            }
            val body = response.body()
                ?: return unavailable("Google Lens Exact Matches 응답이 비어 있습니다.")
            body.error?.takeIf(String::isNotBlank)?.let { error ->
                return unavailable("Google Lens Exact Matches 실패: $error")
            }
            val matches = body.exactMatches
                .asSequence()
                .filter { !it.link.isNullOrBlank() }
                .take(MAX_RESULTS)
                .map { match ->
                    ExactMatchResult(
                        position = match.position,
                        title = match.title.orEmpty().ifBlank { "제목 없음" },
                        source = match.source.orEmpty().ifBlank { "출처 미상" },
                        link = match.link.orEmpty(),
                        thumbnail = match.thumbnail.orEmpty(),
                        date = match.date.orEmpty(),
                    )
                }.toList()
            RemoteAnalysisSummary(
                webMatch = matches.isNotEmpty(),
                webResultCount = matches.size,
                status = "Google Lens Exact Matches 분석 완료 · 임시 이미지 삭제 완료",
                exactMatches = matches,
            )
        }.getOrElse { error ->
            unavailable("Google Lens Exact Matches 연결 실패: ${error.localizedMessage ?: error.javaClass.simpleName}")
        }
    }

    private fun prepareImage(imageUri: Uri): ByteArray? {
        val original = context.contentResolver.openInputStream(imageUri)
            ?.use(BitmapFactory::decodeStream) ?: return null
        val longestEdge = max(original.width, original.height)
        val scaled = if (longestEdge > MAX_EDGE) {
            val scale = MAX_EDGE.toFloat() / longestEdge
            Bitmap.createScaledBitmap(
                original,
                (original.width * scale).roundToInt().coerceAtLeast(1),
                (original.height * scale).roundToInt().coerceAtLeast(1),
                true,
            )
        } else original
        return ByteArrayOutputStream().use { output ->
            if (!scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) return null
            output.toByteArray()
        }
    }

    private fun unavailable(status: String) = RemoteAnalysisSummary(null, null, status)

    private fun httpError(code: Int, payload: String?): String {
        val root = runCatching { JsonParser.parseString(payload.orEmpty()).asJsonObject }.getOrNull()
        val message = root?.get("error")?.asString.orEmpty().ifBlank { "오류 본문 없음" }
        val publicId = root?.get("cleanup_public_id")?.asString.orEmpty()
        return buildString {
            append("Google Lens 프록시 실패 (HTTP $code): $message")
            if (publicId.isNotBlank()) append(" · Cloudinary 수동 삭제 ID: $publicId")
        }
    }

    private companion object {
        const val MAX_RESULTS = 30
        const val MAX_EDGE = 1600
        const val JPEG_QUALITY = 88
    }
}
