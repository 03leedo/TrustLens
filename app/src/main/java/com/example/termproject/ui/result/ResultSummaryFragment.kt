package com.example.termproject.ui.result

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import com.example.termproject.databinding.FragmentResultSummaryBinding

class ResultSummaryFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val binding = FragmentResultSummaryBinding.inflate(inflater, container, false)
        val args = requireArguments()
        binding.aiScoreValue.text = args.getString(ARG_AI_SCORE).orEmpty()
        binding.aiStatusValue.text = args.getString(ARG_AI_STATUS).orEmpty()
        binding.signalValue.text = args.getString(ARG_SIGNAL).orEmpty()
        binding.reportText.text = args.getString(ARG_REPORT).orEmpty()
        return binding.root
    }

    companion object {
        private const val ARG_AI_SCORE = "arg_ai_score"
        private const val ARG_AI_STATUS = "arg_ai_status"
        private const val ARG_SIGNAL = "arg_signal"
        private const val ARG_REPORT = "arg_report"

        fun newInstance(
            aiScore: String,
            aiStatus: String,
            signal: String,
            report: String,
        ): ResultSummaryFragment =
            ResultSummaryFragment().apply {
                arguments = bundleOf(
                    ARG_AI_SCORE to aiScore,
                    ARG_AI_STATUS to aiStatus,
                    ARG_SIGNAL to signal,
                    ARG_REPORT to report,
                )
            }
    }
}
