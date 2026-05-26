package com.example.termproject.data.remote

import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Query

interface VisionApiService {
    @POST("v1/images:annotate")
    suspend fun analyzeImage(
        @Query("key") apiKey: String,
        @Body request: VisionRequest,
    ): VisionResponse
}

data class VisionRequest(
    val requests: List<VisionAnnotateRequest>,
)

data class VisionAnnotateRequest(
    val image: VisionImage,
    val features: List<VisionFeature>,
)

data class VisionImage(
    val content: String,
)

data class VisionFeature(
    val type: String,
    val maxResults: Int = 5,
)

data class VisionResponse(
    val responses: List<VisionAnnotateResponse> = emptyList(),
)

data class VisionAnnotateResponse(
    val fullTextAnnotation: VisionTextAnnotation? = null,
    val webDetection: VisionWebDetection? = null,
)

data class VisionTextAnnotation(
    val text: String? = null,
)

data class VisionWebDetection(
    val fullMatchingImages: List<VisionWebImage>? = null,
    val partialMatchingImages: List<VisionWebImage>? = null,
)

data class VisionWebImage(
    val url: String? = null,
)
