package com.example.termproject.data.remote

import com.google.gson.annotations.SerializedName
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Url

interface ExactMatchProxyService {
    @POST
    suspend fun findExactMatches(
        @Url endpoint: String,
        @Body image: RequestBody,
    ): Response<ExactMatchProxyResponse>
}

data class ExactMatchProxyResponse(
    @SerializedName("exact_matches")
    val exactMatches: List<ExactMatchProxyResult> = emptyList(),
    val error: String? = null,
    @SerializedName("cleanup_public_id")
    val cleanupPublicId: String? = null,
)

data class ExactMatchProxyResult(
    val position: Int = 0,
    val title: String? = null,
    val source: String? = null,
    val link: String? = null,
    val thumbnail: String? = null,
    val date: String? = null,
)
