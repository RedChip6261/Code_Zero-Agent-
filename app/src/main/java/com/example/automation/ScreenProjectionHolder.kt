package com.example.automation

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages live MediaProjection session with Android 14+ callback requirements.
 * Never records or retains frames beyond the latest snapshot buffer.
 */
object ScreenProjectionHolder {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureWidth: Int = 720
    private var captureHeight: Int = 1600

    private val _isActive = MutableStateFlow(false)
    val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

    @SuppressLint("WrongConstant")
    fun startProjection(
        context: Context,
        resultCode: Int,
        data: Intent,
        targetWidth: Int = 720
    ): Boolean {
        stop()
        return runCatching {
            val manager = context.getSystemService(MediaProjectionManager::class.java) ?: return false
            val projection = manager.getMediaProjection(resultCode, data) ?: return false

            val displayManager = context.getSystemService(DisplayManager::class.java)
            val metrics = context.resources.displayMetrics
            val dpi = metrics.densityDpi
            val screenW = metrics.widthPixels.coerceAtLeast(1)
            val screenH = metrics.heightPixels.coerceAtLeast(1)
            val scale = targetWidth.toFloat() / screenW.toFloat()
            captureWidth = targetWidth.coerceAtLeast(360)
            captureHeight = (screenH * scale).toInt().coerceAtLeast(640)

            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stop()
                }
            }, Handler(Looper.getMainLooper()))

            val reader = ImageReader.newInstance(captureWidth, captureHeight, PixelFormat.RGBA_8888, 2)
            val display = projection.createVirtualDisplay(
                "CodeZeroScreenShare",
                captureWidth,
                captureHeight,
                dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                Handler(Looper.getMainLooper())
            )
            mediaProjection = projection
            imageReader = reader
            virtualDisplay = display
            _isActive.value = displayManager != null
            true
        }.getOrDefault(false)
    }

    fun captureLatestBitmap(): Bitmap? {
        val reader = imageReader ?: return null
        val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return null
        return try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * image.width
            val paddedBitmap = Bitmap.createBitmap(
                image.width + rowPadding / pixelStride,
                image.height,
                Bitmap.Config.ARGB_8888
            )
            paddedBitmap.copyPixelsFromBuffer(buffer)
            val cropped = Bitmap.createBitmap(paddedBitmap, 0, 0, image.width, image.height)
            if (cropped !== paddedBitmap) paddedBitmap.recycle()
            cropped
        } catch (_: Exception) {
            null
        } finally {
            image.close()
        }
    }

    fun stop() {
        _isActive.value = false
        runCatching { virtualDisplay?.release() }
        runCatching { imageReader?.close() }
        runCatching { mediaProjection?.stop() }
        virtualDisplay = null
        imageReader = null
        mediaProjection = null
    }
}
