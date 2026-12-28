package com.example.automation

import android.graphics.Bitmap
import android.util.Base64
import com.example.core.UiElement
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import kotlin.math.abs

data class ProcessedFrame(
    val jpegBase64: String,
    val bytesCount: Int,
    val width: Int,
    val height: Int,
    val changedRegionRatio: Float,
    val isDuplicate: Boolean,
    val baselineBytesEstimate: Int
)

/**
 * Code_Zero V6 Screen Efficiency Engine:
 * - SHA-256 screen-state hashing from semantic tree
 * - Sampled grid changed-region detection
 * - Adaptive resolution scaling and JPEG compression
 * - Duplicate screenshot elimination
 */
class ScreenEfficiencyProcessor {

    private var lastGrid: IntArray? = null
    private var lastHash: String = ""

    fun computeStateHash(packageName: String, elements: List<UiElement>, ocrText: String = ""): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val sb = StringBuilder()
        sb.append(packageName).append('|')
        for (el in elements.take(80)) {
            sb.append(el.id).append(':')
                .append(if (el.isPassword) "*" else el.primaryLabel.take(24)).append(':')
                .append(el.bounds.left / 16).append(',').append(el.bounds.top / 16).append(';')
        }
        if (ocrText.isNotBlank()) {
            sb.append('|').append(ocrText.take(200))
        }
        val bytes = digest.digest(sb.toString().toByteArray(Charsets.UTF_8))
        return bytes.take(12).joinToString("") { "%02x".format(it) }
    }

    fun isSameHierarchyHash(newHash: String): Boolean {
        val same = newHash.isNotEmpty() && newHash == lastHash
        lastHash = newHash
        return same
    }

    fun processBitmap(
        bitmap: Bitmap,
        targetWidth: Int,
        jpegQuality: Int,
        adaptiveEnabled: Boolean
    ): ProcessedFrame {
        val origW = bitmap.width.coerceAtLeast(1)
        val origH = bitmap.height.coerceAtLeast(1)
        val baselineEstimate = estimateUnoptimizedPngBytes(origW, origH)

        val grid = sampleGrid(bitmap, GRID_COLS, GRID_ROWS)
        val changedRatio = computeChangedRatio(lastGrid, grid)
        val isDuplicate = lastGrid != null && changedRatio < DUPLICATE_THRESHOLD
        lastGrid = grid

        val finalBitmap = if (adaptiveEnabled && origW > targetWidth) {
            val scale = targetWidth.toFloat() / origW.toFloat()
            val scaledH = (origH * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bitmap, targetWidth, scaledH, true)
        } else {
            bitmap
        }

        val out = ByteArrayOutputStream()
        val quality = if (adaptiveEnabled && changedRatio < 0.15f) {
            (jpegQuality - 12).coerceAtLeast(35)
        } else {
            jpegQuality.coerceIn(30, 90)
        }
        finalBitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        val jpegBytes = out.toByteArray()
        val w = finalBitmap.width
        val h = finalBitmap.height
        if (finalBitmap !== bitmap) {
            finalBitmap.recycle()
        }

        return ProcessedFrame(
            jpegBase64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP),
            bytesCount = jpegBytes.size,
            width = w,
            height = h,
            changedRegionRatio = changedRatio,
            isDuplicate = isDuplicate,
            baselineBytesEstimate = baselineEstimate
        )
    }

    fun reset() {
        lastGrid = null
        lastHash = ""
    }

    private fun sampleGrid(bitmap: Bitmap, cols: Int, rows: Int): IntArray {
        val out = IntArray(cols * rows)
        val w = bitmap.width
        val h = bitmap.height
        for (r in 0 until rows) {
            val y = ((r + 0.5f) * h / rows).toInt().coerceIn(0, h - 1)
            for (c in 0 until cols) {
                val x = ((c + 0.5f) * w / cols).toInt().coerceIn(0, w - 1)
                val px = bitmap.getPixel(x, y)
                val red = (px shr 16) and 0xFF
                val green = (px shr 8) and 0xFF
                val blue = px and 0xFF
                out[r * cols + c] = (red * 3 + green * 6 + blue) / 10
            }
        }
        return out
    }

    companion object {
        private const val GRID_COLS = 16
        private const val GRID_ROWS = 28
        private const val DUPLICATE_THRESHOLD = 0.015f

        fun computeChangedRatio(previous: IntArray?, current: IntArray): Float {
            if (previous == null || previous.size != current.size || current.isEmpty()) return 1.0f
            var changed = 0
            for (i in current.indices) {
                if (abs(previous[i] - current[i]) > 14) {
                    changed++
                }
            }
            return changed.toFloat() / current.size.toFloat()
        }

        private fun estimateUnoptimizedPngBytes(w: Int, h: Int): Int {
            // Typical uncompressed/PNG mobile frame size proxy for bandwidth comparison
            return (w * h * 0.45f).toInt().coerceAtLeast(180_000)
        }
    }
}
