package com.example.hartest

/**
 * Penampung sampel 50 Hz. Mengeluarkan jendela 128 sampel, lalu menyisakan 64
 * sampel sehingga inferensi berikutnya terjadi setiap 64 sampel baru.
 */
class WindowBuffer(
    private val windowSamples: Int = Preprocess.WINDOW_SAMPLES,
    private val hopSamples: Int = Preprocess.HOP_SAMPLES,
) {
    private val buffer = ArrayDeque<FloatArray>()

    var windowCount = 0
        private set

    val buffered: Int get() = buffer.size

    /** Mengembalikan jendela datar 768 nilai bila sudah siap, atau null. */
    fun add(sample: FloatArray): FloatArray? {
        require(sample.size == Preprocess.CHANNELS) { "sampel harus 6 kanal" }
        buffer.addLast(sample)
        if (buffer.size < windowSamples) return null
        val out = FloatArray(windowSamples * Preprocess.CHANNELS)
        var i = 0
        for (s in buffer) {
            for (c in 0 until Preprocess.CHANNELS) out[i++] = s[c]
        }
        windowCount++
        repeat(hopSamples) { buffer.removeFirst() }
        return out
    }

    fun clear() {
        buffer.clear()
        windowCount = 0
    }
}
