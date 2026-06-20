package com.example.termproject.data.remote

import com.google.gson.JsonObject
import okhttp3.MultipartBody
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Url

interface HiveAiDetectionService {
    @Multipart
    @POST
    suspend fun detectAiGenerated(
        @Url url: String,
        @Header("Authorization") authorization: String,
        @Part media: MultipartBody.Part,
    ): JsonObject
}
