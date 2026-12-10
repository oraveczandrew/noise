package com.paramsen.noise.sample.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.HandlerThread
import android.util.AttributeSet
import android.util.Log
import android.util.SparseIntArray
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import java.util.ArrayDeque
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
        for (i in 0..height) {
            val f = i / height.toDouble()
            paintSpectogram.color = Spectogram.color(1.0 - f)

            canvas.drawRect(0f, i.toFloat(), 10f, i + 1f, paintSpectogram)
        }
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

        val fftW = width / history.toFloat()
        val bandWH = height / resolution.toFloat()

        var x: Float
        var y: Float
        var band: FloatArray?

        val hot = hotThresholds.get(resolution, 0)

        for (i in ffts.indices) {
            synchronized(ffts) {
                band = ffts.elementAtOrNull(i)
            }

            x = width - (fftW * i)

            for (j in 0 until resolution) {
                y = height - (bandWH * j)
                val mag = band?.get(j) ?: .0f

                paintSpectogram.color = Spectogram.color((mag / hot.toDouble()).coerceAtMost(1.0))
                canvas.drawRect(x - fftW, y - bandWH, x, y, paintSpectogram)
            }
        }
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