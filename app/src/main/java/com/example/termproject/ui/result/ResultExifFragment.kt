package com.example.termproject.ui.result

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import com.example.termproject.databinding.FragmentResultExifBinding

class ResultExifFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val binding = FragmentResultExifBinding.inflate(inflater, container, false)
        val args = requireArguments()
        binding.exifValue.text = args.getString(ARG_EXIF).orEmpty()
        binding.deviceValue.text = args.getString(ARG_DEVICE).orEmpty()
        binding.capturedAtValue.text = args.getString(ARG_CAPTURED_AT).orEmpty()
        binding.gpsValue.text = args.getString(ARG_GPS).orEmpty()
        return binding.root
    }

    companion object {
        private const val ARG_EXIF = "arg_exif"
        private const val ARG_DEVICE = "arg_device"
        private const val ARG_CAPTURED_AT = "arg_captured_at"
        private const val ARG_GPS = "arg_gps"

        fun newInstance(
            exif: String,
            device: String,
            capturedAt: String,
            gps: String,
        ): ResultExifFragment =
            ResultExifFragment().apply {
                arguments = bundleOf(
                    ARG_EXIF to exif,
                    ARG_DEVICE to device,
                    ARG_CAPTURED_AT to capturedAt,
                    ARG_GPS to gps,
                )
            }
    }
}
