package dev.s1tiuhn.hartest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorResamplerTest {

    @Test
    fun `resampling ke kisi 50 Hz dengan interpolasi linear`() {
        val emitted = mutableListOf<FloatArray>()
        val resampler = SensorResampler { values -> emitted += values }

        // Satu detik data tidak beraturan: akselerometer 100 Hz, giroskop 20 Hz.
        // Nilai tiap kanal = waktu dalam ms, jadi hasil di kisi 50 Hz harus sama
        // dengan waktu kisi tersebut.
        for (i in 0..100) {
            val ts = i * 10_000_000L
            val v = ts / 1_000_000f
            resampler.addAccelerometer(ts, v * Preprocess.GRAVITY, 0f, 0f)
            if (i % 5 == 0) resampler.addGyroscope(ts, v, 0f, 0f)
        }

        assertTrue("jumlah sampel keluar ${emitted.size}", emitted.size >= 40)
        for ((k, values) in emitted.withIndex()) {
            val tMs = k * 20f
            assertEquals(tMs, values[0], 5e-3f) // acc_x setelah m/s^2 -> g
            assertEquals(tMs, values[3], 5e-3f) // gyro_x dalam rad/s
        }
    }

    @Test
    fun `pasangan sensor dicocokkan lewat timestamp bukan urutan callback`() {
        val emitted = mutableListOf<FloatArray>()
        val resampler = SensorResampler { values -> emitted += values }

        // Semua callback akselerometer dikirim dulu, baru giroskop, dan giroskop
        // memakai timestamp sendiri. Nilai di kisi 50 Hz harus tetap sepasang
        // menurut waktu: acc_x = 2k, gyro_x = -k pada t = k * 20 ms.
        for (i in 0..60) resampler.addAccelerometer(i * 10_000_000L, i * Preprocess.GRAVITY, 0f, 0f)
        for (i in 0..20) resampler.addGyroscope(i * 20_000_000L, -i * 1f, 0f, 0f)

        assertTrue(emitted.isNotEmpty())
        for ((k, values) in emitted.withIndex()) {
            assertEquals(k * 2f, values[0], 5e-3f)
            assertEquals(-k * 1f, values[3], 5e-3f)
        }
    }
}
