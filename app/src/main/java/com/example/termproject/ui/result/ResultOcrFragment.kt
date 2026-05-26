package com.example.termproject.ui.result

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import com.example.termproject.databinding.FragmentResultOcrBinding

class ResultOcrFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val binding = FragmentResultOcrBinding.inflate(inflater, container, false)
        binding.ocrTextValue.text = requireArguments().getString(ARG_TEXT).orEmpty()
        return binding.root
    }

    companion object {
        private const val ARG_TEXT = "arg_text"

        fun newInstance(text: String): ResultOcrFragment =
            ResultOcrFragment().apply {
                arguments = bundleOf(ARG_TEXT to text)
            }
    }
}
