package com.example.termproject

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.termproject.data.repository.AnalysisRepository
import com.example.termproject.databinding.ActivityHistoryBinding
import com.example.termproject.ui.history.HistoryAdapter
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class HistoryActivity : AppCompatActivity() {
    private lateinit var binding: ActivityHistoryBinding
    private lateinit var historyAdapter: HistoryAdapter

    private val repository by lazy {
        AnalysisRepository.getInstance(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.main.applySystemBarInsets()
        setupHistory()
        setupActions()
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
            layoutManager = LinearLayoutManager(this@HistoryActivity)
        }
    }

    private fun setupActions() {
        binding.backButton.setOnClickListener { finish() }
        binding.clearHistoryButton.setOnClickListener { confirmClearHistory() }
    }

    private fun observeHistory() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                repository.observeAllHistory().collect { histories ->
                    historyAdapter.submitList(histories)
                    binding.historyCountText.text = "총 ${histories.size}건"
                    binding.emptyHistoryText.visibility = if (histories.isEmpty()) View.VISIBLE else View.GONE
                    binding.clearHistoryButton.isEnabled = histories.isNotEmpty()
                }
            }
        }
    }

    private fun confirmDeleteHistory(historyId: Long) {
        MaterialAlertDialogBuilder(this)
            .setTitle("분석 기록 삭제")
            .setMessage("선택한 분석 기록을 삭제할까요?")
            .setNegativeButton("취소", null)
            .setPositiveButton("삭제") { _, _ ->
                lifecycleScope.launch { repository.deleteHistory(historyId) }
            }
            .show()
    }

    private fun confirmClearHistory() {
        MaterialAlertDialogBuilder(this)
            .setTitle("기록 전체 삭제")
            .setMessage("저장된 분석 기록을 모두 삭제할까요?")
            .setNegativeButton("취소", null)
            .setPositiveButton("전체 삭제") { _, _ ->
                lifecycleScope.launch { repository.clearHistory() }
            }
            .show()
    }
}
