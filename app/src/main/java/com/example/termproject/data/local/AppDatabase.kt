package com.example.termproject.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [AnalysisHistoryEntity::class],
    version = 7,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun analysisHistoryDao(): AnalysisHistoryDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "image_trust.db",
                )
                    .addMigrations(MIGRATION_5_6, MIGRATION_6_7)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE analysis_history ADD COLUMN conditionLabels TEXT NOT NULL DEFAULT ''",
                )
                database.execSQL(
                    "ALTER TABLE analysis_history ADD COLUMN conditionStatus TEXT NOT NULL " +
                        "DEFAULT '이전 분석 · 화질 상태 미측정'",
                )
                database.execSQL(
                    "ALTER TABLE analysis_history ADD COLUMN conditionDetail TEXT NOT NULL DEFAULT ''",
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE analysis_history_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        imageUri TEXT NOT NULL,
                        aiScore REAL,
                        aiStatus TEXT NOT NULL,
                        webMatch INTEGER,
                        webResultCount INTEGER,
                        remoteStatus TEXT NOT NULL,
                        exactMatchesJson TEXT NOT NULL,
                        exifExists INTEGER NOT NULL,
                        exifDevice TEXT NOT NULL,
                        exifCapturedAt TEXT NOT NULL,
                        exifGpsExists INTEGER NOT NULL,
                        elaScore REAL,
                        elaStatus TEXT NOT NULL,
                        elaDetail TEXT NOT NULL,
                        elaHeatmapUri TEXT NOT NULL,
                        elaOverlayUri TEXT NOT NULL,
                        conditionLabels TEXT NOT NULL,
                        conditionStatus TEXT NOT NULL,
                        conditionDetail TEXT NOT NULL,
                        finalReport TEXT NOT NULL,
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                database.execSQL(
                    """
                    INSERT INTO analysis_history_new (
                        id, imageUri, aiScore, aiStatus, webMatch, webResultCount, remoteStatus,
                        exactMatchesJson, exifExists, exifDevice, exifCapturedAt, exifGpsExists,
                        elaScore, elaStatus, elaDetail, elaHeatmapUri, elaOverlayUri,
                        conditionLabels, conditionStatus, conditionDetail, finalReport, createdAt
                    )
                    SELECT
                        id, imageUri, aiScore, aiStatus, webMatch, webResultCount, remoteStatus,
                        '[]', exifExists, exifDevice, exifCapturedAt, exifGpsExists,
                        elaScore, elaStatus, elaDetail, elaHeatmapUri, elaOverlayUri,
                        conditionLabels, conditionStatus, conditionDetail, finalReport, createdAt
                    FROM analysis_history
                    """.trimIndent(),
                )
                database.execSQL("DROP TABLE analysis_history")
                database.execSQL("ALTER TABLE analysis_history_new RENAME TO analysis_history")
            }
        }
    }
}
