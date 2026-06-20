package com.example.termproject.ui.result

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import com.example.termproject.databinding.FragmentResultForensicsBinding

class ResultForensicsFragment : Fragment() {
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val binding = FragmentResultForensicsBinding.inflate(inflater, container, false)
        val args = requireArguments()
        binding.elaValue.text = args.getString(ARG_ELA).orEmpty()
        binding.elaDetailValue.text = args.getString(ARG_ELA_DETAIL).orEmpty()
        binding.imageConditionValue.text = args.getString(ARG_IMAGE_CONDITION).orEmpty()
        binding.exifValue.text = args.getString(ARG_EXIF).orEmpty()
        bindImage(args.getString(ARG_ELA_HEATMAP).orEmpty(), binding.elaHeatmapTitle, binding.elaHeatmapImage)
        bindImage(args.getString(ARG_ELA_OVERLAY).orEmpty(), binding.elaOverlayTitle, binding.elaOverlayImage)
        return binding.root
    }

    private fun bindImage(imageUri: String, title: View, image: android.widget.ImageView) {
        val visible = imageUri.isNotBlank()
        title.visibility = if (visible) View.VISIBLE else View.GONE
        image.visibility = if (visible) View.VISIBLE else View.GONE
        if (visible) image.setImageURI(Uri.parse(imageUri))
    }

    companion object {
        private const val ARG_ELA = "arg_ela"
        private const val ARG_ELA_DETAIL = "arg_ela_detail"
        private const val ARG_ELA_HEATMAP = "arg_ela_heatmap"
        private const val ARG_ELA_OVERLAY = "arg_ela_overlay"
        private const val ARG_IMAGE_CONDITION = "arg_image_condition"
        private const val ARG_EXIF = "arg_exif"

        fun newInstance(
            ela: String,
            elaDetail: String,
            elaHeatmap: String,
            elaOverlay: String,
            imageCondition: String,
            exif: String,
        ) = ResultForensicsFragment().apply {
            arguments = bundleOf(
                ARG_ELA to ela,
                ARG_ELA_DETAIL to elaDetail,
                ARG_ELA_HEATMAP to elaHeatmap,
                ARG_ELA_OVERLAY to elaOverlay,
                ARG_IMAGE_CONDITION to imageCondition,
                ARG_EXIF to exif,
            )
        }
    }
}
