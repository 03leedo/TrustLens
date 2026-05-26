package com.example.termproject

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.termproject.data.repository.AnalysisRepository
import com.example.termproject.databinding.ActivityAnalysisBinding
import kotlinx.coroutines.launch

class AnalysisActivity : AppCompatActivity() {
    private lateinit var binding: ActivityAnalysisBinding
    private lateinit var imageUri: Uri

    private val viewModel: AnalysisViewModel by viewModels {
        AnalysisViewModelFactory(AnalysisRepository.getInstance(applicationContext))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityAnalysisBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.main.applySystemBarInsets()

        val uriText = intent.getStringExtra(EXTRA_IMAGE_URI)
        if (uriText.isNullOrBlank()) {
            finish()
            return
        }
        imageUri = Uri.parse(uriText)
        binding.previewImage.setImageURI(imageUri)
        binding.retryButton.setOnClickListener { viewModel.analyze(imageUri) }

        observeState()
        if (savedInstanceState == null) {
            viewModel.analyze(imageUri)
        }
    }

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    when (state) {
                        AnalysisUiState.Idle -> Unit
                        AnalysisUiState.Loading -> showLoading()
                        is AnalysisUiState.Success -> openResult(state.historyId)
                        is AnalysisUiState.Error -> showError(state.message)
                    }
                }
            }
        }
    }

    private fun showLoading() = with(binding) {
        statusText.text = "이미지 분석 중"
        progressIndicator.visibility = View.VISIBLE
        retryButton.visibility = View.GONE
    }

    private fun showError(message: String) = with(binding) {
        statusText.text = message
        progressIndicator.visibility = View.GONE
        retryButton.visibility = View.VISIBLE
    }

    private fun openResult(historyId: Long) {
        startActivity(
            Intent(this, ResultActivity::class.java)
                .putExtra(ResultActivity.EXTRA_HISTORY_ID, historyId),
        )
        finish()
    }

    companion object {
        const val EXTRA_IMAGE_URI = "extra_image_uri"
    }
}
