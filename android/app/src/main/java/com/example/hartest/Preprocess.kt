package com.example.hartest

/**
 * Spesifikasi sinyal dan praproses. Sama persis untuk keempat model.
 */
object Preprocess {
    const val FS_HZ = 50.0
    const val PERIOD_NS = 20_000_000L          // 50 Hz
    const val SENSOR_DELAY_US = 20_000         // target 50 Hz saat registrasi
    const val WINDOW_SAMPLES = 128             // 2,56 detik
    const val HOP_SAMPLES = 64
    const val CHANNELS = 6
    const val GRAVITY = 9.80665f

    val LABELS = listOf("Berjalan", "Naik tangga", "Turun tangga", "Duduk", "Berdiri", "Berbaring")

    /** Aktivitas yang dianggap tegak, untuk peringatan orientasi. */
    val UPRIGHT = setOf(0, 1, 2, 4)

    private val MEAN = floatArrayOf(
        0.8035113215446472f, 0.033922240138053894f, 0.0872843936085701f,
        -0.0019747333135455847f, -0.0003344642755109817f, 0.0009364664438180625f,
    )
    private val STD = floatArrayOf(
        0.41742372512817383f, 0.3993922173976898f, 0.3473542630672455f,
        0.41259369254112244f, 0.38717854022979736f, 0.2598133683204651f,
    )

    fun accelToG(metersPerSecondSquared: Float): Float = metersPerSecondSquared / GRAVITY

    /**
     * Normalisasi per kanal pada jendela mentah (768 nilai, 6 kanal per sampel).
     * Akselerometer sudah dalam g, giroskop dalam rad/s.
     */
    fun normalize(window: FloatArray): FloatArray {
        require(window.size % CHANNELS == 0) { "jumlah nilai harus kelipatan $CHANNELS, dapat ${window.size}" }
        val out = FloatArray(window.size)
        for (i in window.indices) {
            val c = i % CHANNELS
            out[i] = (window[i] - MEAN[c]) / STD[c]
        }
        return out
    }

    fun argmax(values: FloatArray): Int {
        var best = 0
        for (i in 1 until values.size) if (values[i] > values[best]) best = i
        return best
    }
}
