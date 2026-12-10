package com.paramsen.noise.tester

import com.google.common.io.LittleEndianDataInputStream
import java.io.InputStream

/**
 * Reads a length-prefixed little-endian float array.
 *
 * The first 4 bytes are the element count; exactly that many floats must follow.
 * Truncated or oversized input is an error and must not be silently coerced.
 *
 * @author Pär Amsen 07/2017
 */
class FloatsSource(
    private val input: InputStream
) {

    fun get(): FloatArray {
        try {
            LittleEndianDataInputStream(input.buffered()).use { dis ->
                val size = dis.readInt()
                require(size >= 0) { "Invalid float count: $size" }

                return FloatArray(size) { dis.readFloat() }
            }
        } catch (e: Exception) {
            throw RuntimeException(e)
        }
    }
}
