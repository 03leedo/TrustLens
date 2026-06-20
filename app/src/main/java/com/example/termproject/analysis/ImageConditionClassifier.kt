package com.example.termproject.analysis

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.example.termproject.data.model.ImageConditionSummary
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

class ImageConditionClassifier(private val context: Context) {
    fun analyze(imageUri: Uri): ImageConditionSummary {
        if (!assetExists(MODEL_ASSET) || !assetExists(CONFIG_ASSET)) {
            return ImageConditionSummary(
                labels = emptyList(),
                status = "화질 상태 모델 필요",
                detail = "multi-label 화질 상태 모델 또는 설정 파일이 없습니다.",
            )
        }

        return runCatching {
            val config = loadConfig()
            val original = decodeOrientedBitmap(imageUri)
                ?: return ImageConditionSummary(emptyList(), "화질 상태 분석 실패", "이미지를 읽을 수 없습니다.")
            val prepared = prepareInput(original, config.inputWidth)
            val probabilities = Array(1) { FloatArray(config.labels.size) }
            Interpreter(loadModel(), Interpreter.Options().setNumThreads(4)).use { interpreter ->
                val inputShape = interpreter.getInputTensor(0).shape()
                require(inputShape.size == 4 && inputShape[1] == config.inputHeight && inputShape[2] == config.inputWidth) {
                    "모델 입력 크기와 설정이 다릅니다: ${inputShape.contentToString()}"
                }
                interpreter.run(prepared, probabilities)
            }

            val scores = config.labels.mapIndexed { index, label ->
                label to probabilities[0][index].coerceIn(0f, 1f)
            }.toMap()
            val degradationLabels = config.labels
                .filter { it != NORMAL_LABEL }
                .filter { label -> scores.getValue(label) >= config.thresholds.getValue(label) }
                .sortedByDescending(scores::getValue)
            val detected = when {
                degradationLabels.isNotEmpty() -> degradationLabels
                scores.getValue(NORMAL_LABEL) >= config.thresholds.getValue(NORMAL_LABEL) -> listOf(NORMAL_LABEL)
                else -> emptyList()
            }
            val status = when {
                degradationLabels.isNotEmpty() -> "화질 제한 감지: ${degradationLabels.joinToString { it.displayName() }}"
                detected == listOf(NORMAL_LABEL) -> "뚜렷한 화질 제한 없음"
                else -> "화질 상태 불확실"
            }
            val detail = config.labels.joinToString(" · ") { label ->
                "${label.displayName()} ${(scores.getValue(label) * 100).roundToInt()}%"
            } + ". 이 결과는 최종 파일에 보이는 화질 상태이며 촬영 당시 조도를 직접 측정하지 않습니다."
            ImageConditionSummary(
                labels = detected,
                status = status,
                detail = detail,
            )
        }.getOrElse {
            ImageConditionSummary(
                labels = emptyList(),
                status = "화질 상태 분석 실패",
                detail = it.localizedMessage ?: "알 수 없는 오류",
            )
        }
    }

    private fun decodeOrientedBitmap(imageUri: Uri): Bitmap? {
        val bitmap = context.contentResolver.openInputStream(imageUri)?.use(BitmapFactory::decodeStream) ?: return null
        val orientation = context.contentResolver.openInputStream(imageUri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
        val matrix = Matrix().apply {
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    postRotate(90f)
                    postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    postRotate(270f)
                    postScale(-1f, 1f)
                }
            }
        }
        return if (matrix.isIdentity) bitmap else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun prepareInput(original: Bitmap, size: Int): ByteBuffer {
        val side = minOf(original.width, original.height)
        val left = (original.width - side) / 2
        val top = (original.height - side) / 2
        val cropped = Bitmap.createBitmap(original, left, top, side, side)
        val scaled = Bitmap.createScaledBitmap(cropped, size, size, true)
        val pixels = IntArray(size * size)
        scaled.getPixels(pixels, 0, size, 0, 0, size, size)
        return ByteBuffer.allocateDirect(size * size * CHANNELS * FLOAT_BYTES)
            .order(ByteOrder.nativeOrder())
            .apply {
                pixels.forEach { pixel ->
                    putFloat(Color.red(pixel) / 127.5f - 1f)
                    putFloat(Color.green(pixel) / 127.5f - 1f)
                    putFloat(Color.blue(pixel) / 127.5f - 1f)
                }
                rewind()
            }
    }

    private fun loadConfig(): ModelConfig =
        context.assets.open(CONFIG_ASSET).bufferedReader().use { reader ->
            Gson().fromJson(reader, ModelConfig::class.java).also { config ->
                require(config.labels.isNotEmpty()) { "화질 상태 라벨이 비어 있습니다." }
                require(config.labels.contains(NORMAL_LABEL)) { "normal 라벨이 없습니다." }
                require(config.labels.all(config.thresholds::containsKey)) { "일부 라벨 임계값이 없습니다." }
            }
        }

    private fun loadModel(): ByteBuffer {
        val bytes = context.assets.open(MODEL_ASSET).use { it.readBytes() }
        return ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).apply {
            put(bytes)
            rewind()
        }
    }

    private fun assetExists(name: String): Boolean =
        runCatching { context.assets.open(name).use { } }.isSuccess

    private fun String.displayName(): String =
        when (this) {
            "normal" -> "정상"
            "blurred" -> "흔들림/흐림"
            "noisy" -> "노이즈"
            "low_light" -> "저조도"
            "overcompressed" -> "과도한 압축"
            "low_contrast" -> "저대비"
            else -> this
        }

    private data class ModelConfig(
        val labels: List<String> = emptyList(),
        val thresholds: Map<String, Float> = emptyMap(),
        @SerializedName("input_width")
        val inputWidth: Int = 224,
        @SerializedName("input_height")
        val inputHeight: Int = 224,
    )

    private companion object {
        const val MODEL_ASSET = "image_condition_multilabel.tflite"
        const val CONFIG_ASSET = "image_condition_multilabel_config.json"
        const val NORMAL_LABEL = "normal"
        const val CHANNELS = 3
        const val FLOAT_BYTES = 4
    }
}
