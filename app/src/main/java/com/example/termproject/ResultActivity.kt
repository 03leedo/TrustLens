package com.example.termproject

import android.net.Uri
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.termproject.data.model.AnalysisResult
import com.example.termproject.data.repository.AnalysisRepository
import com.example.termproject.databinding.ActivityResultBinding
import com.example.termproject.ui.result.ResultExifFragment
import com.example.termproject.ui.result.ResultOcrFragment
import com.example.termproject.ui.result.ResultPage
import com.example.termproject.ui.result.ResultPagerAdapter
import com.example.termproject.ui.result.ResultSummaryFragment
import com.google.android.material.tabs.TabLayoutMediator
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class ResultActivity : AppCompatActivity() {
    private lateinit var binding: ActivityResultBinding
    private var tabMediator: TabLayoutMediator? = null
    private val repository by lazy {
        AnalysisRepository.getInstance(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityResultBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.main.applySystemBarInsets()
        binding.closeButton.setOnClickListener { finish() }

        val historyId = intent.getLongExtra(EXTRA_HISTORY_ID, -1L)
        if (historyId <= 0L) {
            finish()
            return
        }

        lifecycleScope.launch {
            val result = repository.findHistory(historyId)
            if (result == null) {
                finish()
            } else {
                render(result)
            }
        }
    }

    private fun render(result: AnalysisResult) = with(binding) {
        previewImage.setImageURI(Uri.parse(result.imageUri))
        createdAtText.text = DATE_FORMAT.format(Date(result.createdAt))
        val signal = listOf(
            "텍스트 ${result.textDetected.asSignal()}",
            "웹 ${result.webMatch.asSignal()}",
            "EXIF ${if (result.exif.hasMetadata) "있음" else "없음"}",
        ).joinToString(" · ")
        val pages = listOf(
            ResultPage(
                title = "요약",
                fragment = ResultSummaryFragment.newInstance(
                    aiScore = result.aiScore.asPercent(),
                    aiStatus = result.aiStatus,
                    signal = signal,
                    report = result.finalReport,
                ),
            ),
            ResultPage(
                title = "OCR",
                fragment = ResultOcrFragment.newInstance(result.ocrText.ifBlank { "없음" }),
            ),
            ResultPage(
                title = "EXIF",
                fragment = ResultExifFragment.newInstance(
                    exif = "EXIF 메타데이터: ${if (result.exif.hasMetadata) "있음" else "없음"}",
                    device = "촬영 기기: ${result.exif.device}",
                    capturedAt = "촬영 시간: ${result.exif.capturedAt}",
                    gps = "GPS: ${if (result.exif.hasGps) "있음" else "없음"}",
                ),
            ),
        )
        resultPager.adapter = ResultPagerAdapter(this@ResultActivity, pages)
        tabMediator?.detach()
        tabMediator = TabLayoutMediator(resultTabs, resultPager) { tab, position ->
            tab.text = pages[position].title
        }.also { it.attach() }
    }

    override fun onDestroy() {
        tabMediator?.detach()
        tabMediator = null
        super.onDestroy()
    }

    private fun Float?.asPercent(): String =
        this?.let { "${(it * 100).roundToInt()}%" } ?: "--"

    private fun Boolean?.asSignal(): String =
        when (this) {
            true -> "감지됨"
            false -> "없음"
            null -> "대기"
        }

    companion object {
        const val EXTRA_HISTORY_ID = "extra_history_id"
        private val DATE_FORMAT = SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.KOREA)
    }
}
