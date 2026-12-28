package com.example.automation

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Local on-device OCR using bundled ML Kit Latin Text Recognition.
 * Runs fully offline before invoking cloud Gemini Vision to minimize token usage.
 * Note: Telugu script inside rendered images is read via Accessibility node text natively;
 * ML Kit Latin OCR supplements canvas/custom-drawn English labels and buttons.
 */
class LocalOcrEngine {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognizeText(bitmap: Bitmap): String = suspendCancellableCoroutine { cont ->
        runCatching {
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    val lines = result.textBlocks
                        .flatMap { it.lines }
                        .map { it.text.trim() }
                        .filter { it.isNotBlank() }
                        .take(60)
                    if (cont.isActive) cont.resume(lines.joinToString(" | "))
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume("")
                }
        }.onFailure {
            if (cont.isActive) cont.resume("")
        }
    }

    fun close() {
        runCatching { recognizer.close() }
    }
}
