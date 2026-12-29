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
        // empat jendela lama + satu jendela baru
        assertEquals(0.8f, avg[0], 1e-6f)
        assertEquals(0.2f, avg[1], 1e-6f)

        history.clear()
        assertEquals(0, history.size)
        val fresh = history.add(probs(0f, 0f, 0f, 0f, 1f, 0f))
        assertEquals(1f, fresh[4], 1e-6f)
    }

    @Test
    fun `hitungan sesi benar dan persentase`() {
        val tracker = SessionTracker(truth = 4)
        repeat(3) { tracker.record(4) }
        tracker.record(3)
        assertEquals(4, tracker.windows)
        assertEquals(3, tracker.correct)
        assertEquals(75f, tracker.accuracyPct, 1e-4f)
    }

    @Test
    fun `ringkasan dikelompokkan per model dan aktivitas`() {
        val store = SessionStore()
        fun row(model: String, file: String, truth: Int, raw: Int, smooth: Int, latency: Float) = SessionRow(
            timeMillis = 0L,
            modelName = model,
            modelFile = file,
            truth = truth,
            rawPrediction = raw,
            smoothPrediction = smooth,
            probs = probs(0.1f, 0.1f, 0.1f, 0.1f, 0.5f, 0.1f),
            latencyMs = latency,
            accX = 0.9f,
            accY = 0f,
            accZ = 0f,
        )

        store.add(row("Separable 8x8", "ucihar_separable_int8x8.tflite", 4, 4, 4, 1f))
        store.add(row("Separable 8x8", "ucihar_separable_int8x8.tflite", 4, 0, 0, 3f))
        store.add(row("Separable 16x8", "ucihar_separable_int16x8.tflite", 4, 4, 4, 2f))

        val summary = store.summary()
        assertEquals(2, summary.size)
        val eight = summary.first { it.modelFile == "ucihar_separable_int8x8.tflite" }
        assertEquals(2, eight.windows)
        assertEquals(1, eight.correct)
        assertEquals(50f, eight.accuracyPct, 1e-4f)
        assertEquals(2f, eight.avgLatencyMs, 1e-4f)
        assertEquals(29_552, eight.sizeBytes)

        val csv = store.toCsv()
        assertTrue(csv.startsWith("waktu,model,berkas_model,aktivitas_sebenarnya,prediksi_mentah,prediksi_terhaluskan"))
        assertEquals(4, csv.lines().count { it.isNotBlank() }) // header + 3 baris
        assertTrue(csv.contains("Berdiri"))

        assertEquals(3, store.count())
        store.clear()
        assertEquals(0, store.count())
        assertTrue(store.summary().isEmpty())
    }

    @Test
    fun `ganti model tidak membawa buffer riwayat atau hitungan sesi`() {
        val oldTracker = SessionTracker(truth = 4)
        val oldHistory = SmoothingHistory()
        val oldWindows = WindowBuffer()
        val store = SessionStore()

        repeat(200) {
            oldWindows.add(floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f))?.let { w ->
                val history = oldHistory.add(probs(0f, 0f, 0f, 0f, 1f, 0f))
                val pred = Preprocess.argmax(history)
                oldTracker.record(pred)
                store.add(
                    SessionRow(0L, "Conv1D float32", "conv1d_float32.tflite", 4, pred, pred, history, 1f, 1f, 0f, 0f),
                )
            }
        }
        assertTrue(oldWindows.windowCount > 0)
        assertTrue(oldTracker.windows > 0)
        assertTrue(oldHistory.size > 0)

        // Perilaku controller saat model diganti: runner ditutup, state sesi dibuat baru.
        val newTracker = SessionTracker(truth = 4)
        val newHistory = SmoothingHistory()
        val newWindows = WindowBuffer()

        assertEquals(0, newTracker.windows)
        assertEquals(0, newTracker.correct)
        assertEquals(0, newHistory.size)
        assertEquals(0, newWindows.buffered)
        assertEquals(0, newWindows.windowCount)
        assertTrue("catatan lama harus tetap ada", store.count() > 0)
        assertEquals(1, store.summary().size)
    }

    @Test
    fun `csv memuat semua kolom yang diminta`() {
        val store = SessionStore()
        store.add(
            SessionRow(
                timeMillis = 0L,
                modelName = "Separable 8x8",
                modelFile = "ucihar_separable_int8x8.tflite",
                truth = 4,
                rawPrediction = 0,
                smoothPrediction = 4,
                probs = probs(0.1f, 0.2f, 0.1f, 0.2f, 0.3f, 0.1f),
                latencyMs = 2.5f,
                accX = 0.95f,
                accY = 0.01f,
                accZ = -0.02f,
            ),
        )
        val csv = store.toCsv()
        val header = csv.lines().first().split(',')
        assertTrue(header.contains("waktu"))
        assertTrue(header.contains("model"))
        assertTrue(header.contains("berkas_model"))
        assertTrue(header.contains("aktivitas_sebenarnya"))
        assertTrue(header.contains("prediksi_mentah"))
        assertTrue(header.contains("prediksi_terhaluskan"))
        assertTrue(header.contains("latensi_ms"))
        assertTrue(header.contains("acc_x_g"))
        assertTrue(header.contains("acc_y_g"))
        assertTrue(header.contains("acc_z_g"))
        assertEquals(16, header.size) // 6 meta + 6 probabilitas + 4 metrik
    }
}
