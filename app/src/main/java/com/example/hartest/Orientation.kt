package com.example.hartest

import kotlin.math.abs

/**
 * Status orientasi HP untuk aktivitas tegak. Syarat utama: acc_x mendekati
 * +1 g (bukan nilai mutlaknya), jadi acc_x negatif besar tetap merah.
 */
object Orientation {
    enum class Level {
        /** Belum ada data jendela, atau aktivitas tidak tegak (Duduk, Berbaring). */
        NEUTRAL,
        READY,
        NOT_UPRIGHT,
        WRONG,
    }

    fun evaluate(truth: Int, accX: Float, accZ: Float, hasReading: Boolean): Level {
        if (!hasReading) return Level.NEUTRAL
        if (truth !in Preprocess.UPRIGHT) return Level.NEUTRAL
        if (accX < 0.60f) return Level.WRONG
        if (accX >= 0.80f && abs(accZ) <= 0.35f) return Level.READY
        return Level.NOT_UPRIGHT
    }
}
