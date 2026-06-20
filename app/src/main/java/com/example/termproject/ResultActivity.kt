package com.example.termproject

import android.net.Uri
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.termproject.data.model.AnalysisResult
import com.example.termproject.data.repository.AnalysisRepository
import com.example.termproject.databinding.ActivityResultBinding
import com.example.termproject.ui.result.ResultDistributionFragment
import com.example.termproject.ui.result.ResultForensicsFragment
import com.example.termproject.ui.result.ResultPage
import com.example.termproject.ui.result.ResultPagerAdapter
import com.example.termproject.ui.result.ResultSummaryFragment
import com.google.android.material.tabs.TabLayoutMediator
import com.google.gson.Gson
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
        val webSummary = when (result.webMatch) {
            true -> "동일 이미지 발견 · ${result.webResultCount ?: result.exactMatches.size}건"
            false -> "동일 이미지 없음"
            null -> "검색 미완료\n${result.remoteStatus}"
        }
        val pages = listOf(
            ResultPage(
                title = "종합 리포트",
                fragment = ResultSummaryFragment.newInstance(
                    ai = "AI 생성 확률: ${result.aiScore.asPercent()}\n${result.aiStatus}",
                    web = webSummary,
                    ela = "참고용 표시 · ${result.ela.status}",
                    imageCondition = "${result.imageCondition.status}\n${result.imageCondition.detail}",
                    report = result.finalReport,
                ),
            ),
            ResultPage(
                title = "동일 이미지",
                fragment = ResultDistributionFragment.newInstance(
                    matchesJson = Gson().toJson(result.exactMatches),
                    remoteStatus = result.remoteStatus,
                ),
            ),
            ResultPage(
                title = "참고 정보",
                fragment = ResultForensicsFragment.newInstance(
                    ela = "ELA 압축 차이 지표: ${result.ela.score.asPercent()} · ${result.ela.status}",
                    elaDetail = result.ela.detail,
                    elaHeatmap = result.ela.heatmapUri,
                    elaOverlay = result.ela.overlayUri,
                    imageCondition = "${result.imageCondition.status}\n${result.imageCondition.detail}",
                    exif = listOf(
                        "메타데이터: ${if (result.exif.hasMetadata) "있음" else "없음"}",
                        "촬영 기기: ${result.exif.device}",
                        "촬영 시간: ${result.exif.capturedAt}",
                        "GPS: ${if (result.exif.hasGps) "있음" else "없음"}",
                    ).joinToString("\n"),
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

    companion object {
        const val EXTRA_HISTORY_ID = "extra_history_id"
        private val DATE_FORMAT = SimpleDateFormat("yyyy.MM.dd HH:mm", Locale.KOREA)
    }
}
