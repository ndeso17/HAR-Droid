package com.example.hartest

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

data class UiState(
    val model: ModelSpec = Models.all[0],
    val truth: Int = 0,
    val running: Boolean = false,
    val status: String = "Pilih model dan aktivitas, lalu tekan Mulai.",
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
    val rows: Int = 0,
    val summary: List<SummaryRow> = emptyList(),
    val error: String? = null,
) {
    val hasReading: Boolean get() = smoothed >= 0
}

/**
 * Pemilik sensor, resampler, jendela, runner, dan hitungan sesi.
 * Semua callback sensor dan inferensi berjalan di satu HandlerThread.
 */
class HarController(context: Context) {

    private val app = context.applicationContext
    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val thread = HandlerThread("har-sensor").apply { start() }
    private val handler = Handler(thread.looper)
    private val sensorManager = app.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val store = SessionStore()

    private var runner: ModelRunner? = null
    private var pipeline: PipelineState? = null
    private var listening = false

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val resampler = pipeline?.resampler ?: return
            val v = event.values
            when (event.sensor.type) {
                Sensor.TYPE_ACCELEROMETER -> resampler.addAccelerometer(event.timestamp, v[0], v[1], v[2])
                Sensor.TYPE_GYROSCOPE -> resampler.addGyroscope(event.timestamp, v[0], v[1], v[2])
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun selectModel(spec: ModelSpec) = handler.post {
        if (_ui.value.running || spec == _ui.value.model) return@post
        closeRunner()
        clearSessionState()
        _ui.update { it.copy(model = spec, status = "Model: ${spec.name}. Tekan Mulai.", error = null) }
    }

    fun selectTruth(truth: Int) = handler.post {
        if (_ui.value.running || truth == _ui.value.truth) return@post
        closeRunner()
        clearSessionState()
        _ui.update { it.copy(truth = truth, status = "Aktivitas: ${Preprocess.LABELS[truth]}. Tekan Mulai.") }
    }

    fun start() = handler.post {
        val state = _ui.value
        if (state.running) return@post
        if (runner == null) {
            _ui.update { it.copy(status = "Memuat ${state.model.name}…", error = null) }
            runner = try {
                ModelRunner.open(app, state.model)
            } catch (t: Throwable) {
                _ui.update {
                    it.copy(status = "Gagal memuat ${state.model.name}", error = t.message ?: t.toString())
                }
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

        pipeline = PipelineState(state.truth, ::onWindow, ::onBuffered)
        showSessionCounters()
        val accelOk = sensorManager.registerListener(listener, accel, Preprocess.SENSOR_DELAY_US, handler)
        val gyroOk = sensorManager.registerListener(listener, gyro, Preprocess.SENSOR_DELAY_US, handler)
        listening = accelOk && gyroOk
        if (!listening) {
            sensorManager.unregisterListener(listener)
            pipeline = null
            closeRunner()
            _ui.update { it.copy(status = "Gagal", error = "Registrasi sensor gagal.") }
            return@post
        }
        _ui.update {
            it.copy(
                running = true,
                status = "Mengumpulkan 0/${Preprocess.WINDOW_SAMPLES} sampel",
                error = null,
            )
        }
    }

    fun stop() = handler.post { stopInternal() }

    /**
     * Reset sesi saat berjalan membuat resampler/jendela/penghalusan baru tanpa
     * melepas listener, jadi sesi lanjut dengan buffer kosong dan tidak macet.
     */
    fun resetSession() = handler.post {
        if (_ui.value.running) {
            pipeline?.reset()
            showSessionCounters()
            _ui.update { it.copy(status = "Mengumpulkan 0/${Preprocess.WINDOW_SAMPLES} sampel") }
        } else {
            clearSessionState()
            _ui.update { it.copy(status = "Sesi direset. Tekan Mulai.") }
        }
    }

    fun resetSummary() = handler.post {
        store.clear()
        _ui.update { it.copy(rows = 0, summary = emptyList()) }
    }

    fun shutdown() {
        handler.post { stopInternal() }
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

    private fun onBuffered(count: Int) {
        _ui.update { it.copy(buffers = count, status = "Mengumpulkan $count/${Preprocess.WINDOW_SAMPLES} sampel") }
    }

    private fun onWindow(window: FloatArray) {
        val pipeline = pipeline ?: return
        val runner = runner ?: return
        val result = try {
            runner.infer(Preprocess.normalize(window))
        } catch (t: Throwable) {
            _ui.update { it.copy(error = "Inferensi gagal: ${t.message}", running = false) }
            stopInternal()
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
                modelName = runner.spec.name,
                modelFile = runner.spec.asset,
                truth = pipeline.tracker.truth,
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
        val n = pipeline.windows.windowCount
        _ui.update {
            it.copy(
                buffers = pipeline.windows.buffered,
                windows = n,
                raw = raw,
                smoothed = smoothed,
                probs = smoothedProbs,
                latencyMs = result.latencyMs,
                acc = floatArrayOf(accX, accY, accZ),
                accelHz = pipeline.resampler.accelHz(),
                gyroHz = pipeline.resampler.gyroHz(),
                status = "Berjalan, jendela ke-$n",
                sessionWindows = pipeline.tracker.windows,
                sessionRawCorrect = pipeline.tracker.rawCorrect,
                sessionSmoothCorrect = pipeline.tracker.smoothCorrect,
                rows = store.count(),
                summary = store.summary(),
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
            )
        }
    }

    private fun clearSessionState() {
        pipeline = null
        showSessionCounters()
    }

    private fun stopInternal() {
        if (listening) {
            sensorManager.unregisterListener(listener)
            listening = false
        }
        pipeline = null
        val done = _ui.value.windows
        closeRunner()
        if (_ui.value.running) {
            _ui.update {
                it.copy(
                    running = false,
                    status = if (done > 0) "Dihentikan setelah $done jendela" else "Dihentikan",
                )
            }
        }
    }

    private fun closeRunner() {
        runner?.close()
        runner = null
    }
}
