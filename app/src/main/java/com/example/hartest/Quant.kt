package com.example.hartest

import kotlin.math.ceil
import kotlin.math.floor

/** Konversi nilai normal <-> nilai kuantisasi sesuai spesifikasi. */
object Quant {

    fun roundHalfAwayFromZero(x: Float): Long =
        if (x >= 0f) floor(x + 0.5f).toLong() else ceil(x - 0.5f).toLong()

    fun quantizeInt8(value: Float, scale: Float, zeroPoint: Int): Byte {
        require(scale > 0f) { "skala input INT8 harus > 0" }
        return (roundHalfAwayFromZero(value / scale) + zeroPoint).coerceIn(-128L, 127L).toByte()
    }

    fun quantizeInt16(value: Float, scale: Float, zeroPoint: Int): Short {
        require(scale > 0f) { "skala input INT16 harus > 0" }
        return (roundHalfAwayFromZero(value / scale) + zeroPoint).coerceIn(-32768L, 32767L).toShort()
    }

    fun dequantize(q: Int, scale: Float, zeroPoint: Int): Float = (q - zeroPoint) * scale
}
