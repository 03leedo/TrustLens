package com.example.termproject.data.remote

import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Url

interface ClovaOcrService {
    @Multipart
    @POST
    suspend fun detectText(
        @Url url: String,
        @Header("X-OCR-SECRET") secret: String,
        @Part("message") message: RequestBody,
        @Part file: MultipartBody.Part,
    ): ClovaOcrResponse
}

data class ClovaOcrResponse(
    val images: List<ClovaImageResult> = emptyList(),
)

data class ClovaImageResult(
    val fields: List<ClovaTextField> = emptyList(),
)

data class ClovaTextField(
    val inferText: String? = null,
)
