package com.example.hartest

import org.junit.Assert.assertEquals
import org.junit.Test

class OrientationTest {

    private val standing = 4
    private val walking = 0
    private val lying = 5
    private val sitting = 3

    @Test
    fun `acc_x negatif besar pada aktivitas tegak berstatus merah`() {
        assertEquals(
            Orientation.Level.WRONG,
            Orientation.evaluate(standing, accX = -0.79f, accZ = 0.61f, hasReading = true),
        )
        assertEquals(
            Orientation.Level.WRONG,
            Orientation.evaluate(walking, accX = -0.98f, accZ = 0.02f, hasReading = true),
        )
    }

    @Test
    fun `acc_x mendekati plus satu dengan acc_z kecil berstatus hijau`() {
        assertEquals(
            Orientation.Level.READY,
            Orientation.evaluate(standing, accX = 1.00f, accZ = -0.03f, hasReading = true),
        )
        assertEquals(
            Orientation.Level.READY,
            Orientation.evaluate(standing, accX = 0.80f, accZ = 0.35f, hasReading = true),
        )
        // acc_x sedikit lebih kecil dari +1 tapi masih siap
        assertEquals(
            Orientation.Level.READY,
            Orientation.evaluate(walking, accX = 0.86f, accZ = -0.20f, hasReading = true),
        )
    }

    @Test
    fun `nilai antara berstatus kuning`() {
        assertEquals(
            Orientation.Level.NOT_UPRIGHT,
            Orientation.evaluate(standing, accX = 0.70f, accZ = 0.10f, hasReading = true),
        )
        assertEquals(
            Orientation.Level.NOT_UPRIGHT,
            Orientation.evaluate(standing, accX = 0.90f, accZ = 0.45f, hasReading = true),
        )
        assertEquals(
            Orientation.Level.NOT_UPRIGHT,
            Orientation.evaluate(standing, accX = 0.60f, accZ = 0.00f, hasReading = true),
        )
        assertEquals(
            Orientation.Level.NOT_UPRIGHT,
            Orientation.evaluate(standing, accX = 0.90f, accZ = 0.56f, hasReading = true),
        )
    }

    @Test
    fun `aktivitas tidak tegak tidak pernah merah`() {
        assertEquals(
            Orientation.Level.NEUTRAL,
            Orientation.evaluate(lying, accX = -0.20f, accZ = 0.95f, hasReading = true),
        )
        assertEquals(
            Orientation.Level.NEUTRAL,
            Orientation.evaluate(sitting, accX = 0.10f, accZ = 0.90f, hasReading = true),
        )
    }

    @Test
    fun `belum ada data berarti netral`() {
        assertEquals(
            Orientation.Level.NEUTRAL,
            Orientation.evaluate(standing, accX = 0f, accZ = 0f, hasReading = false),
        )
    }
}
