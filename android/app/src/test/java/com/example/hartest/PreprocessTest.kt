package com.example.hartest

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs

class PreprocessTest {

    @Test
    fun `akselerometer m per s2 menjadi g`() {
        assertEquals(1f, Preprocess.accelToG(9.80665f), 1e-6f)
        assertEquals(0.5f, Preprocess.accelToG(4.903325f), 1e-6f)
    }

    @Test
    fun `normalisasi memakai mean dan std per kanal`() {
        val window = FloatArray(Preprocess.WINDOW_SAMPLES * Preprocess.CHANNELS)
        Preprocess.normalize(window).let { out ->
            // nilai 0 -> (0 - mean) / std
            assertEquals((0f - 0.8035113215446472f) / 0.41742372512817383f, out[0], 1e-6f)
            assertEquals((0f - 0.033922240138053894f) / 0.3993922173976898f, out[1], 1e-6f)
            assertEquals((0f - 0.0009364664438180625f) / 0.2598133683204651f, out[5], 1e-6f)
        }
    }

    @Test
    fun `normalisasi kanal berulang setiap 6 nilai`() {
        val window = FloatArray(12) { it.toFloat() }
        val out = Preprocess.normalize(window)
        for (i in window.indices) {
            val mean = floatArrayOf(
                0.8035113215446472f, 0.033922240138053894f, 0.0872843936085701f,
                -0.0019747333135455847f, -0.0003344642755109817f, 0.0009364664438180625f,
            )[i % 6]
            val std = floatArrayOf(
                0.41742372512817383f, 0.3993922173976898f, 0.3473542630672455f,
                0.41259369254112244f, 0.38717854022979736f, 0.2598133683204651f,
            )[i % 6]
            assertEquals((window[i] - mean) / std, out[i], 1e-6f)
        }
    }

    @Test
    fun `normalisasi menolak ukuran jendela salah`() {
        try {
            Preprocess.normalize(FloatArray(10))
            throw AssertionError("harus melempar IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // ok
        }
    }

    @Test
    fun `argmax mengembalikan indeks probabilitas terbesar`() {
        assertEquals(0, Preprocess.argmax(floatArrayOf(0.1f, 0.05f, 0.02f, 0.01f, 0.01f, 0.01f)))
        assertEquals(5, Preprocess.argmax(floatArrayOf(0f, 0f, 0f, 0f, 0.2f, 0.3f)))
        assert(abs(1f - 1f) < 1e-9)
    }
}
