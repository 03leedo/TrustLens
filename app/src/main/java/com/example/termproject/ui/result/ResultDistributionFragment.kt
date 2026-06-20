package com.example.termproject.ui.result

import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import com.example.termproject.R
import com.example.termproject.data.model.ExactMatchResult
import com.example.termproject.databinding.FragmentResultDistributionBinding
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class ResultDistributionFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val binding = FragmentResultDistributionBinding.inflate(inflater, container, false)
        val args = requireArguments()
        val matches = args.getString(ARG_MATCHES).orEmpty().toMatches()
        binding.webValue.text = if (matches.isEmpty()) "동일 이미지 없음" else "동일 이미지 ${matches.size}건"
        binding.remoteStatusValue.text = args.getString(ARG_REMOTE_STATUS).orEmpty()
        binding.emptyValue.visibility = if (matches.isEmpty()) View.VISIBLE else View.GONE
        matches.forEach { addMatch(binding.matchesContainer, it) }
        return binding.root
    }

    private fun addMatch(container: LinearLayout, match: ExactMatchResult) {
        val context = container.context
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14.dp, 13.dp, 14.dp, 13.dp)
            background = ContextCompat.getDrawable(context, R.drawable.bg_metric_row)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(match.link))) }
            }
        }
        card.addView(TextView(context).apply {
            text = match.source
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            textSize = 13f
        })
        card.addView(TextView(context).apply {
            text = match.title
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 4.dp, 0, 0)
        })
        card.addView(TextView(context).apply {
            text = listOf(match.date, Uri.parse(match.link).host.orEmpty())
                .filter(String::isNotBlank).joinToString(" · ")
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            textSize = 12f
            setPadding(0, 6.dp, 0, 0)
        })
        container.addView(
            card,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = 8.dp },
        )
    }

    private fun String.toMatches(): List<ExactMatchResult> = runCatching {
        val type = object : TypeToken<List<ExactMatchResult>>() {}.type
        Gson().fromJson<List<ExactMatchResult>>(this, type).orEmpty()
    }.getOrDefault(emptyList())

    private val Int.dp: Int
        get() = (this * resources.displayMetrics.density).toInt()

    companion object {
        private const val ARG_MATCHES = "arg_matches"
        private const val ARG_REMOTE_STATUS = "arg_remote_status"

        fun newInstance(matchesJson: String, remoteStatus: String) =
            ResultDistributionFragment().apply {
                arguments = bundleOf(
                    ARG_MATCHES to matchesJson,
                    ARG_REMOTE_STATUS to remoteStatus,
                )
            }
    }
}
