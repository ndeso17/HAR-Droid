package com.example.hartest

import org.junit.Assert.assertEquals
import org.junit.Test

class QuantTest {

    private val in8Scale = 0.07784896343946457f
    private val in8Zp = -23
    private val out8Scale = 0.00390625f
    private val out8Zp = -128

    private val in16Scale = 0.0003052770043723285f
    private val in16Zp = 0
    private val out16Scale = 0.000030517578125f
    private val out16Zp = 0

    @Test
    fun `pembulatan setengah menjauh dari nol`() {
        assertEquals(3L, Quant.roundHalfAwayFromZero(2.5f))
        assertEquals(-3L, Quant.roundHalfAwayFromZero(-2.5f))
        assertEquals(2L, Quant.roundHalfAwayFromZero(2.4f))
        assertEquals(-2L, Quant.roundHalfAwayFromZero(-2.4f))
    }

    @Test
    fun `kuantisasi int8 memakai skala dan zero point`() {
        assertEquals((0f / in8Scale + in8Zp).toInt().toByte(), Quant.quantizeInt8(0f, in8Scale, in8Zp))
        assertEquals(Quant.roundHalfAwayFromZero(1f / in8Scale) + in8Zp, Quant.quantizeInt8(1f, in8Scale, in8Zp).toLong())
        // 0,0778489634 / 0,0778489634 + (-23) = -22
        assertEquals((-22).toByte(), Quant.quantizeInt8(in8Scale, in8Scale, in8Zp))
    }

    @Test
    fun `kuantisasi int8 di-clamp ke -128 sampai 127`() {
        assertEquals(127.toByte(), Quant.quantizeInt8(100f, in8Scale, in8Zp))
        assertEquals((-128).toByte(), Quant.quantizeInt8(-100f, in8Scale, in8Zp))
    }

    @Test
    fun `kuantisasi int16 di-clamp ke -32768 sampai 32767`() {
        assertEquals(32767.toShort(), Quant.quantizeInt16(100f, in16Scale, in16Zp))
        assertEquals((-32768).toShort(), Quant.quantizeInt16(-100f, in16Scale, in16Zp))
    }

    @Test
    fun `kuantisasi int16 memakai skala dan zero point`() {
        assertEquals(0.toShort(), Quant.quantizeInt16(0f, in16Scale, in16Zp))
        assertEquals(1.toShort(), Quant.quantizeInt16(in16Scale, in16Scale, in16Zp))
        assertEquals((-1).toShort(), Quant.quantizeInt16(-in16Scale, in16Scale, in16Zp))
    }

    @Test
    fun `dekuantisasi int8 mengembalikan probabilitas`() {
        assertEquals(0f, Quant.dequantize(-128, out8Scale, out8Zp), 0f)
        assertEquals(out8Scale * 128, Quant.dequantize(0, out8Scale, out8Zp), 1e-9f)
        assertEquals(1f, Quant.dequantize(128, out8Scale, out8Zp), 1e-9f)
    }

    @Test
    fun `dekuantisasi int16 mengembalikan probabilitas`() {
        assertEquals(0f, Quant.dequantize(0, out16Scale, out16Zp), 0f)
        assertEquals(1f, Quant.dequantize(32768, out16Scale, out16Zp), 1e-6f)
        assertEquals(0.5f, Quant.dequantize(16384, out16Scale, out16Zp), 1e-6f)
    }

    @Test
    fun `kuantisasi dan dekuantisasi bolak balik mendekati nilai asli`() {
        val values = floatArrayOf(-1.5f, -0.25f, 0f, 0.3f, 1.2f, 2.9f)
        for (v in values) {
            val q = Quant.quantizeInt8(v, in8Scale, in8Zp).toInt()
            val back = Quant.dequantize(q, in8Scale, in8Zp)
            assertEquals(v, back, in8Scale) // galat maksimum setengah langkah + pembulatan
        }
    }
}
