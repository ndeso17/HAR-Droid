package com.example.hartest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionTargetTest {

    @Test
    fun `nilai valid diterima`() {
        assertEquals(1, SessionTarget.parse("1"))
        assertEquals(20, SessionTarget.parse("20"))
        assertEquals(500, SessionTarget.parse("500"))
        assertEquals(75, SessionTarget.parse(" 75 "))
        assertEquals(SessionTarget.DEFAULT, 20)
    }

    @Test
    fun `nilai tidak valid ditolak`() {
        assertNull(SessionTarget.parse(""))
        assertNull(SessionTarget.parse("   "))
        assertNull(SessionTarget.parse("0"))
        assertNull(SessionTarget.parse("-5"))
        assertNull(SessionTarget.parse("501"))
        assertNull(SessionTarget.parse("abc"))
        assertNull(SessionTarget.parse("2o"))
        assertNull(SessionTarget.parse("1.5"))
    }

    @Test
    fun `perkiraan durasi mengikuti rumus 2,56 + (target-1) x 1,28`() {
        assertEquals(2.56, SessionTarget.durationSeconds(1), 1e-9)
        assertEquals(14.08, SessionTarget.durationSeconds(10), 1e-9)
        assertEquals(26.88, SessionTarget.durationSeconds(20), 1e-9)
        assertEquals(2.56 + 49 * 1.28, SessionTarget.durationSeconds(50), 1e-9)
    }

    @Test
    fun `tombol kurang dan tambah dibatasi 1 sampai 500`() {
        assertEquals(SessionTarget.MIN, SessionTarget.clampToRange(0))
        assertEquals(SessionTarget.MIN, SessionTarget.clampToRange(-9))
        assertEquals(SessionTarget.MAX, SessionTarget.clampToRange(501))
        assertEquals(21, SessionTarget.clampToRange(21))
    }
}
