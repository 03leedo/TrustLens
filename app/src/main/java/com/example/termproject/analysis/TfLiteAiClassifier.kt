package com.example.termproject.analysis

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import com.example.termproject.data.model.AiPrediction
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

class TfLiteAiClassifier(private val context: Context) {
    fun classify(imageUri: Uri): AiPrediction {
        if (!hasModel()) {
            return AiPrediction(
                fakeScore = null,
                status = "assets/model.tflite 필요",
            )
        }

        return runCatching {
            val bitmap = decodeBitmap(imageUri)
                ?: return AiPrediction(fakeScore = null, status = "이미지 디코딩 실패")
            Interpreter(loadModelFile()).use { interpreter ->
                val input = bitmapToInputBuffer(bitmap)
                val output = Array(1) { FloatArray(1) }
                interpreter.run(input, output)
                AiPrediction(
                    fakeScore = output[0][0].coerceIn(0f, 1f),
                    status = "TFLite 분석 완료",
                )
            }
        }.getOrElse {
            AiPrediction(
                fakeScore = null,
                status = "TFLite 분석 실패: ${it.localizedMessage ?: "알 수 없음"}",
            )
        }
    }

    private fun hasModel(): Boolean =
        runCatching { context.assets.list("")?.contains(MODEL_FILE) == true }.getOrDefault(false)

    private fun loadModelFile(): ByteBuffer {
        context.assets.openFd(MODEL_FILE).use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).channel.use { channel ->
                return channel.map(
                    FileChannel.MapMode.READ_ONLY,
                    descriptor.startOffset,
                    descriptor.declaredLength,
                )
            }
        }
    }

    private fun decodeBitmap(imageUri: Uri): Bitmap? =
        context.contentResolver.openInputStream(imageUri)?.use(BitmapFactory::decodeStream)

    private fun bitmapToInputBuffer(bitmap: Bitmap): ByteBuffer {
        val scaled = Bitmap.createScaledBitmap(bitmap, IMAGE_SIZE, IMAGE_SIZE, true)
        val input = ByteBuffer
            .allocateDirect(IMAGE_SIZE * IMAGE_SIZE * CHANNELS * FLOAT_BYTES)
            .order(ByteOrder.nativeOrder())
        val pixels = IntArray(IMAGE_SIZE * IMAGE_SIZE)
        scaled.getPixels(pixels, 0, IMAGE_SIZE, 0, 0, IMAGE_SIZE, IMAGE_SIZE)

        pixels.forEach { pixel ->
            input.putFloat(Color.red(pixel) / 127.5f - 1f)
            input.putFloat(Color.green(pixel) / 127.5f - 1f)
            input.putFloat(Color.blue(pixel) / 127.5f - 1f)
        }
        input.rewind()
        return input
    }

    private companion object {
        const val MODEL_FILE = "model.tflite"
        const val IMAGE_SIZE = 224
        const val CHANNELS = 3
        const val FLOAT_BYTES = 4
    }
}
