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
        binding.aiScoreValue.text = args.getString(ARG_AI).orEmpty()
        binding.webValue.text = args.getString(ARG_WEB).orEmpty()
        binding.elaValue.text = args.getString(ARG_ELA).orEmpty()
        binding.imageConditionValue.text = args.getString(ARG_IMAGE_CONDITION).orEmpty()
        binding.reportText.text = args.getString(ARG_REPORT).orEmpty()
        return binding.root
    }

    companion object {
        private const val ARG_AI = "arg_ai"
        private const val ARG_WEB = "arg_web"
        private const val ARG_ELA = "arg_ela"
        private const val ARG_IMAGE_CONDITION = "arg_image_condition"
        private const val ARG_REPORT = "arg_report"

        fun newInstance(
            ai: String,
            web: String,
            ela: String,
            imageCondition: String,
            report: String,
        ) = ResultSummaryFragment().apply {
            arguments = bundleOf(
                ARG_AI to ai,
                ARG_WEB to web,
                ARG_ELA to ela,
                ARG_IMAGE_CONDITION to imageCondition,
                ARG_REPORT to report,
            )
        }
    }
}
