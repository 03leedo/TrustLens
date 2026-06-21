package com.example.termproject

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.termproject.data.repository.AnalysisRepository
import com.example.termproject.databinding.ActivityMainBinding
import com.example.termproject.ui.history.HistoryAdapter
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var historyAdapter: HistoryAdapter
    private var selectedImageUri: Uri? = null

    private val repository by lazy {
        AnalysisRepository.getInstance(applicationContext)
    }

    private val imagePicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(::onImageSelected)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.main.applySystemBarInsets()
        setupHistory()
        setupActions()
        setupDrawer()
        observeHistory()
    }

    private fun setupHistory() {
        historyAdapter = HistoryAdapter(
            onClick = { item ->
                startActivity(
                    Intent(this, ResultActivity::class.java)
                        .putExtra(ResultActivity.EXTRA_HISTORY_ID, item.id),
                )
            },
            onDelete = { item -> confirmDeleteHistory(item.id) },
        )
        binding.historyRecyclerView.apply {
            adapter = historyAdapter
            layoutManager = LinearLayoutManager(this@MainActivity)
            isNestedScrollingEnabled = false
        }
    }

    private fun setupActions() {
        binding.drawerButton.setOnClickListener {
            binding.drawerLayout.openDrawer(GravityCompat.START)
        }
        binding.selectImageButton.setOnClickListener {
            imagePicker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        }
        binding.analyzeButton.setOnClickListener {
            selectedImageUri?.let { uri ->
                startActivity(
                    Intent(this, AnalysisActivity::class.java)
                        .putExtra(AnalysisActivity.EXTRA_IMAGE_URI, uri.toString()),
                )
            }
        }
    }

    private fun setupDrawer() {
        binding.navigationView.setNavigationItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_analyze -> binding.main.smoothScrollTo(0, 0)
                R.id.nav_history -> binding.main.smoothScrollTo(0, binding.historyTitleText.top)
                R.id.nav_guide -> showAnalysisGuide()
                R.id.nav_clear_history -> confirmClearHistory()
            }
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            true
        }
    }

    private fun observeHistory() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                repository.observeRecentHistory().collect { histories ->
                    historyAdapter.submitList(histories)
                    binding.emptyHistoryText.visibility = if (histories.isEmpty()) {
                        View.VISIBLE
                    } else {
                        View.GONE
                    }
                }
            }
        }
    }

    private fun confirmDeleteHistory(historyId: Long) {
        MaterialAlertDialogBuilder(this)
            .setTitle("분석 이력 삭제")
            .setMessage("선택한 분석 이력을 삭제할까요?")
            .setNegativeButton("취소", null)
            .setPositiveButton("삭제") { _, _ ->
                lifecycleScope.launch {
                    repository.deleteHistory(historyId)
                }
            }
            .show()
    }

    private fun confirmClearHistory() {
        MaterialAlertDialogBuilder(this)
            .setTitle("이력 전체 삭제")
            .setMessage("저장된 분석 이력을 모두 삭제할까요?")
            .setNegativeButton("취소", null)
            .setPositiveButton("전체 삭제") { _, _ ->
                lifecycleScope.launch {
                    repository.clearHistory()
                }
            }
            .show()
    }

    private fun showAnalysisGuide() {
        MaterialAlertDialogBuilder(this)
            .setTitle("분석 기준 안내")
            .setMessage(
                """
                앱의 판단 범위
                이 앱은 부분 합성이나 부분 편집 여부를 찾아내는 포렌식 도구가 아닙니다. 핵심 목적은 AI 생성 가능성과 웹에 이미 유통된 이미지인지 확인하고, 판단에 참고할 파일 정보를 정리해 보여주는 것입니다.

                ELA
                ELA는 JPEG 압축이 이미지 안에서 얼마나 다르게 반응하는지 보는 보조 지표입니다. 역할은 합성 판정이 아니라 재저장, 강한 압축, 영역별 압축 차이가 있는지 참고로 보여주는 것입니다. 밝은 부분은 다시 확인할 위치이지 합성 확률은 아닙니다.

                EXIF 메타데이터
                촬영 기기, 촬영 시간, GPS 같은 파일 안의 촬영 정보를 확인합니다. 남아 있으면 직접 촬영 근거가 될 수 있지만, 메신저 전송이나 편집 과정에서 사라질 수 있습니다.

                이미지 품질
                흐림, 저조도, 노이즈, 과압축, 저대비를 확인합니다. 품질이 나쁘면 AI 분석, 웹 검색, ELA 해석을 더 조심해서 봐야 합니다.
                """.trimIndent(),
            )
            .setPositiveButton("확인", null)
            .show()
    }

    private fun onImageSelected(uri: Uri) {
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        selectedImageUri = uri
        binding.previewImage.setImageURI(uri)
        binding.selectedImageText.text = "갤러리 이미지 선택됨"
        binding.analyzeButton.isEnabled = true
    }
}
