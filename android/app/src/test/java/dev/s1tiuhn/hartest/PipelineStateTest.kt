package dev.s1tiuhn.hartest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Memastikan pencatatan berhenti tepat pada target dan reset sesi saat berjalan
 * tidak membuat sesi macet.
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
    fun `jendela berhenti tepat pada target custom`() {
        var emitted = 0
        val pipeline = PipelineState(truth = 4, target = 3, onWindow = { emitted++ })
        // 10 detik @100 Hz = 500 sampel grid 50 Hz; tanpa batas akan 7 jendela
        feed(pipeline, 10.0f)
        assertEquals("tepat 3 jendela", 3, emitted)
        assertEquals(3, pipeline.windows.windowCount)
        assertEquals(3, pipeline.emitted)
        assertTrue(pipeline.complete)

        // sampel tambahan tidak boleh menambah jendela
        feed(pipeline, 10.0f)
        assertEquals(3, emitted)
        assertEquals(3, pipeline.windows.windowCount)
    }

    @Test
    fun `target 20 menghasilkan 20 jendela dan sisa sampel dibuang`() {
        var emitted = 0
        val pipeline = PipelineState(truth = 0, target = 20, onWindow = { emitted++ })
        feed(pipeline, 60f) // 6000 sampel grid, cukup untuk 93 jendela
        assertEquals(20, emitted)
        assertEquals(20, pipeline.windows.windowCount)
        assertTrue(pipeline.complete)
    }

    @Test
    fun `sesi yang berhenti sebelum target ditandai tidak lengkap`() {
        val pipeline = PipelineState(truth = 4, target = 20, onWindow = {})
        feed(pipeline, 5f)
        assertTrue(pipeline.emitted in 1..19)
        assertFalse(pipeline.complete)
    }

    @Test
    fun `reset saat berjalan melanjutkan sesi dengan buffer kosong`() {
        var windowsSeen = 0
        val pipeline = PipelineState(truth = 4, target = 20, onWindow = { windowsSeen++ })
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
        assertEquals(0, pipeline.emitted)

        val before = windowsSeen
        feed(pipeline, 4.0f)
        assertTrue("setelah reset sesi harus tetap menghasilkan jendela", windowsSeen > before)
        assertTrue(pipeline.resampler.accelHz() > 40f)
    }

    @Test
    fun `reset tidak mencampur jendela lama`() {
        val pipeline = PipelineState(truth = 0, target = 20, onWindow = {})
        feed(pipeline, 3.0f) // 3 detik @100 Hz -> 150 sampel grid -> 1 jendela
        assertEquals(1, pipeline.windows.windowCount)

        pipeline.reset()
        assertEquals(0, pipeline.windows.windowCount)

        feed(pipeline, 4.0f) // 200 sampel grid -> jendela di 128 dan 192
        assertEquals(2, pipeline.windows.windowCount)
    }
}
