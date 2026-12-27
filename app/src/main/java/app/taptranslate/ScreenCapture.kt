package app.taptranslate

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics

/**
 * Takes single pictures of the screen, for as long as the user's permission lasts.
 *
 * Android allows one virtual display per permission, so it's kept. It has no surface between
 * pictures, which means that Android draws nothing for it and it costs no battery.
 */
class ScreenCapture(
    private val projection: MediaProjection,
    metrics: DisplayMetrics,
    private val onEnded: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var reader: ImageReader? = null
    private var width = metrics.widthPixels
    private var height = metrics.heightPixels
    private val display: VirtualDisplay

    init {
        // Android 14 and later require this before the display is created.
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                closeReader()
                display.release()
                onEnded()
            }
        }, main)
        display = projection.createVirtualDisplay(
            "Tap Translate", width, height, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, null, null, main
        ) ?: throw IllegalStateException("No virtual display")
    }

    fun stop() = projection.stop()

    /** Calls [onDone] on the main thread, with null if no picture came. */
    fun take(metrics: DisplayMetrics, onDone: (Bitmap?) -> Unit) {
        closeReader()
        if (metrics.widthPixels != width || metrics.heightPixels != height) {
            width = metrics.widthPixels
            height = metrics.heightPixels
            display.resize(width, height, metrics.densityDpi)
        }
        var finished = false
        fun finish(bitmap: Bitmap?) {
            if (finished) return
            finished = true
            closeReader()
            onDone(bitmap)
        }
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        this.reader = reader
        reader.setOnImageAvailableListener({
            if (!finished) finish(it.acquireLatestImage()?.use(::toBitmap))
        }, main)
        display.surface = reader.surface
        main.postDelayed({ finish(null) }, TIMEOUT_MS)
    }

    private fun closeReader() {
        val old = reader ?: return
        reader = null
        display.surface = null
        old.close()
    }

    private fun toBitmap(image: Image): Bitmap {
        val plane = image.planes[0]
        val rowPixels = plane.rowStride / plane.pixelStride
        val padded = Bitmap.createBitmap(rowPixels, image.height, Bitmap.Config.ARGB_8888)
        padded.copyPixelsFromBuffer(plane.buffer)
        if (rowPixels == image.width) return padded
        return Bitmap.createBitmap(padded, 0, 0, image.width, image.height).also { padded.recycle() }
    }

    private companion object {
        const val TIMEOUT_MS = 4000L
    }
}
