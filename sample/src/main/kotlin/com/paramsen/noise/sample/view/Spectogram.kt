package com.paramsen.noise.sample.view

import android.graphics.Color
import android.util.Log
import kotlin.math.max
import kotlin.math.min

/**
 * @author Pär Amsen 07/2017
 */

object Spectogram {

    private const val TAG: String = "Spectogram"

    private val a: IntArray = intArrayOf(20, 20, 25)
    private val b: IntArray = intArrayOf(28, 135, 255)
    private val c: IntArray = intArrayOf(255, 60, 60)
    private val d: IntArray = intArrayOf(249, 255, 25)
    private val e: IntArray = intArrayOf(255, 255, 255)

    private const val RANGE: Int = 256
    private val spectogram: IntArray = generate()

    private value class ColorBlend(
        @JvmField
        val from: IntArray,
        @JvmField
        val to: IntArray,
    ) {
        override fun equals(other: Any?): Boolean {
            if (other !is ColorBlend) return false
            return from.contentEquals(other.from) && to.contentEquals(other.to)
        }

        override fun hashCode(): Int = 31 * from.contentHashCode() + to.contentHashCode()

        /** Linearly interpolates between [from] and [to]; `t` of 0 yields [from], 1 yields [to]. */
        fun lerp(t: Double): IntArray = IntArray(from.size) {
            (from[it] * (1.0 - t) + to[it] * t).toInt()
        }
    }

    fun color(f: Double): Int {
        val n = ((RANGE - 1) * f).toInt()
        return spectogram[clamp(n, 0, RANGE - 1)]
    }

    private fun generate(): IntArray {
        Log.d(TAG, "generate spectogram colors")

        val spectogram = IntArray(RANGE)

        for (i in 0 until RANGE) {
            val f = i / RANGE.toDouble()
            val f1 = f * 4.0 % 1.0

            val blend = when ((f * 100).toInt()) {
                in 0..24 -> ColorBlend(a, b)
                in 25..49 -> ColorBlend(b, c)
                in 50..74 -> ColorBlend(c, d)
                else -> ColorBlend(d, e)
            }

            spectogram[i] = rgb(blend.lerp(f1))
        }

        return spectogram
    }

    private fun rgb(rgb: IntArray): Int = Color.rgb(rgb[0], rgb[1], rgb[2])

    @Suppress("SameParameterValue", "NOTHING_TO_INLINE")
    private inline fun clamp(n: Int, min: Int, max: Int): Int = min(max(n, min), max)
}