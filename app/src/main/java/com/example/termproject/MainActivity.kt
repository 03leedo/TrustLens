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
