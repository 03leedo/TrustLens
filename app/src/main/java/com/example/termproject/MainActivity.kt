package com.example.termproject

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.termproject.data.repository.AnalysisRepository
import com.example.termproject.databinding.ActivityMainBinding
import com.example.termproject.ui.history.HistoryAdapter
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var historyAdapter: HistoryAdapter
    private var selectedImageUri: Uri? = null

    private val repository by lazy {
        AnalysisRepository.getInstance(applicationContext)
    }

    private val imagePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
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
        observeHistory()
    }

    private fun setupHistory() {
        historyAdapter = HistoryAdapter { item ->
            startActivity(
                Intent(this, ResultActivity::class.java)
                    .putExtra(ResultActivity.EXTRA_HISTORY_ID, item.id),
            )
        }
        binding.historyRecyclerView.apply {
            adapter = historyAdapter
            layoutManager = LinearLayoutManager(this@MainActivity)
            isNestedScrollingEnabled = false
        }
    }

    private fun setupActions() {
        binding.selectImageButton.setOnClickListener {
            imagePicker.launch(arrayOf("image/*"))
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

    private fun observeHistory() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                repository.observeRecentHistory().collect { histories ->
                    historyAdapter.submitList(histories)
                    binding.emptyHistoryText.visibility = if (histories.isEmpty()) {
                        android.view.View.VISIBLE
                    } else {
                        android.view.View.GONE
                    }
                }
            }
        }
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
        binding.selectedImageText.text = uri.lastPathSegment ?: "이미지 선택됨"
        binding.analyzeButton.isEnabled = true
    }
}
