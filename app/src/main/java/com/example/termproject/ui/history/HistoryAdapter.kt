package com.example.termproject.ui.history

import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.termproject.data.local.AnalysisHistoryEntity
import com.example.termproject.databinding.ItemAnalysisHistoryBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class HistoryAdapter(
    private val onClick: (AnalysisHistoryEntity) -> Unit,
    private val onDelete: (AnalysisHistoryEntity) -> Unit,
) : ListAdapter<AnalysisHistoryEntity, HistoryAdapter.HistoryViewHolder>(DiffCallback) {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HistoryViewHolder {
        val binding = ItemAnalysisHistoryBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false,
        )
        return HistoryViewHolder(binding, onClick, onDelete)
    }

    override fun onBindViewHolder(holder: HistoryViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class HistoryViewHolder(
        private val binding: ItemAnalysisHistoryBinding,
        private val onClick: (AnalysisHistoryEntity) -> Unit,
        private val onDelete: (AnalysisHistoryEntity) -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: AnalysisHistoryEntity) = with(binding) {
            thumbnailImage.setImageURI(Uri.parse(item.imageUri))
            createdAtText.text = DATE_FORMAT.format(Date(item.createdAt))
            scoreText.text = "AI 생성 ${item.aiScore?.let { "${(it * 100).roundToInt()}%" } ?: "--"}"
            signalText.text = listOf(
                "동일 이미지 ${item.webResultCount ?: 0}건",
                "화질 ${item.conditionStatus}",
                "ELA ${item.elaStatus}",
                "EXIF ${if (item.exifExists) "있음" else "없음"}",
            ).joinToString(" · ")
            reportText.text = item.finalReport.lineSequence().firstOrNull().orEmpty()
            root.setOnClickListener { onClick(item) }
            deleteButton.setOnClickListener { onDelete(item) }
        }

    }

    private object DiffCallback : DiffUtil.ItemCallback<AnalysisHistoryEntity>() {
        override fun areItemsTheSame(
            oldItem: AnalysisHistoryEntity,
            newItem: AnalysisHistoryEntity,
        ): Boolean = oldItem.id == newItem.id

        override fun areContentsTheSame(
            oldItem: AnalysisHistoryEntity,
            newItem: AnalysisHistoryEntity,
        ): Boolean = oldItem == newItem
    }

    private companion object {
        val DATE_FORMAT = SimpleDateFormat("MM.dd HH:mm", Locale.KOREA)
    }
}
