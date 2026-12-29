package com.example.hartest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionTest {

    private fun probs(vararg values: Float) = FloatArray(Preprocess.LABELS.size) { values[it] }

    @Test
    fun `penghalusan memakai rata rata lima jendela terakhir`() {
        val history = SmoothingHistory()
        repeat(5) { history.add(probs(1f, 0f, 0f, 0f, 0f, 0f)) }
        assertEquals(5, history.size)
        val avg = history.add(probs(0f, 1f, 0f, 0f, 0f, 0f))
        assertEquals(0.8f, avg[0], 1e-6f)
        assertEquals(0.2f, avg[1], 1e-6f)

        history.clear()
        assertEquals(0, history.size)
        val fresh = history.add(probs(0f, 0f, 0f, 0f, 1f, 0f))
        assertEquals(1f, fresh[4], 1e-6f)
    }

    @Test
    fun `hitungan sesi memisahkan benar mentah dan terhaluskan`() {
        val tracker = SessionTracker(truth = 4)
        tracker.record(raw = 0, smooth = 4)
        tracker.record(raw = 4, smooth = 4)
        tracker.record(raw = 2, smooth = 0)
        assertEquals(3, tracker.windows)
        assertEquals(1, tracker.rawCorrect)
        assertEquals(2, tracker.smoothCorrect)
        assertEquals(100f / 3f, tracker.rawPct(), 1e-4f)
        assertEquals(200f / 3f, tracker.smoothPct(), 1e-4f)
    }

    private fun row(
        model: String,
        file: String,
        truth: Int,
        raw: Int,
        smooth: Int,
        latency: Float,
        rawProbs: FloatArray = probs(0.1f, 0.1f, 0.1f, 0.1f, 0.5f, 0.1f),
        smoothProbs: FloatArray = probs(0.05f, 0.05f, 0.05f, 0.05f, 0.75f, 0.05f),
    ) = SessionRow(
        timeMillis = 0L,
        modelName = model,
        modelFile = file,
        truth = truth,
        rawPrediction = raw,
        smoothPrediction = smooth,
        rawProbs = rawProbs,
        smoothProbs = smoothProbs,
        latencyMs = latency,
        accX = 0.9f,
        accY = 0f,
        accZ = 0f,
    )

    @Test
    fun `ringkasan dikelompokkan per model dan aktivitas`() {
        val store = SessionStore()
        store.add(row("Separable 8x8", "ucihar_separable_int8x8.tflite", 4, 4, 4, 1f))
        store.add(row("Separable 8x8", "ucihar_separable_int8x8.tflite", 4, 0, 4, 3f))
        store.add(row("Separable 16x8", "ucihar_separable_int16x8.tflite", 4, 4, 0, 2f))

        val summary = store.summary()
        assertEquals(2, summary.size)
        val eight = summary.first { it.modelFile == "ucihar_separable_int8x8.tflite" }
        assertEquals(2, eight.windows)
        assertEquals(1, eight.rawCorrect)
        assertEquals(2, eight.smoothCorrect)
        assertEquals(50f, eight.rawPct(), 1e-4f)
        assertEquals(100f, eight.smoothPct(), 1e-4f)
        assertEquals(2f, eight.avgLatencyMs, 1e-4f)
        assertEquals(29_552, eight.sizeBytes)

        assertEquals(3, store.count())
        store.clear()
        assertEquals(0, store.count())
        assertTrue(store.summary().isEmpty())
    }

    @Test
    fun `ringkasan mengikuti urutan model pada spesifikasi`() {
        val store = SessionStore()
        store.add(row("Separable 16x8", "ucihar_separable_int16x8.tflite", 4, 4, 4, 1f))
        store.add(row("Separable 8x8", "ucihar_separable_int8x8.tflite", 0, 4, 4, 1f))
        store.add(row("Conv1D float32", "conv1d_float32.tflite", 5, 4, 4, 1f))
        store.add(row("Conv1D float32", "conv1d_float32.tflite", 0, 4, 4, 1f))
        store.add(row("Separable float32", "ucihar_separable_float32.tflite", 4, 4, 4, 1f))

        assertEquals(
            listOf(
                "conv1d_float32.tflite", "conv1d_float32.tflite",
                "ucihar_separable_float32.tflite",
                "ucihar_separable_int8x8.tflite",
                "ucihar_separable_int16x8.tflite",
            ),
            store.summary().map { it.modelFile },
        )
        // dalam satu model, urutan aktivitas 0 lalu 5
        assertEquals(listOf(0, 5), store.summary().filter { it.modelFile == "conv1d_float32.tflite" }.map { it.truth })
    }

    @Test
    fun `csv memuat probabilitas mentah dan terhaluskan`() {
        val store = SessionStore()
        store.add(
            row(
                "Separable 8x8",
                "ucihar_separable_int8x8.tflite",
                4,
                0,
                4,
                2.5f,
                rawProbs = probs(0.11f, 0.22f, 0.11f, 0.22f, 0.23f, 0.11f),
                smoothProbs = probs(0.01f, 0.02f, 0.01f, 0.02f, 0.93f, 0.01f),
            ),
        )
        val csv = store.toCsv()
        val header = csv.lines().first().split(',')
        assertEquals(22, header.size)
        assertTrue(header.contains("p_mentah_berdiri"))
        assertTrue(header.contains("p_terhaluskan_berdiri"))
        assertTrue(header.contains("prediksi_mentah"))
        assertTrue(header.contains("prediksi_terhaluskan"))
        assertTrue(header.contains("latensi_ms"))
        assertTrue(header.contains("acc_x_g"))

        val values = csv.lines()[1].split(',')
        assertEquals("0.110000", values[6])    // p_mentah_berjalan
        assertEquals("0.230000", values[10])   // p_mentah_berdiri
        assertEquals("0.010000", values[12])   // p_terhaluskan_berjalan
        assertEquals("0.930000", values[16])   // p_terhaluskan_berdiri
    }
}
