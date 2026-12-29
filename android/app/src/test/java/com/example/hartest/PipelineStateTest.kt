package com.example.hartest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Memastikan reset sesi saat berjalan tidak membuat sesi macet: resampler
 * dibuat baru, jadi sampel berikutnya tetap diproses dan jendela baru muncul.
 */
class PipelineStateTest {

    private var clockNs = 0L

    private fun feed(pipeline: PipelineState, seconds: Float) {
        val steps = (seconds * 100).toInt() // 100 Hz
        repeat(steps) {
            pipeline.resampler.addAccelerometer(clockNs, Preprocess.GRAVITY, 0f, 0f)
            pipeline.resampler.addGyroscope(clockNs, 0.1f, 0f, 0f)
            clockNs += 10_000_000L
        }
    }

    @Test
    fun `reset saat berjalan melanjutkan sesi dengan buffer kosong`() {
        var windowsSeen = 0
        val pipeline = PipelineState(truth = 4, onWindow = { windowsSeen++ })
        feed(pipeline, 3.0f)
        assertTrue("sesi pertama harus menghasilkan jendela", windowsSeen > 0)
        assertTrue("jendela harus tercatat", pipeline.windows.windowCount > 0)
        pipeline.tracker.record(raw = 4, smooth = 4)
        assertTrue(pipeline.tracker.windows > 0)

        pipeline.reset()

        assertEquals(0, pipeline.windows.windowCount)
        assertEquals(0, pipeline.windows.buffered)
        assertEquals(0, pipeline.tracker.windows)
        assertEquals(0, pipeline.smoothing.size)

        // Setelah reset, sampel baru tetap diproses dan jendela muncul lagi.
        val before = windowsSeen
        feed(pipeline, 4.0f)
        assertTrue("setelah reset sesi harus tetap menghasilkan jendela", windowsSeen > before)
        assertTrue(pipeline.resampler.accelHz() > 40f)
    }

    @Test
    fun `reset tidak mencampur jendela lama`() {
        val pipeline = PipelineState(truth = 0, onWindow = {})
        feed(pipeline, 3.0f) // 3 detik @100 Hz -> 150 sampel grid -> 1 jendela
        assertEquals(1, pipeline.windows.windowCount)

        pipeline.reset()
        assertEquals(0, pipeline.windows.windowCount)

        feed(pipeline, 4.0f) // 200 sampel grid -> jendela di 128 dan 192
        assertEquals(2, pipeline.windows.windowCount)
    }
}
