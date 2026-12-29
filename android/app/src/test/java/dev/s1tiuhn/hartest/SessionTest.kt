package dev.s1tiuhn.hartest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionTest {

    private fun probs(vararg values: Float) = FloatArray(Preprocess.LABELS.size) { values[it] }

    private fun row(
        sessionId: String = "s1",
        model: String = "Separable 8x8",
        file: String = "ucihar_separable_int8x8.tflite",
        truth: Int = 4,
        target: Int = 20,
        windowNumber: Int = 1,
        raw: Int = 4,
        smooth: Int = 4,
        latency: Float = 1f,
        rawProbs: FloatArray = probs(0.1f, 0.1f, 0.1f, 0.1f, 0.5f, 0.1f),
        smoothProbs: FloatArray = probs(0.05f, 0.05f, 0.05f, 0.05f, 0.75f, 0.05f),
    ) = SessionRow(
        timeMillis = 0L,
        sessionId = sessionId,
        modelName = model,
        modelFile = file,
        truth = truth,
        target = target,
        windowNumber = windowNumber,
        rawPrediction = raw,
        smoothPrediction = smooth,
        rawProbs = rawProbs,
        smoothProbs = smoothProbs,
        latencyMs = latency,
        accX = 0.9f,
        accY = 0f,
        accZ = 0f,
    )

    private fun addSession(
        store: SessionStore,
        id: String,
        file: String,
        model: String,
        truth: Int,
        target: Int,
        windows: Int,
        raw: Int = truth,
        smooth: Int = truth,
        latency: Float = 1f,
    ) {
        repeat(windows) { i ->
            store.add(
                row(
                    sessionId = id,
                    model = model,
                    file = file,
                    truth = truth,
                    target = target,
                    windowNumber = i + 1,
                    raw = raw,
                    smooth = smooth,
                    latency = latency,
                ),
            )
        }
    }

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

    @Test
    fun `sesi lengkap dihitung dari jumlah baris sama dengan target`() {
        val store = SessionStore()
        addSession(store, "a", "ucihar_separable_int8x8.tflite", "Separable 8x8", 4, 20, 20)
        addSession(store, "b", "ucihar_separable_int8x8.tflite", "Separable 8x8", 4, 20, 7)

        val sessions = store.sessions()
        assertEquals(2, sessions.size)
        assertTrue(sessions.first { it.sessionId == "a" }.complete)
        assertTrue(!sessions.first { it.sessionId == "b" }.complete)
        assertEquals(setOf("a"), store.completedIds())
    }

    @Test
    fun `ringkasan hanya menggabungkan sesi lengkap dengan target sama`() {
        val store = SessionStore()
        addSession(store, "a", "ucihar_separable_int8x8.tflite", "Separable 8x8", 4, 20, 20, raw = 4, smooth = 4, latency = 1f)
        addSession(store, "b", "ucihar_separable_int8x8.tflite", "Separable 8x8", 4, 20, 20, raw = 0, smooth = 4, latency = 3f)
        addSession(store, "c", "ucihar_separable_int8x8.tflite", "Separable 8x8", 4, 10, 10, raw = 0, smooth = 0)
        addSession(store, "d", "ucihar_separable_int8x8.tflite", "Separable 8x8", 4, 20, 5)

        val at20 = store.summaryFor(20)
        assertEquals(1, at20.size)
        assertEquals(40, at20.first().windows)
        assertEquals(20, at20.first().rawCorrect)
        assertEquals(40, at20.first().smoothCorrect)
        assertEquals(50f, at20.first().rawPct(), 1e-4f)
        assertEquals(100f, at20.first().smoothPct(), 1e-4f)
        assertEquals(2f, at20.first().avgLatencyMs, 1e-4f)
        assertEquals(29_552, at20.first().sizeBytes)

        // target 10 dihitung terpisah, bukan dicampur
        val at10 = store.summaryFor(10)
        assertEquals(1, at10.size)
        assertEquals(10, at10.first().windows)
        assertEquals(0f, at10.first().rawPct(), 1e-4f)

        assertEquals(4, store.sessions().size)
    }

    @Test
    fun `ringkasan mengikuti urutan model pada spesifikasi`() {
        val store = SessionStore()
        addSession(store, "1", "ucihar_separable_int16x8.tflite", "Separable 16x8", 4, 20, 20)
        addSession(store, "2", "ucihar_separable_int8x8.tflite", "Separable 8x8", 0, 20, 20)
        addSession(store, "3", "conv1d_float32.tflite", "Conv1D float32", 5, 20, 20)
        addSession(store, "4", "conv1d_float32.tflite", "Conv1D float32", 0, 20, 20)
        addSession(store, "5", "ucihar_separable_float32.tflite", "Separable float32", 4, 20, 20)

        assertEquals(
            listOf(
                "conv1d_float32.tflite", "conv1d_float32.tflite",
                "ucihar_separable_float32.tflite",
                "ucihar_separable_int8x8.tflite",
                "ucihar_separable_int16x8.tflite",
            ),
            store.summaryFor(20).map { it.modelFile },
        )
        assertEquals(
            listOf(0, 5),
            store.summaryFor(20).filter { it.modelFile == "conv1d_float32.tflite" }.map { it.truth },
        )
    }

    @Test
    fun `daftar periksa 4 model x 6 aktivitas menandai status`() {
        val store = SessionStore()
        addSession(store, "a", "conv1d_float32.tflite", "Conv1D float32", 4, 20, 20)
        addSession(store, "b", "conv1d_float32.tflite", "Conv1D float32", 0, 20, 6)

        val checklist = store.checklist(20)
        assertEquals(Models.all.size * Preprocess.LABELS.size, checklist.size)

        val standing = checklist.first { it.modelFile == "conv1d_float32.tflite" && it.truth == 4 }
        assertEquals(ChecklistStatus.LENGKAP, standing.status)

        val walking = checklist.first { it.modelFile == "conv1d_float32.tflite" && it.truth == 0 }
        assertEquals(ChecklistStatus.TIDAK_LENGKAP, walking.status)
        assertEquals(6, walking.windows)

        val duduk = checklist.first { it.modelFile == "ucihar_separable_int8x8.tflite" && it.truth == 3 }
        assertEquals(ChecklistStatus.BELUM, duduk.status)
        assertEquals(0, duduk.windows)
    }

    @Test
    fun `csv memuat identitas sesi target nomor jendela dan status`() {
        val store = SessionStore()
        store.add(
            row(
                sessionId = "s-20",
                target = 20,
                windowNumber = 7,
                raw = 0,
                smooth = 4,
                latency = 2.5f,
                rawProbs = probs(0.11f, 0.22f, 0.11f, 0.22f, 0.23f, 0.11f),
                smoothProbs = probs(0.01f, 0.02f, 0.01f, 0.02f, 0.93f, 0.01f),
            ),
        )
        store.add(row(sessionId = "s-20", target = 20, windowNumber = 8))
        val csv = store.toCsv()
        val header = csv.lines().first().split(',')
        assertEquals(26, header.size)
        assertTrue(header.contains("id_sesi"))
        assertTrue(header.contains("target_jendela"))
        assertTrue(header.contains("nomor_jendela"))
        assertTrue(header.contains("status_sesi"))
        assertTrue(header.contains("p_mentah_berdiri"))
        assertTrue(header.contains("p_terhaluskan_berdiri"))

        val values = csv.lines()[1].split(',')
        assertEquals("s-20", values[header.indexOf("id_sesi")])
        assertEquals("20", values[header.indexOf("target_jendela")])
        assertEquals("7", values[header.indexOf("nomor_jendela")])
        assertEquals("tidak_lengkap", values[header.indexOf("status_sesi")])
        assertEquals("0.110000", values[header.indexOf("p_mentah_berjalan")])
        assertEquals("0.230000", values[header.indexOf("p_mentah_berdiri")])
        assertEquals("0.010000", values[header.indexOf("p_terhaluskan_berjalan")])
        assertEquals("0.930000", values[header.indexOf("p_terhaluskan_berdiri")])
        assertEquals("2.50", values[header.indexOf("latensi_ms")])
    }

    @Test
    fun `csv menandai sesi lengkap`() {
        val store = SessionStore()
        addSession(store, "ok", "conv1d_float32.tflite", "Conv1D float32", 4, 10, 10)
        val values = store.toCsv().lines()[1].split(',')
        assertEquals("lengkap", values[7])
    }
}
