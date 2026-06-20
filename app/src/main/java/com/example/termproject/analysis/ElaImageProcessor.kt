package com.example.termproject.analysis

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

object ElaImageProcessor {
    const val IMAGE_SIZE = 224
    const val JPEG_QUALITY = 90

    data class ElaComputation(
        val score: Float,
        val globalScore: Float,
        val patchScore: Float,
        val heatmap: Bitmap,
        val overlay: Bitmap,
    )

    fun analyze(original: Bitmap): ElaComputation? {
        val (scaled, recompressed) = createAnalysisPair(original) ?: return null
        val diff = createDiffValues(scaled, recompressed)
        val globalScore = calculateDifference(diff)
        val patchScore = calculateTopPatchDifference(diff, scaled.width, scaled.height)
        val score = (GLOBAL_SCORE_WEIGHT * globalScore + PATCH_SCORE_WEIGHT * patchScore).coerceIn(0f, 1f)
        val heatmap = createHeatmap(diff, scaled.width, scaled.height)
        val overlay = createOverlay(scaled, heatmap)
        return ElaComputation(
            score = score,
            globalScore = globalScore,
            patchScore = patchScore,
            heatmap = heatmap,
            overlay = overlay,
        )
    }

    private fun createAnalysisPair(original: Bitmap): Pair<Bitmap, Bitmap>? {
        if (original.width <= 0 || original.height <= 0) return null

        val longestEdge = max(original.width, original.height)
        val scale = minOf(1f, SCORE_MAX_EDGE.toFloat() / longestEdge)
        val width = (original.width * scale).roundToInt().coerceAtLeast(1)
        val height = (original.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = if (width == original.width && height == original.height) {
            original
        } else {
            Bitmap.createScaledBitmap(original, width, height, true)
        }
        val recompressed = recompress(scaled) ?: return null
        return scaled to recompressed
    }

    fun createScaledPair(original: Bitmap, size: Int = IMAGE_SIZE): Pair<Bitmap, Bitmap>? {
        val scaled = Bitmap.createScaledBitmap(original, size, size, true)
        val recompressed = recompress(scaled) ?: return null
        return scaled to recompressed
    }

    fun createElaBitmap(original: Bitmap, size: Int = IMAGE_SIZE): Bitmap? {
        val (scaled, recompressed) = createScaledPair(original, size) ?: return null
        val ela = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)

        for (y in 0 until size) {
            for (x in 0 until size) {
                val first = scaled.getPixel(x, y)
                val second = recompressed.getPixel(x, y)
                val red = (abs(Color.red(first) - Color.red(second)) * ELA_GAIN).coerceIn(0, 255)
                val green = (abs(Color.green(first) - Color.green(second)) * ELA_GAIN).coerceIn(0, 255)
                val blue = (abs(Color.blue(first) - Color.blue(second)) * ELA_GAIN).coerceIn(0, 255)
                ela.setPixel(x, y, Color.rgb(red, green, blue))
            }
        }

        return ela
    }

    fun calculateDifference(original: Bitmap, recompressed: Bitmap): Float =
        calculateDifference(createDiffValues(original, recompressed))

    private fun createDiffValues(original: Bitmap, recompressed: Bitmap): IntArray {
        val width = minOf(original.width, recompressed.width)
        val height = minOf(original.height, recompressed.height)
        val diff = IntArray(width * height)

        for (y in 0 until height) {
            for (x in 0 until width) {
                val first = original.getPixel(x, y)
                val second = recompressed.getPixel(x, y)
                val red = abs(Color.red(first) - Color.red(second))
                val green = abs(Color.green(first) - Color.green(second))
                val blue = abs(Color.blue(first) - Color.blue(second))
                diff[y * width + x] = maxOf(red, green, blue)
            }
        }

        return diff
    }

    private fun calculateDifference(diff: IntArray): Float {
        if (diff.isEmpty()) return 0f
        val averageDiff = diff.average().toFloat()
        return (averageDiff / MAX_EXPECTED_DIFF).coerceIn(0f, 1f)
    }

