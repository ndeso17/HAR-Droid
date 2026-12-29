package com.example.hartest

/**
 * Target jumlah jendela per sesi. Semua sesi harus lengkap tepat pada target
 * supaya hasil antar model bisa dibandingkan.
 */
object SessionTarget {
    const val DEFAULT = 20
    const val MIN = 1
    const val MAX = 500
    val PRESETS = listOf(10, 20, 30, 50)

    /** Teks kosong/0/negatif/bukan angka/>500 ditolak (null = tidak valid). */
    fun parse(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in MIN..MAX }

    /** Perkiraan durasi: jendela pertama 2,56 s, berikutnya tiap 1,28 s. */
    fun durationSeconds(target: Int): Double = 2.56 + (target - 1) * 1.28

    fun clampToRange(target: Int): Int = target.coerceIn(MIN, MAX)
}
