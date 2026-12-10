package com.paramsen.noise.sample.view

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.util.AttributeSet
import android.util.Log
import android.util.SparseIntArray
import androidx.core.graphics.createBitmap
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import java.util.*
import kotlin.math.hypot
import kotlin.system.measureTimeMillis

private const val TAG: String = "FFTSpectogramView"

/**
 * @author Pär Amsen 06/2017
 */
class FFTSpectogramView(context: Context, attrs: AttributeSet?) : SimpleSurface(context, attrs), FFTView {

    private val sec: Int = 10
    private val hz: Int = 44100 / 4096
    private val fps: Int = 80
    private val history: Int = hz * sec
    private var resolution: Int = 512
    private val minResolution: Int = 64
    private val ffts: ArrayDeque<FloatArray> = ArrayDeque<FloatArray>()

    private val paintSpectogram: Paint = Paint()
    private val paintText: Paint = textPaint()
    private val paintMsg: Paint = errTextPaint()
    private val bg: Int = Color.rgb(20, 20, 25)

    private val hotThresholds: SparseIntArray = SparseIntArray().apply {
        put(512, 15000)
        put(256, 15000)
        put(128, 30000)
        put(64, 45000)
    }

    private val drawTimes: ArrayDeque<Long> = ArrayDeque<Long>()

    /**
     * Offscreen heatmap: one pixel per spectogram cell. Rebuilt when [resolution] changes and
     * blitted (nearest-neighbor) to the full view each frame, replacing tens of thousands of
     * per-cell drawRect calls.
     */
    private val bitmapPaint: Paint = Paint().apply {
        isAntiAlias = false
        isFilterBitmap = false
        isDither = false
    }
    private var spectrumBitmap: Bitmap? = null
    private var spectrumPixels: IntArray? = null
    private var spectrumResolution: Int = -1

    /** Precomputed vertical color ramp for the indicator, rebuilt only when the height changes. */
    private var indicatorBitmap: Bitmap? = null
    private var indicatorHeight: Int = -1

    private value class TimedMessage(
        @JvmField
        val expiresAt: Long,
        @JvmField
        val text: String,
    )

    private var msg: TimedMessage? = null

    private value class LastAverage(
        @JvmField
        val now: Long,
        @JvmField
        val average: Long,
    )

    private var lastAvg: LastAverage = LastAverage(System.currentTimeMillis(), 0)

    private var _drawingScope: CoroutineScope? = null
    private val drawingScope: CoroutineScope
        get() {
            return _drawingScope ?: kotlin.run {
                val viewScope = findViewTreeLifecycleOwner()!!.lifecycleScope
                val thread = HandlerThread("FFTSpectogramView_drawer")
                thread.start()
                viewScope.launch {
                    try {
                        awaitCancellation()
                    } finally {
                        thread.quitSafely()
                    }
                }
                viewScope + Handler(thread.looper).asCoroutineDispatcher()
            }.also {
                _drawingScope = it
            }
        }

    private val textX: Float = 16f.px
    private val textY: Float = 24f.px

    init {
        paintSpectogram.color = 0xFFFF2C00.toInt()
        paintSpectogram.style = Paint.Style.FILL
    }

    private fun drawTitle(canvas: Canvas) = canvas.drawText("FFT SPECTOGRAM", textX, textY, paintText)

    private fun drawIndicator(canvas: Canvas) = traceSection("FFTSpectogram.drawIndicator") {
        val height = height
        if (height <= 0) return@traceSection

        if (indicatorBitmap == null || indicatorHeight != height) {
            val pixels = IntArray(height) { i ->
                Spectogram.color(1.0 - i / height.toDouble())
            }
            indicatorBitmap = Bitmap.createBitmap(pixels, 1, height, Bitmap.Config.ARGB_8888)
            indicatorHeight = height
        }

        canvas.drawBitmap(indicatorBitmap!!, null, Rect(0, 0, 10, height), bitmapPaint)
    }

    private fun drawMsg(canvas: Canvas) {
        val msg = msg ?: return

        if (msg.expiresAt > System.currentTimeMillis()) {
            canvas.drawText(msg.text, (width - paintMsg.measureText(msg.text)) / 2, height - 16f.px, paintMsg)
        }
    }

