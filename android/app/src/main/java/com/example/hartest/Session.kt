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
 *
 * [target] menghentikan pencatatan tepat pada jendela ke-target: sampel setelah
 * itu dibuang, jadi tidak ada jendela tambahan yang masuk ringkasan atau CSV.
 */
class PipelineState(
    val truth: Int,
    val target: Int = SessionTarget.DEFAULT,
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

    /** Jumlah jendela yang sudah dikirim ke [onWindow]; berhenti tepat di target. */
    var emitted = 0
        private set

    val recorded: Int get() = tracker.windows

    /** Sesi lengkap bila jumlah jendela tercatat sama persis dengan target. */
    val complete: Boolean get() = emitted == target

    fun reset() {
        resampler = SensorResampler(::accept)
        windows = WindowBuffer()
        smoothing.clear()
        tracker = SessionTracker(truth)
        emitted = 0
        onBuffered(0)
    }

    private fun accept(sample: FloatArray) {
        if (emitted >= target) return
        val window = windows.add(sample)
        if (window == null) {
            onBuffered(windows.buffered)
        } else {
            emitted++
            onWindow(window)
        }
    }
}

data class SessionRow(
    val timeMillis: Long,
    val sessionId: String,
    val modelName: String,
    val modelFile: String,
    val truth: Int,
    val target: Int,
    val windowNumber: Int,
    val rawPrediction: Int,
    val smoothPrediction: Int,
    val rawProbs: FloatArray,
    val smoothProbs: FloatArray,
    val latencyMs: Float,
    val accX: Float,
    val accY: Float,
    val accZ: Float,
)

/** Satu sesi yang sudah tercatat (lengkap atau tidak). */
data class SessionInfo(
    val sessionId: String,
    val modelName: String,
    val modelFile: String,
    val truth: Int,
    val target: Int,
    val windows: Int,
    val avgLatencyMs: Float,
) {
    val complete: Boolean get() = windows == target
}

data class SummaryRow(
    val modelName: String,
    val modelFile: String,
    val sizeBytes: Int,
    val truth: Int,
    val target: Int,
    val windows: Int,
    val rawCorrect: Int,
    val smoothCorrect: Int,
    val avgLatencyMs: Float,
) {
    fun rawPct(): Float = if (windows == 0) 0f else 100f * rawCorrect / windows

    fun smoothPct(): Float = if (windows == 0) 0f else 100f * smoothCorrect / windows
}

/** Status satu pasangan model+aktivitas pada daftar periksa protokol. */
enum class ChecklistStatus { BELUM, TIDAK_LENGKAP, LENGKAP }

data class ChecklistEntry(
    val modelName: String,
    val modelFile: String,
    val truth: Int,
    val status: ChecklistStatus,
    val windows: Int,
)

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

    /** Sesi terbentuk dari baris dengan id yang sama; lengkap bila jumlahnya = target. */
    @Synchronized
    fun sessions(): List<SessionInfo> = rows.groupBy { it.sessionId }.map { (id, group) ->
        val first = group.first()
        SessionInfo(
            sessionId = id,
            modelName = first.modelName,
            modelFile = first.modelFile,
            truth = first.truth,
            target = first.target,
            windows = group.size,
            avgLatencyMs = group.map { it.latencyMs }.average().toFloat(),
        )
    }

    @Synchronized
    fun completedIds(): Set<String> = sessions().filter { it.complete }.map { it.sessionId }.toSet()

    /**
     * Ringkasan hanya dari sesi lengkap pada [target] yang sama, supaya sesi 10
     * jendela tidak tercampur dengan sesi 50 jendela.
     */
    @Synchronized
    fun summaryFor(target: Int): List<SummaryRow> {
        val completeIds = completedIds()
        val specByFile = Models.all.associateBy { it.asset }
        return rows.filter { it.sessionId in completeIds && it.target == target }
            .groupBy { Triple(it.modelFile, it.truth, it.target) }
            .map { (key, group) ->
                val (file, truth, targetValue) = key
                SummaryRow(
                    modelName = group.first().modelName,
                    modelFile = file,
                    sizeBytes = specByFile[file]?.sizeBytes ?: 0,
                    truth = truth,
                    target = targetValue,
                    windows = group.size,
                    rawCorrect = group.count { it.rawPrediction == truth },
                    smoothCorrect = group.count { it.smoothPrediction == truth },
                    avgLatencyMs = group.map { it.latencyMs }.average().toFloat(),
                )
            }
            .sortedWith(compareBy({ Models.indexOf(it.modelFile) }, { it.truth }))
    }

    /** Daftar periksa 4 model x 6 aktivitas untuk [target] terpilih. */
    @Synchronized
    fun checklist(target: Int): List<ChecklistEntry> {
        val byModelTruth = rows.filter { it.target == target }.groupBy { it.modelFile to it.truth }
        return Models.all.flatMap { spec ->
            Preprocess.LABELS.indices.map { truth ->
                val group = byModelTruth[spec.asset to truth].orEmpty()
                val best = group.groupBy { it.sessionId }.values
                    .map { it.size }
                    .maxOrNull() ?: 0
                ChecklistEntry(
                    modelName = spec.name,
                    modelFile = spec.asset,
                    truth = truth,
                    status = when {
                        best == 0 -> ChecklistStatus.BELUM
                        best == target -> ChecklistStatus.LENGKAP
                        else -> ChecklistStatus.TIDAK_LENGKAP
                    },
                    windows = best,
                )
            }
        }
    }

    @Synchronized
    fun toCsv(): String {
        val completeIds = completedIds()
        val sb = StringBuilder()
        sb.append("waktu,id_sesi,model,berkas_model,aktivitas_sebenarnya,target_jendela,")
            .append("nomor_jendela,status_sesi,prediksi_mentah,prediksi_terhaluskan")
        for (label in Preprocess.LABELS) sb.append(",p_mentah_").append(label.lowercase().replace(' ', '_'))
        for (label in Preprocess.LABELS) sb.append(",p_terhaluskan_").append(label.lowercase().replace(' ', '_'))
        sb.append(",latensi_ms,acc_x_g,acc_y_g,acc_z_g\n")
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", java.util.Locale.US)
        for (r in rows) {
            sb.append(fmt.format(java.util.Date(r.timeMillis))).append(',')
                .append(r.sessionId).append(',')
                .append(r.modelName).append(',')
                .append(r.modelFile).append(',')
                .append(Preprocess.LABELS[r.truth]).append(',')
                .append(r.target).append(',')
                .append(r.windowNumber).append(',')
                .append(if (r.sessionId in completeIds) "lengkap" else "tidak_lengkap").append(',')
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
