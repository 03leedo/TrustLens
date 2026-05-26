package com.example.termproject.data.repository

import android.content.Context
import android.net.Uri
import com.example.termproject.analysis.ExifAnalyzer
import com.example.termproject.analysis.GeminiReportClient
import com.example.termproject.analysis.RemoteAnalysisClient
import com.example.termproject.analysis.ReportComposer
import com.example.termproject.analysis.TfLiteAiClassifier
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
    private val classifier: TfLiteAiClassifier,
    private val remoteClient: RemoteAnalysisClient,
    private val geminiReportClient: GeminiReportClient,
    private val reportComposer: ReportComposer,
) {
    fun observeRecentHistory(): Flow<List<AnalysisHistoryEntity>> =
        database.analysisHistoryDao().observeRecent()

    suspend fun findHistory(id: Long): AnalysisResult? =
        withContext(Dispatchers.IO) {
            database.analysisHistoryDao().findById(id)?.toResult()
        }

    suspend fun analyzeImage(imageUri: Uri): Long =
        withContext(Dispatchers.IO) {
            coroutineScope {
                val ai = async { classifier.classify(imageUri) }
                val exif = async { exifAnalyzer.analyze(imageUri) }
                val remote = async { remoteClient.analyze(imageUri) }

                val aiPrediction = ai.await()
                val exifSummary = exif.await()
                val remoteSummary = remote.await()
                val report = geminiReportClient.generateReport(
                    prediction = aiPrediction,
                    remote = remoteSummary,
                    exif = exifSummary,
                ) ?: reportComposer.compose(aiPrediction, remoteSummary, exifSummary)
                val result = AnalysisResult(
                    imageUri = imageUri.toString(),
                    aiScore = aiPrediction.fakeScore,
                    aiStatus = aiPrediction.status,
                    textDetected = remoteSummary.textDetected,
                    ocrText = remoteSummary.ocrText,
                    webMatch = remoteSummary.webMatch,
                    exif = exifSummary,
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
                    classifier = TfLiteAiClassifier(context.applicationContext),
                    remoteClient = RemoteAnalysisClient(context.applicationContext),
                    geminiReportClient = GeminiReportClient(),
                    reportComposer = ReportComposer(),
                ).also { instance = it }
            }
    }
}
