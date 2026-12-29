package dev.s1tiuhn.hartest

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import androidx.core.content.FileProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

enum class Phase { IDLE, COUNTDOWN, RUNNING, FINISHED }

data class UiState(
    val model: ModelSpec = Models.all[0],
    val truth: Int = 0,
    val targetInput: String = SessionTarget.DEFAULT.toString(),
    val phase: Phase = Phase.IDLE,
    val countdownLeft: Int = 0,
    val status: String = "Pilih model, aktivitas, dan target jendela, lalu tekan Mulai.",
    val buffers: Int = 0,
    val windows: Int = 0,
    val raw: Int = -1,
    val smoothed: Int = -1,
    val probs: FloatArray = FloatArray(Preprocess.LABELS.size),
    val latencyMs: Float = 0f,
    val accelHz: Float = 0f,
    val gyroHz: Float = 0f,
    val acc: FloatArray = FloatArray(3),
    val sessionWindows: Int = 0,
    val sessionRawCorrect: Int = 0,
    val sessionSmoothCorrect: Int = 0,
    val sessionComplete: Boolean = false,
    val rows: Int = 0,
    val summary: List<SummaryRow> = emptyList(),
    val checklist: List<ChecklistEntry> = emptyList(),
    val error: String? = null,
) {
    val hasReading: Boolean get() = smoothed >= 0 || phase == Phase.COUNTDOWN

    /** Target jendela yang sah; null bila kolom isian tidak valid. */
    val target: Int? get() = SessionTarget.parse(targetInput)

    val targetValid: Boolean get() = target != null

    val durationSeconds: Double? get() = target?.let { SessionTarget.durationSeconds(it) }

    val running: Boolean get() = phase == Phase.RUNNING

    val busy: Boolean get() = phase == Phase.COUNTDOWN || phase == Phase.RUNNING

    val canStart: Boolean get() = targetValid && !busy

    /** Sisa waktu perkiraan sesi berjalan, dalam detik. */
    val remainingSeconds: Double
        get() {
            val t = target ?: return 0.0
            val left = (t - windows).coerceAtLeast(0)
            return left * Preprocess.HOP_SAMPLES / Preprocess.FS_HZ
        }
}

/**
 * Pemilik sensor, resampler, jendela, runner, dan hitungan sesi.
 * Semua callback sensor dan inferensi berjalan di satu HandlerThread.
 *
 * Alur satu sesi: hitung mundur [COUNTDOWN_SECONDS] detik (sensor hanya untuk
 * indikator orientasi, sampel tidak dicatat), lalu rekam dari buffer kosong
 * sampai tepat [SessionTarget] jendela dan berhenti sendiri.
 */
class HarController(context: Context) {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("har-test", Context.MODE_PRIVATE)
    private val _ui = MutableStateFlow(
        UiState(targetInput = readSavedTarget().toString()),
    )
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val thread = HandlerThread("har-sensor").apply { start() }
    private val handler = Handler(thread.looper)
    private val sensorManager = app.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val store = SessionStore()

    private var runner: ModelRunner? = null
    private var pipeline: PipelineState? = null
    private var listening = false
    private var runToken = 0
    private var sessionId = ""

