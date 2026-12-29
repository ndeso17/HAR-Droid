package com.example.hartest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WindowBufferTest {

    private fun sample(value: Float) = floatArrayOf(value, value, value, value, value, value)

    @Test
    fun `jendela pertama keluar setelah 128 sampel`() {
        val buffer = WindowBuffer()
        for (i in 0 until Preprocess.WINDOW_SAMPLES - 1) {
            assertNull(buffer.add(sample(i.toFloat())))
        }
        assertEquals(Preprocess.WINDOW_SAMPLES - 1, buffer.buffered)
        val window = buffer.add(sample(127f))
        assertNotNull(window)
        assertEquals(Preprocess.WINDOW_SAMPLES * Preprocess.CHANNELS, window!!.size)
        assertEquals(0f, window[0], 0f)
        assertEquals(127f, window[127 * Preprocess.CHANNELS], 0f)
        assertEquals(1, buffer.windowCount)
    }

    @Test
    fun `jendela berikutnya bergeser 64 sampel`() {
        val buffer = WindowBuffer()
        val windows = mutableListOf<FloatArray>()
        for (i in 0 until 128 + 63) buffer.add(sample(i.toFloat()))?.let { windows += it }
        assertEquals(1, windows.size)
        val second = buffer.add(sample(191f))
        assertNotNull(second)
        assertEquals(2, buffer.windowCount)
        // jendela kedua = sampel 64..191
        assertEquals(64f, second!![0], 0f)
        assertEquals(191f, second[127 * Preprocess.CHANNELS], 0f)
    }

    @Test
    fun `setiap 64 sampel baru menghasilkan satu jendela`() {
        val buffer = WindowBuffer()
        var emitted = 0
        for (i in 0 until 128 + 64 * 5) if (buffer.add(sample(i.toFloat())) != null) emitted++
        assertEquals(6, emitted)
        assertEquals(6, buffer.windowCount)
    }

    @Test
    fun `clear mengosongkan buffer dan hitungan`() {
        val buffer = WindowBuffer()
        repeat(200) { buffer.add(sample(it.toFloat())) }
        buffer.clear()
        assertEquals(0, buffer.buffered)
        assertEquals(0, buffer.windowCount)
    }
}
