package com.example.hartest

/** Penghalusan: rata-rata probabilitas 5 jendela terakhir. */
class SmoothingHistory(private val depth: Int = 5) {
    private val history = ArrayDeque<FloatArray>()

    fun add(probs: FloatArray): FloatArray {
        history.addLast(probs.copyOf())
        while (history.size > depth) history.removeFirst()
        val avg = FloatArray(probs.size)
        for (p in history) for (i in avg.indices) avg[i] += p[i]
        for (i in avg.indices) avg[i] /= history.size
        return avg
    }

    fun clear() = history.clear()

    val size: Int get() = history.size
}

/** Hitungan satu sesi (satu model + satu aktivitas sebenarnya). */
class SessionTracker(val truth: Int) {
    var windows = 0
        private set
    var rawCorrect = 0
        private set
    var smoothCorrect = 0
        private set

    fun record(raw: Int, smooth: Int) {
        windows++
        if (raw == truth) rawCorrect++
        if (smooth == truth) smoothCorrect++
    }

    fun rawPct(): Float = if (windows == 0) 0f else 100f * rawCorrect / windows

    fun smoothPct(): Float = if (windows == 0) 0f else 100f * smoothCorrect / windows
}

/**
 * Seluruh state aliran sinyal satu sesi: resampler, jendela, riwayat
 * penghalusan, dan hitungan. Dibuat ulang (bukan di-null-kan) saat reset sesi
 * supaya listener sensor yang masih terdaftar tetap punya tujuan sampel.
 */
class PipelineState(
    val truth: Int,
    private val onWindow: (FloatArray) -> Unit,
    private val onBuffered: (Int) -> Unit = {},
) {
    var resampler: SensorResampler = SensorResampler(::accept)
        private set
    var windows = WindowBuffer()
        private set
    val smoothing = SmoothingHistory()
    var tracker = SessionTracker(truth)
        private set

    fun reset() {
        resampler = SensorResampler(::accept)
        windows = WindowBuffer()
        smoothing.clear()
        tracker = SessionTracker(truth)
        onBuffered(0)
    }

    private fun accept(sample: FloatArray) {
        val window = windows.add(sample)
        if (window == null) onBuffered(windows.buffered) else onWindow(window)
    }
}

data class SessionRow(
    val timeMillis: Long,
    val modelName: String,
    val modelFile: String,
    val truth: Int,
    val rawPrediction: Int,
    val smoothPrediction: Int,
    val rawProbs: FloatArray,
    val smoothProbs: FloatArray,
    val latencyMs: Float,
    val accX: Float,
    val accY: Float,
    val accZ: Float,
)

data class SummaryRow(
    val modelName: String,
    val modelFile: String,
    val sizeBytes: Int,
    val truth: Int,
    val windows: Int,
    val rawCorrect: Int,
    val smoothCorrect: Int,
    val avgLatencyMs: Float,
) {
    fun rawPct(): Float = if (windows == 0) 0f else 100f * rawCorrect / windows

    fun smoothPct(): Float = if (windows == 0) 0f else 100f * smoothCorrect / windows
}

/**
 * Seluruh baris sesi yang sudah dijalankan. Tidak ikut terhapus saat model
 * diganti; hanya tombol reset ringkasan yang mengosongkannya.
 */
class SessionStore {
    private val rows = mutableListOf<SessionRow>()

    @Synchronized
    fun add(row: SessionRow) {
        rows += row
    }

    @Synchronized
    fun clear() = rows.clear()

    @Synchronized
    fun count(): Int = rows.size

    /** Urut mengikuti urutan model pada spesifikasi, lalu aktivitas. */
    @Synchronized
    fun summary(): List<SummaryRow> {
        val specByFile = Models.all.associateBy { it.asset }
        return rows.groupBy { it.modelFile to it.truth }
            .map { (key, group) ->
                val (file, truth) = key
                SummaryRow(
                    modelName = group.first().modelName,
                    modelFile = file,
                    sizeBytes = specByFile[file]?.sizeBytes ?: 0,
                    truth = truth,
                    windows = group.size,
                    rawCorrect = group.count { it.rawPrediction == truth },
                    smoothCorrect = group.count { it.smoothPrediction == truth },
                    avgLatencyMs = group.map { it.latencyMs }.average().toFloat(),
                )
            }
            .sortedWith(compareBy({ Models.indexOf(it.modelFile) }, { it.truth }))
    }

    @Synchronized
    fun toCsv(): String {
        val sb = StringBuilder()
        sb.append("waktu,model,berkas_model,aktivitas_sebenarnya,prediksi_mentah,prediksi_terhaluskan")
        for (label in Preprocess.LABELS) sb.append(",p_mentah_").append(label.lowercase().replace(' ', '_'))
        for (label in Preprocess.LABELS) sb.append(",p_terhaluskan_").append(label.lowercase().replace(' ', '_'))
        sb.append(",latensi_ms,acc_x_g,acc_y_g,acc_z_g\n")
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", java.util.Locale.US)
        for (r in rows) {
            sb.append(fmt.format(java.util.Date(r.timeMillis))).append(',')
                .append(r.modelName).append(',')
                .append(r.modelFile).append(',')
                .append(Preprocess.LABELS[r.truth]).append(',')
                .append(Preprocess.LABELS[r.rawPrediction]).append(',')
                .append(Preprocess.LABELS[r.smoothPrediction])
            for (p in r.rawProbs) sb.append(',').append(String.format(java.util.Locale.US, "%.6f", p))
            for (p in r.smoothProbs) sb.append(',').append(String.format(java.util.Locale.US, "%.6f", p))
            sb.append(',').append(String.format(java.util.Locale.US, "%.2f", r.latencyMs))
            sb.append(',').append(String.format(java.util.Locale.US, "%.4f", r.accX))
            sb.append(',').append(String.format(java.util.Locale.US, "%.4f", r.accY))
            sb.append(',').append(String.format(java.util.Locale.US, "%.4f", r.accZ))
            sb.append('\n')
        }
        return sb.toString()
    }
}