    /** Sampel terakhir saat hitung mundur, hanya untuk indikator orientasi. */
    private val liveAcc = ArrayDeque<FloatArray>()

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val v = event.values
            when (event.sensor.type) {
                Sensor.TYPE_ACCELEROMETER -> {
                    val p = pipeline
                    if (p != null) {
                        p.resampler.addAccelerometer(event.timestamp, v[0], v[1], v[2])
                    } else if (_ui.value.phase == Phase.COUNTDOWN) {
                        liveAcc.addLast(floatArrayOf(Preprocess.accelToG(v[0]), Preprocess.accelToG(v[1]), Preprocess.accelToG(v[2])))
                        while (liveAcc.size > 50) liveAcc.removeFirst()
                        publishLiveAcc()
                    }
                }
                Sensor.TYPE_GYROSCOPE -> pipeline?.resampler?.addGyroscope(event.timestamp, v[0], v[1], v[2])
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun selectModel(spec: ModelSpec) = handler.post {
        if (_ui.value.busy || spec == _ui.value.model) return@post
        closeRunner()
        clearSessionState()
        _ui.update { it.copy(model = spec, status = "Model: ${spec.name}. Tekan Mulai.", error = null) }
    }

    fun selectTruth(truth: Int) = handler.post {
        if (_ui.value.busy || truth == _ui.value.truth) return@post
        closeRunner()
        clearSessionState()
        _ui.update { it.copy(truth = truth, status = "Aktivitas: ${Preprocess.LABELS[truth]}. Tekan Mulai.") }
    }

    /** Kolom custom: teks bebas; validasi dilakukan di UiState.target. */
    fun setTargetInput(text: String) = handler.post {
        if (_ui.value.busy) return@post
        val digits = text.filter { !it.isWhitespace() }.take(3)
        _ui.update { it.copy(targetInput = digits, status = targetStatus(digits), error = null) }
    }

    fun bumpTarget(delta: Int) = handler.post {
        val state = _ui.value
        if (state.busy) return@post
        val base = state.target ?: SessionTarget.DEFAULT
        val next = SessionTarget.clampToRange(base + delta).toString()
        _ui.update { it.copy(targetInput = next, status = targetStatus(next), error = null) }
    }

    private fun targetStatus(text: String): String {
        val target = SessionTarget.parse(text)
        return if (target == null) {
            "Target harus angka 1 sampai ${SessionTarget.MAX} jendela."
        } else {
            "Target ${target} jendela (${String.format(java.util.Locale.US, "%.2f", SessionTarget.durationSeconds(target))} detik)."
        }
    }

    fun start() = handler.post {
        val state = _ui.value
        if (state.busy) return@post
        val target = state.target
        if (target == null) {
            _ui.update { it.copy(status = "Target tidak valid", error = targetStatus(state.targetInput)) }
            return@post
        }
        saveTarget(target)
        if (runner == null) {
            _ui.update { it.copy(status = "Memuat ${state.model.name}…", error = null) }
            runner = try {
                ModelRunner.open(app, state.model)
            } catch (t: Throwable) {
                _ui.update { it.copy(status = "Gagal memuat ${state.model.name}", error = t.message ?: t.toString()) }
                return@post
            }
        }
        val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val gyro = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        if (accel == null || gyro == null) {
            _ui.update { it.copy(status = "Sensor tidak tersedia", error = "Akselerometer/giroskop tidak ada di perangkat ini.") }
            closeRunner()
            return@post
        }

        pipeline = null
        liveAcc.clear()
        sessionId = "${System.currentTimeMillis()}"
        showSessionCounters()
        val accelOk = sensorManager.registerListener(listener, accel, Preprocess.SENSOR_DELAY_US, handler)
        val gyroOk = sensorManager.registerListener(listener, gyro, Preprocess.SENSOR_DELAY_US, handler)
        listening = accelOk && gyroOk
        if (!listening) {
            sensorManager.unregisterListener(listener)
            closeRunner()
            _ui.update { it.copy(status = "Gagal", error = "Registrasi sensor gagal.") }
            return@post
        }
        val token = ++runToken
        _ui.update {
            it.copy(
                phase = Phase.COUNTDOWN,
                countdownLeft = COUNTDOWN_SECONDS,
                status = "Siapkan HP di pinggang. Mulai merekam dalam $COUNTDOWN_SECONDS detik.",
                error = null,
            )
        }
        scheduleCountdown(token)
    }

    fun stop() = handler.post { stopInternal(userStopped = true) }

    /**
     * Reset sesi saat berjalan membuat resampler/jendela/penghalusan baru tanpa
     * melepas listener, jadi sesi lanjut dengan buffer kosong dan tidak macet.
     */
    fun resetSession() = handler.post {
        if (_ui.value.running) {
            pipeline?.reset()
            showSessionCounters()
            _ui.update { it.copy(status = "Jendela 0 dari ${_ui.value.target}") }
        } else {
            clearSessionState()
            _ui.update { it.copy(status = "Sesi direset. Tekan Mulai.") }
        }
    }

    fun resetSummary() = handler.post {
        store.clear()
        publishStore()
    }

    fun shutdown() {
        handler.post { stopInternal(userStopped = false) }
        thread.quitSafely()
    }

    /** Menulis CSV ke cache lalu mengembalikan Uri untuk dibagikan. */
    fun exportCsv(): Uri? {
        val csv = store.toCsv()
        val dir = File(app.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "har_${System.currentTimeMillis()}.csv")
        file.writeText(csv)
        return FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
    }

    private fun scheduleCountdown(token: Int) {
        handler.postDelayed({
            if (token != runToken || _ui.value.phase != Phase.COUNTDOWN) return@postDelayed
            val left = _ui.value.countdownLeft - 1
            if (left > 0) {
                _ui.update { it.copy(countdownLeft = left, status = "Mulai merekam dalam $left detik.") }
                scheduleCountdown(token)
            } else {
                beginRecording(token)
            }
        }, 1000L)
    }

    private fun beginRecording(token: Int) {
        if (token != runToken) return
        val state = _ui.value
        val target = state.target ?: return
        pipeline = PipelineState(state.truth, target, ::onWindow, ::onBuffered)
        showSessionCounters()
        _ui.update {
            it.copy(
                phase = Phase.RUNNING,
                countdownLeft = 0,
                status = "Merekam: jendela 0 dari $target",
            )
        }
    }

    private fun publishLiveAcc() {
        if (liveAcc.isEmpty()) return
        var x = 0f
        var y = 0f
        var z = 0f
        for (s in liveAcc) {
            x += s[0]
            y += s[1]
            z += s[2]
        }
        val n = liveAcc.size.toFloat()
        _ui.update {
            if (it.phase == Phase.COUNTDOWN) it.copy(acc = floatArrayOf(x / n, y / n, z / n)) else it
        }
    }

    private fun onBuffered(count: Int) {
        _ui.update {
            it.copy(
                buffers = count,
                status = if (it.phase == Phase.RUNNING) {
                    "Merekam: jendela ${it.windows} dari ${it.target} (${count}/${Preprocess.WINDOW_SAMPLES} sampel)"
                } else {
                    it.status
                },
            )
        }
    }

    private fun onWindow(window: FloatArray) {
        val pipeline = pipeline ?: return
        val runner = runner ?: return
        if (pipeline.recorded >= pipeline.target) return
        val result = try {
            runner.infer(Preprocess.normalize(window))
        } catch (t: Throwable) {
            _ui.update { it.copy(error = "Inferensi gagal: ${t.message}") }
            stopInternal(userStopped = true)
            return
        }
        val smoothedProbs = pipeline.smoothing.add(result.probs)
        val raw = Preprocess.argmax(result.probs)
        val smoothed = Preprocess.argmax(smoothedProbs)
        pipeline.tracker.record(raw, smoothed)

        val accX = channelMean(window, 0)
        val accY = channelMean(window, 1)
        val accZ = channelMean(window, 2)
        store.add(
            SessionRow(
                timeMillis = System.currentTimeMillis(),
                sessionId = sessionId,
                modelName = runner.spec.name,
                modelFile = runner.spec.asset,
                truth = pipeline.tracker.truth,
                target = pipeline.target,
                windowNumber = pipeline.recorded,
                rawPrediction = raw,
                smoothPrediction = smoothed,
                rawProbs = result.probs.copyOf(),
                smoothProbs = smoothedProbs,
                latencyMs = result.latencyMs,
                accX = accX,
                accY = accY,
                accZ = accZ,
            ),
        )
        val recorded = pipeline.recorded
        val target = pipeline.target
        val done = recorded >= target
        _ui.update {
            it.copy(
                buffers = pipeline.windows.buffered,
                windows = recorded,
                raw = raw,
                smoothed = smoothed,
                probs = smoothedProbs,
                latencyMs = result.latencyMs,
                acc = floatArrayOf(accX, accY, accZ),
                accelHz = pipeline.resampler.accelHz(),
                gyroHz = pipeline.resampler.gyroHz(),
                status = if (done) "Sesi lengkap: $recorded dari $target jendela" else "Jendela $recorded dari $target",
                sessionWindows = pipeline.tracker.windows,
                sessionRawCorrect = pipeline.tracker.rawCorrect,
                sessionSmoothCorrect = pipeline.tracker.smoothCorrect,
                sessionComplete = pipeline.complete,
            )
        }
        publishStore()
        if (done) finishSession()
    }

    private fun finishSession() {
        ++runToken
        unregister()
        val target = pipeline?.target ?: 0
        val recorded = pipeline?.recorded ?: 0
        pipeline = null
        closeRunner()
        _ui.update {
            it.copy(
                phase = Phase.FINISHED,
                countdownLeft = 0,
                sessionComplete = recorded == target && target > 0,
                status = "Sesi lengkap: $recorded dari $target jendela. Ganti model untuk sesi berikutnya.",
            )
        }
    }

    private fun channelMean(window: FloatArray, channel: Int): Float {
        var sum = 0f
        var n = 0
        var i = channel
        while (i < window.size) {
            sum += window[i]
            n++
            i += Preprocess.CHANNELS
        }
        return if (n == 0) 0f else sum / n
    }

    private fun showSessionCounters() {
        _ui.update {
            it.copy(
                buffers = 0,
                windows = 0,
                raw = -1,
                smoothed = -1,
                probs = FloatArray(Preprocess.LABELS.size),
                latencyMs = 0f,
                accelHz = 0f,
                gyroHz = 0f,
                acc = FloatArray(3),
                sessionWindows = 0,
                sessionRawCorrect = 0,
                sessionSmoothCorrect = 0,
                sessionComplete = false,
            )
        }
    }

    private fun publishStore() {
        val target = _ui.value.target ?: SessionTarget.DEFAULT
        _ui.update {
            it.copy(
                rows = store.count(),
                summary = store.summaryFor(target),
                checklist = store.checklist(target),
            )
        }
    }

    private fun clearSessionState() {
        pipeline = null
        liveAcc.clear()
        showSessionCounters()
        _ui.update { it.copy(phase = Phase.IDLE) }
    }

    private fun unregister() {
        if (listening) {
            sensorManager.unregisterListener(listener)
            listening = false
        }
    }

    private fun stopInternal(userStopped: Boolean) {
        ++runToken
        val state = _ui.value
        val recorded = pipeline?.recorded ?: 0
        val target = pipeline?.target ?: (state.target ?: SessionTarget.DEFAULT)
        unregister()
        pipeline = null
        liveAcc.clear()
        closeRunner()
        publishStore()
        if (state.phase == Phase.COUNTDOWN || state.phase == Phase.RUNNING) {
            _ui.update {
                it.copy(
                    phase = Phase.FINISHED,
                    countdownLeft = 0,
                    sessionComplete = recorded == target && recorded > 0,
                    status = when {
                        state.phase == Phase.COUNTDOWN -> "Dibatalkan sebelum merekam. Tekan Mulai lagi."
                        recorded == 0 -> "Dibatalkan, belum ada jendela tercatat."
                        userStopped && recorded < target -> "Sesi tidak lengkap: $recorded dari $target jendela."
                        else -> "Berhenti setelah $recorded jendela."
                    },
                )
            }
        }
    }

    private fun readSavedTarget(): Int =
        prefs.getInt(KEY_TARGET, SessionTarget.DEFAULT).let { SessionTarget.clampToRange(it) }

    private fun saveTarget(target: Int) = prefs.edit().putInt(KEY_TARGET, target).apply()

    private fun closeRunner() {
        runner?.close()
        runner = null
    }

    companion object {
        const val COUNTDOWN_SECONDS = 5
        private const val KEY_TARGET = "target_jendela"
    }
}