    private fun calculateTopPatchDifference(diff: IntArray, width: Int, height: Int): Float {
        if (diff.isEmpty()) return 0f
        val patchScores = mutableListOf<Float>()

        for (gridY in 0 until PATCH_GRID) {
            for (gridX in 0 until PATCH_GRID) {
                var total = 0L
                var count = 0
                val startX = gridX * width / PATCH_GRID
                val startY = gridY * height / PATCH_GRID
                val endX = (gridX + 1) * width / PATCH_GRID
                val endY = (gridY + 1) * height / PATCH_GRID

                for (y in startY until endY) {
                    for (x in startX until endX) {
                        total += diff[y * width + x].toLong()
                        count += 1
                    }
                }
                patchScores += ((total.toFloat() / count.coerceAtLeast(1)) / MAX_EXPECTED_DIFF).coerceIn(0f, 1f)
            }
        }
        return patchScores.sortedDescending().take(TOP_PATCH_COUNT).average().toFloat().coerceIn(0f, 1f)
    }

    private fun createHeatmap(diff: IntArray, width: Int, height: Int): Bitmap {
        val heatmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val value = (diff[y * width + x] * ELA_GAIN).coerceIn(0, 255)
                heatmap.setPixel(x, y, heatmapColor(value))
            }
        }
        return heatmap
    }

    private fun createOverlay(base: Bitmap, heatmap: Bitmap): Bitmap {
        val overlay = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
        for (y in 0 until base.height) {
            for (x in 0 until base.width) {
                val basePixel = base.getPixel(x, y)
                val heatPixel = heatmap.getPixel(x, y)
                val strength = Color.red(heatPixel).coerceAtLeast(Color.green(heatPixel)).coerceAtLeast(Color.blue(heatPixel)) / 255f
                val alpha = (MAX_OVERLAY_ALPHA * strength).coerceIn(0f, MAX_OVERLAY_ALPHA)
                overlay.setPixel(
                    x,
                    y,
                    Color.rgb(
                        blend(Color.red(basePixel), Color.red(heatPixel), alpha),
                        blend(Color.green(basePixel), Color.green(heatPixel), alpha),
                        blend(Color.blue(basePixel), Color.blue(heatPixel), alpha),
                    ),
                )
            }
        }
        return overlay
    }

    private fun heatmapColor(value: Int): Int {
        val ratio = value / 255f
        if (ratio < HEATMAP_FLOOR) return Color.BLACK

        val adjusted = ((ratio - HEATMAP_FLOOR) / (1f - HEATMAP_FLOOR)).coerceIn(0f, 1f)
        val red = when {
            adjusted < 0.50f -> (adjusted / 0.50f * 255).roundToInt()
            else -> 255
        }
        val green = when {
            adjusted < 0.50f -> (adjusted / 0.50f * 190).roundToInt()
            else -> ((1f - adjusted) / 0.50f * 220).roundToInt().coerceIn(0, 220)
        }
        val blue = when {
            adjusted < 0.50f -> ((1f - adjusted / 0.50f) * 120).roundToInt()
            else -> 0
        }
        return Color.rgb(red, green, blue)
    }

    private fun blend(base: Int, heat: Int, alpha: Float): Int =
        (base * (1f - alpha) + heat * alpha).roundToInt().coerceIn(0, 255)

    private fun recompress(bitmap: Bitmap): Bitmap? {
        val output = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
        val bytes = output.toByteArray()
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    private const val SCORE_MAX_EDGE = 1280
    private const val MAX_EXPECTED_DIFF = 32f
    private const val ELA_GAIN = 12
    private const val PATCH_GRID = 4
    private const val TOP_PATCH_COUNT = 3
    private const val GLOBAL_SCORE_WEIGHT = 0.75f
    private const val PATCH_SCORE_WEIGHT = 0.25f
    private const val MAX_OVERLAY_ALPHA = 0.65f
    private const val HEATMAP_FLOOR = 0.08f
}
