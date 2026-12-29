package com.example.hartest

/**
 * Resampling dua sensor ke kisi waktu seragam 50 Hz memakai timestamp event
 * (nanodetik), bukan urutan callback. Interpolasi linear per kanal.
 *
 * ponytail: celah data > ~0,5 detik tetap diinterpolasi linear (akan tampak
 * sebagai garis lurus). Ganti dengan pemutus jendela bila dropout umum terjadi.
 */
class SensorResampler(
    private val onSample: (FloatArray) -> Unit,
) {
    private class S(val ts: Long, val x: Float, val y: Float, val z: Float)

    private val acc = ArrayDeque<S>()
    private val gyr = ArrayDeque<S>()

    private var startNs = Long.MIN_VALUE
    private var nextNs = 0L

    private var accEvents = 0
    private var accFirstNs = 0L
    private var accLastNs = 0L
    private var gyrEvents = 0
    private var gyrFirstNs = 0L
    private var gyrLastNs = 0L

    fun addAccelerometer(tsNs: Long, xMps2: Float, yMps2: Float, zMps2: Float) {
        accEvents++
        if (accFirstNs == 0L) accFirstNs = tsNs
        accLastNs = tsNs
        push(acc, S(tsNs, Preprocess.accelToG(xMps2), Preprocess.accelToG(yMps2), Preprocess.accelToG(zMps2)))
        pump()
    }

    fun addGyroscope(tsNs: Long, xRad: Float, yRad: Float, zRad: Float) {
        gyrEvents++
        if (gyrFirstNs == 0L) gyrFirstNs = tsNs
        gyrLastNs = tsNs
        push(gyr, S(tsNs, xRad, yRad, zRad))
        pump()
    }

    fun accelHz(): Float = rateOf(accEvents, accFirstNs, accLastNs)

    fun gyroHz(): Float = rateOf(gyrEvents, gyrFirstNs, gyrLastNs)

    private fun rateOf(events: Int, firstNs: Long, lastNs: Long): Float {
        if (events < 2 || lastNs <= firstNs) return 0f
        return (events - 1) * 1e9f / (lastNs - firstNs)
    }

    private fun push(q: ArrayDeque<S>, s: S) {
        if (q.isNotEmpty() && s.ts <= q.last().ts) return // timestamp mundur: abaikan
        q.addLast(s)
        while (q.size > 256) q.removeFirst()
    }

    private fun pump() {
        if (acc.isEmpty() || gyr.isEmpty()) return
        if (startNs == Long.MIN_VALUE) {
            startNs = maxOf(acc.first().ts, gyr.first().ts)
            nextNs = startNs
        }
        val limit = minOf(acc.last().ts, gyr.last().ts)
        while (nextNs <= limit) {
            val a = interpolate(acc, nextNs) ?: break
            val g = interpolate(gyr, nextNs) ?: break
            onSample(floatArrayOf(a[0], a[1], a[2], g[0], g[1], g[2]))
            nextNs += Preprocess.PERIOD_NS
            trim(acc)
            trim(gyr)
        }
    }

    private fun trim(q: ArrayDeque<S>) {
        while (q.size > 2 && q[1].ts <= nextNs) q.removeFirst()
    }

    private fun interpolate(q: ArrayDeque<S>, t: Long): FloatArray? {
        if (q.isEmpty() || t < q.first().ts) return null
        var prev = q.first()
        for (s in q) {
            if (s.ts == t) return floatArrayOf(s.x, s.y, s.z)
            if (s.ts > t) {
                val span = (s.ts - prev.ts).toFloat()
                if (span <= 0f) return floatArrayOf(prev.x, prev.y, prev.z)
                val f = (t - prev.ts) / span
                return floatArrayOf(
                    prev.x + (s.x - prev.x) * f,
                    prev.y + (s.y - prev.y) * f,
                    prev.z + (s.z - prev.z) * f,
                )
            }
            prev = s
        }
        return null // t melewati sampel terakhir
    }
}
