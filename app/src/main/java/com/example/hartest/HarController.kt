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
    val buffered: Int = 0,
    val windows: Int = 0,
    val raw: Int = -1,
    val smoothed: Int = -1,
    val probs: FloatArray = FloatArray(Preprocess.LABELS.size),
    val latencyMs: Float = 0f,
    val accelHz: Float = 0f,
    val gyroHz: Float = 0f,
    val acc: FloatArray = FloatArray(3),
    val sessionWindows: Int = 0,
    val sessionCorrect: Int = 0,
    val rows: Int = 0,
    val summary: List<SummaryRow> = emptyList(),
    val error: String? = null,
)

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
    private var resampler: SensorResampler? = null
    private var windows = WindowBuffer()
    private val smoothing = SmoothingHistory()
    private var tracker: SessionTracker? = null
    private var listening = false

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val r = resampler ?: return
            val v = event.values
            when (event.sensor.type) {
                Sensor.TYPE_ACCELEROMETER -> r.addAccelerometer(event.timestamp, v[0], v[1], v[2])
                Sensor.TYPE_GYROSCOPE -> r.addGyroscope(event.timestamp, v[0], v[1], v[2])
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

        clearSessionState()
        resampler = SensorResampler(::onSample)
        val accelOk = sensorManager.registerListener(listener, accel, Preprocess.SENSOR_DELAY_US, handler)
        val gyroOk = sensorManager.registerListener(listener, gyro, Preprocess.SENSOR_DELAY_US, handler)
        listening = accelOk && gyroOk
        if (!listening) {
            sensorManager.unregisterListener(listener)
            resampler = null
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

    fun resetSession() = handler.post {
        val running = _ui.value.running
        clearSessionState()
        _ui.update {
            it.copy(
                status = if (running) "Mengumpulkan 0/${Preprocess.WINDOW_SAMPLES} sampel" else "Sesi direset. Tekan Mulai.",
            )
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

    private fun onSample(sample: FloatArray) {
        val window = windows.add(sample)
        if (window == null) {
            val n = windows.buffered
            _ui.update { it.copy(buffered = n, status = "Mengumpulkan $n/${Preprocess.WINDOW_SAMPLES} sampel") }
            return
        }
        val runner = runner ?: return
        val result = try {
            runner.infer(Preprocess.normalize(window))
        } catch (t: Throwable) {
            _ui.update { it.copy(error = "Inferensi gagal: ${t.message}", running = false) }
            stopInternal()
            return
        }
        val smoothedProbs = smoothing.add(result.probs)
        val raw = Preprocess.argmax(result.probs)
        val smoothed = Preprocess.argmax(smoothedProbs)
        val tracker = tracker ?: return
        tracker.record(smoothed)

        val accX = channelMean(window, 0)
        val accY = channelMean(window, 1)
        val accZ = channelMean(window, 2)
        store.add(
            SessionRow(
                timeMillis = System.currentTimeMillis(),
                modelName = runner.spec.name,
                modelFile = runner.spec.asset,
                truth = tracker.truth,
                rawPrediction = raw,
                smoothPrediction = smoothed,
                probs = smoothedProbs,
                latencyMs = result.latencyMs,
                accX = accX,
                accY = accY,
                accZ = accZ,
            ),
        )
        val n = windows.windowCount
        _ui.update {
            it.copy(
                buffered = windows.buffered,
                windows = n,
                raw = raw,
                smoothed = smoothed,
                probs = smoothedProbs,
                latencyMs = result.latencyMs,
                acc = floatArrayOf(accX, accY, accZ),
                accelHz = resampler?.accelHz() ?: 0f,
                gyroHz = resampler?.gyroHz() ?: 0f,
                status = "Berjalan, jendela ke-$n",
                sessionWindows = tracker.windows,
                sessionCorrect = tracker.correct,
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

    private fun clearSessionState() {
        windows = WindowBuffer()
        smoothing.clear()
        tracker = SessionTracker(_ui.value.truth)
        resampler = null
        _ui.update {
            it.copy(
                buffered = 0,
                windows = 0,
                raw = -1,
                smoothed = -1,
                probs = FloatArray(Preprocess.LABELS.size),
                latencyMs = 0f,
                accelHz = 0f,
                gyroHz = 0f,
                acc = FloatArray(3),
                sessionWindows = 0,
                sessionCorrect = 0,
            )
        }
    }

    private fun stopInternal() {
        if (listening) {
            sensorManager.unregisterListener(listener)
            listening = false
        }
        resampler = null
        val done = windows.windowCount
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
