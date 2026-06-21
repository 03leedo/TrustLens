package com.example.termproject.data.repository

import android.content.Context
import android.net.Uri
import com.example.termproject.analysis.ElaAnalyzer
import com.example.termproject.analysis.ExifAnalyzer
import com.example.termproject.analysis.GeminiReportClient
import com.example.termproject.analysis.HiveAiDetectionClient
import com.example.termproject.analysis.ImageConditionClassifier
import com.example.termproject.analysis.RemoteAnalysisClient
import com.example.termproject.analysis.ReportComposer
import com.example.termproject.data.local.AnalysisHistoryEntity
import com.example.termproject.data.local.AppDatabase
import com.example.termproject.data.local.toEntity
import com.example.termproject.data.model.AnalysisResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class AnalysisRepository private constructor(
    private val database: AppDatabase,
    private val exifAnalyzer: ExifAnalyzer,
    private val elaAnalyzer: ElaAnalyzer,
    private val imageConditionClassifier: ImageConditionClassifier,
    private val hiveAiDetectionClient: HiveAiDetectionClient,
    private val remoteClient: RemoteAnalysisClient,
    private val geminiReportClient: GeminiReportClient,
    private val reportComposer: ReportComposer,
) {
    fun observeAllHistory(): Flow<List<AnalysisHistoryEntity>> =
        database.analysisHistoryDao().observeAll()

    fun observeRecentHistory(limit: Int = 3): Flow<List<AnalysisHistoryEntity>> =
        database.analysisHistoryDao().observeRecent(limit)

    suspend fun findHistory(id: Long): AnalysisResult? =
        withContext(Dispatchers.IO) {
            database.analysisHistoryDao().findById(id)?.toResult()
        }

    suspend fun deleteHistory(id: Long) =
        withContext(Dispatchers.IO) {
            database.analysisHistoryDao().deleteById(id)
        }

    suspend fun clearHistory() =
        withContext(Dispatchers.IO) {
            database.analysisHistoryDao().clearAll()
        }

    suspend fun analyzeImage(imageUri: Uri): Long =
        withContext(Dispatchers.IO) {
            coroutineScope {
                val hiveAi = async { hiveAiDetectionClient.detect(imageUri) }
                val exif = async { exifAnalyzer.analyze(imageUri) }
                val ela = async { elaAnalyzer.analyze(imageUri) }
                val imageCondition = async { imageConditionClassifier.analyze(imageUri) }
                val remote = async { remoteClient.analyze(imageUri) }

                val aiPrediction = hiveAi.await()
                val exifSummary = exif.await()
                val elaSummary = ela.await()
                val imageConditionSummary = imageCondition.await()
                val remoteSummary = remote.await()
                val report = geminiReportClient.generateReport(
                    prediction = aiPrediction,
                    remote = remoteSummary,
                    exif = exifSummary,
                    ela = elaSummary,
                    imageCondition = imageConditionSummary,
                ) ?: reportComposer.compose(
                    prediction = aiPrediction,
                    remote = remoteSummary,
                    exif = exifSummary,
                    ela = elaSummary,
                    imageCondition = imageConditionSummary,
                )
                val result = AnalysisResult(
                    imageUri = imageUri.toString(),
                    aiScore = aiPrediction.fakeScore,
                    aiStatus = aiPrediction.status,
                    webMatch = remoteSummary.webMatch,
                    webResultCount = remoteSummary.webResultCount,
                    remoteStatus = remoteSummary.status,
                    exactMatches = remoteSummary.exactMatches,
                    exif = exifSummary,
                    ela = elaSummary,
                    imageCondition = imageConditionSummary,
                    finalReport = report,
                    createdAt = System.currentTimeMillis(),
                )

                database.analysisHistoryDao().insert(result.toEntity())
            }
        }

    companion object {
        @Volatile
        private var instance: AnalysisRepository? = null

        fun getInstance(context: Context): AnalysisRepository =
            instance ?: synchronized(this) {
                instance ?: AnalysisRepository(
                    database = AppDatabase.getInstance(context),
                    exifAnalyzer = ExifAnalyzer(context.applicationContext),
                    elaAnalyzer = ElaAnalyzer(context.applicationContext),
                    imageConditionClassifier = ImageConditionClassifier(context.applicationContext),
                    hiveAiDetectionClient = HiveAiDetectionClient(context.applicationContext),
                    remoteClient = RemoteAnalysisClient(context.applicationContext),
                    geminiReportClient = GeminiReportClient(),
                    reportComposer = ReportComposer(),
                ).also { instance = it }
            }
    }
}