    private fun drawSpectogram(canvas: Canvas) = traceSection("FFTSpectogram.drawSpectogram") {
        val width = width
        val height = height
        if (width <= 0 || height <= 0) return@traceSection

        val bitmap = ensureSpectrumBitmap()
        val pixels = spectrumPixels!!
        val bitmapWidth = history
        val bitmapHeight = resolution

        val hot = hotThresholds.get(resolution, 0)
        val bands = synchronized(ffts) { ffts.toList() }

        pixels.fill(bg)
        bands.forEachIndexed { i, band ->
            val column = bitmapWidth - 1 - i
            for (j in 0 until bitmapHeight) {
                val mag = if (j < band.size) band[j] else .0f
                val color = Spectogram.color((mag / hot.toDouble()).coerceAtMost(1.0))
                pixels[(bitmapHeight - 1 - j) * bitmapWidth + column] = color
            }
        }

        bitmap.setPixels(pixels, 0, bitmapWidth, 0, 0, bitmapWidth, bitmapHeight)
        canvas.drawBitmap(bitmap, null, Rect(0, 0, width, height), bitmapPaint)
    }

    private fun ensureSpectrumBitmap(): Bitmap {
        if (spectrumBitmap == null || spectrumResolution != resolution) {
            spectrumBitmap = createBitmap(history, resolution, Bitmap.Config.ARGB_8888)
            spectrumPixels = IntArray(history * resolution)
            spectrumResolution = resolution
        }
        return spectrumBitmap!!
    }

    private fun canDrawSpectogram() = resolution >= minResolution

    private fun drawGraphic(canvas: Canvas): Canvas {
        canvas.drawColor(bg)

        if (!canDrawSpectogram()) {
            val msg = "GPU MEM TOO LOW"
            drawTitle(canvas)
            canvas.drawText(msg, (width - paintMsg.measureText(msg)) / 2, height - 16f.px, paintMsg)

            return canvas
        }

        // If rendering is causing backpressure [and thus fps drop], lower resolution + show message
        if (resolution >= minResolution && drawTimes.size >= history / 5 && avgDrawTime() > fps) {
            synchronized(ffts) {
                ffts.clear()
            }

            drawTimes.clear()
            resolution /= 2
            msg = TimedMessage(System.currentTimeMillis() + 10000, "DOWNSAMPLE DUE TO LOW GPU MEMORY")
            Log.w(TAG, "Draw hz exceeded 60 (${avgDrawTime()}), downsampled to $resolution")

            return canvas
        }

        drawTimes.addLast(measureTimeMillis {
            drawSpectogram(canvas)
            drawIndicator(canvas)
            drawTitle(canvas)
            drawMsg(canvas)
        })

        println("===p4: ${drawTimes.last}")

        while (drawTimes.size > history) drawTimes.removeFirst()

        return canvas
    }

    override fun onFFT(fft: FloatArray) {
        val bandsToPush = traceSection("FFTSpectogram.onFFT") {
            if (canDrawSpectogram()) {
                val resolution = resolution
                val bands = FloatArray(resolution)
                var accum: Float

                val jUntil = fft.size / resolution
                for (i in 0 until resolution) {
                    accum = .0f

                    var j = 0
                    while (j < jUntil) {
                        val index = i * j
                        accum += hypot(fft[index], fft[index + 1]) //magnitudes
                        j += 2
                    }

                    accum /= resolution
                    bands[i] = accum
                }

                bands
            } else {
                null
            }
        }

        drawingScope.launch {
            onNewBands(bandsToPush)
        }
    }

    internal fun onNewBands(bands: FloatArray?) {
        if (bands != null) {
            synchronized(ffts) {
                ffts.addFirst(bands)

                while (ffts.size > history) {
                    ffts.removeLast()
                }
            }
        }

        drawSurface("FFTSpectogram.draw", ::drawGraphic)
    }

    private fun avgDrawTime(): Long {
        val now = System.currentTimeMillis()
        if (now - lastAvg.now > 1000) {
            lastAvg = LastAverage(now, if (drawTimes.isNotEmpty()) drawTimes.average().toLong() else 0L)
        }

        return lastAvg.average
    }
}