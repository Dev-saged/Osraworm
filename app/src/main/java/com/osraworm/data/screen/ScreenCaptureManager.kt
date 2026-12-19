package com.osraworm.data.screen

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.util.DisplayMetrics
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * Captures the screen through the MediaProjection API.
 *
 * The user grants consent once per session from the UI (the system consent
 * dialog cannot be bypassed, by design). Frames are pulled on demand, not
 * streamed: a continuous capture at 60fps would drain a 4GB phone's battery
 * and RAM for no benefit, since the LLM only needs context when a command
 * arrives.
 *
 * Frames are downscaled to [maxDimension] before use so a bitmap stays
 * under ~1MB even on 1440p screens.
 */
class ScreenCaptureManager(private val context: Context) {

    companion object {
        /** Result code + data from the consent dialog, stashed for the service. */
        @Volatile var projectionData: Intent? = null
        @Volatile var projectionResultCode: Int = 0
        private const val MAX_DIMENSION = 896
    }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    /** True once the user approved the system screen-capture dialog this session. */
    val hasConsent: Boolean get() = projectionData != null

    /** Starts the virtual display. Must be called after consent was granted. */
    @SuppressLint("WrongConstant")
    fun start(): Result<Unit> = runCatching {
        val data = projectionData ?: error("No projection consent yet")
        val manager = context.getSystemService(MediaProjectionManager::class.java)
        val metrics: DisplayMetrics = context.resources.displayMetrics

        projection = manager.getMediaProjection(projectionResultCode, data).also { mp ->
            mp.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stop() }
            }, null)
        }

        imageReader = ImageReader.newInstance(metrics.widthPixels, metrics.heightPixels, PixelFormat.RGBA_8888, 2)
        virtualDisplay = projection?.createVirtualDisplay(
            "OsraWormScreen",
            metrics.widthPixels, metrics.heightPixels, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface, null, null,
        )
        Log.i("ScreenCapture", "virtual display started ${metrics.widthPixels}x${metrics.heightPixels}")
    }

    /**
     * Grabs the current frame as a downscaled bitmap, or null if nothing is
     * available yet. The image is closed immediately to avoid leaking the
     * projection's small frame buffer.
     */
    suspend fun captureBitmap(): Bitmap? = withContext(Dispatchers.Default) {
        val reader = imageReader ?: return@withContext null
        val image: Image = reader.acquireLatestImage() ?: return@withContext null
        try {
            val plane = image.planes[0]
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val width = image.width
            val height = image.height

            // Row stride can exceed width * pixelStride (padding), so copy row by row.
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val rowBuffer = java.nio.ByteBuffer.allocate(rowStride)
            val pixels = IntArray(width)
            for (y in 0 until height) {
                plane.buffer.position(y * rowStride)
                rowBuffer.clear()
                plane.buffer.get(rowBuffer.array(), 0, width * pixelStride)
                rowBuffer.rewind()
                for (x in 0 until width) {
                    val b = rowBuffer.get().toInt() and 0xFF
                    val g = rowBuffer.get().toInt() and 0xFF
                    val r = rowBuffer.get().toInt() and 0xFF
                    rowBuffer.position(rowBuffer.position() + (pixelStride - 3))
                    pixels[x] = 0xFF shl 24 or (r shl 16) or (g shl 8) or b
                }
                bitmap.setPixels(pixels, 0, width, 0, y, width, 1)
            }
            return@withContext downscale(bitmap)
        } finally {
            image.close()
        }
    }

    /** Returns [bitmap] scaled so its longest edge is at most MAX_DIMENSION. */
    private fun downscale(bitmap: Bitmap): Bitmap {
        val max = maxOf(bitmap.width, bitmap.height)
        if (max <= MAX_DIMENSION) return bitmap
        val scale = MAX_DIMENSION.toFloat() / max
        val scaled = Bitmap.createScaledBitmap(
            bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true,
        )
        bitmap.recycle()
        return scaled
    }

    fun stop() {
        runCatching {
            virtualDisplay?.release(); virtualDisplay = null
            imageReader?.close(); imageReader = null
            projection?.stop(); projection = null
        }
        Log.i("ScreenCapture", "stopped")
    }
}
