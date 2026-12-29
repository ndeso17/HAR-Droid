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
    var correct = 0
        private set

    fun record(prediction: Int) {
        windows++
        if (prediction == truth) correct++
    }

    val accuracyPct: Float get() = if (windows == 0) 0f else 100f * correct / windows
}

data class SessionRow(
    val timeMillis: Long,
    val modelName: String,
    val modelFile: String,
    val truth: Int,
    val rawPrediction: Int,
    val smoothPrediction: Int,
    val probs: FloatArray,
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
    val correct: Int,
    val avgLatencyMs: Float,
) {
    val accuracyPct: Float get() = if (windows == 0) 0f else 100f * correct / windows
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
                    correct = group.count { it.smoothPrediction == truth },
                    avgLatencyMs = group.map { it.latencyMs }.average().toFloat(),
                )
            }
            .sortedWith(compareBy({ it.modelName }, { it.truth }))
    }

    @Synchronized
    fun toCsv(): String {
        val sb = StringBuilder()
        sb.append("waktu,model,berkas_model,aktivitas_sebenarnya,prediksi_mentah,prediksi_terhaluskan")
        for (label in Preprocess.LABELS) sb.append(",p_").append(label.lowercase().replace(' ', '_'))
        sb.append(",latensi_ms,acc_x_g,acc_y_g,acc_z_g\n")
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", java.util.Locale.US)
        for (r in rows) {
            sb.append(fmt.format(java.util.Date(r.timeMillis))).append(',')
                .append(r.modelName).append(',')
                .append(r.modelFile).append(',')
                .append(Preprocess.LABELS[r.truth]).append(',')
                .append(Preprocess.LABELS[r.rawPrediction]).append(',')
                .append(Preprocess.LABELS[r.smoothPrediction])
            for (p in r.probs) sb.append(',').append(String.format(java.util.Locale.US, "%.6f", p))
            sb.append(',').append(String.format(java.util.Locale.US, "%.2f", r.latencyMs))
            sb.append(',').append(String.format(java.util.Locale.US, "%.4f", r.accX))
            sb.append(',').append(String.format(java.util.Locale.US, "%.4f", r.accY))
            sb.append(',').append(String.format(java.util.Locale.US, "%.4f", r.accZ))
            sb.append('\n')
        }
        return sb.toString()
    }
}
