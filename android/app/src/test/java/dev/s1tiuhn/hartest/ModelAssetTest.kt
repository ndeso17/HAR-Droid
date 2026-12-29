package dev.s1tiuhn.hartest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class ModelAssetTest {

    private val assetsDir = File("src/main/assets")

    private val expected = mapOf(
        "conv1d_float32.tflite" to (155_480 to "7918e3435e9e61235219f08067eb1ece50de91053a7cde7fa5926659372b95ed"),
        "ucihar_separable_float32.tflite" to (55_144 to "8157911067643d1c03c943288e0b6cb201645ae70861c5cca4edd94bfeaec048"),
        "ucihar_separable_int8x8.tflite" to (29_552 to "6de9a16327175795761a7319f8a508306fb51fedc12501f247607fd7cdf78155"),
        "ucihar_separable_int16x8.tflite" to (34_120 to "acebfede4ac7c8fdbb557d7974a41ddd8bf823bc6b61cf8e8996be128488651a"),
    )

    @Test
    fun `keempat berkas model ada dengan ukuran dan sha256 sesuai spesifikasi`() {
        assertEquals(4, Models.all.size)
        for (spec in Models.all) {
            val file = File(assetsDir, spec.asset)
            assertTrue("berkas model hilang: ${spec.asset}", file.isFile)
            val (size, sha) = expected.getValue(spec.asset)
            assertEquals("ukuran ${spec.asset}", size.toLong(), file.length())
            assertEquals("ukuran di ModelSpec ${spec.asset}", size, spec.sizeBytes)
            assertEquals("sha256 ${spec.asset}", sha, sha256(file))
        }
    }

    @Test
    fun `label dan konfigurasi jendela sesuai spesifikasi`() {
        assertEquals(
            listOf("Berjalan", "Naik tangga", "Turun tangga", "Duduk", "Berdiri", "Berbaring"),
            Preprocess.LABELS,
        )
        assertEquals(128, Preprocess.WINDOW_SAMPLES)
        assertEquals(64, Preprocess.HOP_SAMPLES)
        assertEquals(50.0, Preprocess.FS_HZ, 0.0)
        assertEquals(20_000_000L, Preprocess.PERIOD_NS)
    }

    @Test
    fun `spesifikasi tensor kuantisasi sesuai AGENTS md`() {
        val byFile = Models.all.associateBy { it.asset }
        byFile.getValue("ucihar_separable_int8x8.tflite").let {
            assertEquals(NumType.INT8, it.inputType)
            assertEquals(NumType.INT8, it.outputType)
            assertEquals(0.07784896343946457f, it.inputScale, 0f)
            assertEquals(-23, it.inputZeroPoint)
            assertEquals(0.00390625f, it.outputScale, 0f)
            assertEquals(-128, it.outputZeroPoint)
        }
        byFile.getValue("ucihar_separable_int16x8.tflite").let {
            assertEquals(NumType.INT16, it.inputType)
            assertEquals(NumType.INT16, it.outputType)
            assertEquals(0.0003052770043723285f, it.inputScale, 0f)
            assertEquals(0, it.inputZeroPoint)
            assertEquals(0.000030517578125f, it.outputScale, 0f)
            assertEquals(0, it.outputZeroPoint)
        }
        byFile.getValue("conv1d_float32.tflite").let {
            assertEquals(NumType.FLOAT32, it.inputType)
            assertEquals(NumType.FLOAT32, it.outputType)
        }
        byFile.getValue("ucihar_separable_float32.tflite").let {
            assertEquals(NumType.FLOAT32, it.inputType)
            assertEquals(NumType.FLOAT32, it.outputType)
            assertEquals(55144, it.sizeBytes)
        }
        for (spec in Models.all) {
            assertEquals(listOf(1, 128, 6), spec.inputShape)
            assertEquals(listOf(1, 6), spec.outputShape)
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
