package dev.s1tiuhn.hartest

enum class NumType { FLOAT32, INT8, INT16 }

/**
 * Metadata satu berkas model. Skala/zero point di sini hanya untuk verifikasi
 * saat runtime; inferensi selalu memakai nilai yang dibaca dari interpreter.
 */
data class ModelSpec(
    val name: String,
    val asset: String,
    val sizeBytes: Int,
    val inputType: NumType,
    val outputType: NumType,
    val inputScale: Float,
    val inputZeroPoint: Int,
    val outputScale: Float,
    val outputZeroPoint: Int,
) {
    val inputShape: List<Int> = listOf(1, Preprocess.WINDOW_SAMPLES, Preprocess.CHANNELS)
    val outputShape: List<Int> = listOf(1, Preprocess.LABELS.size)
    val isQuantized: Boolean get() = inputType != NumType.FLOAT32
}

object Models {
    /** Posisi model pada urutan spesifikasi (dipakai untuk mengurutkan ringkasan). */
    fun indexOf(asset: String): Int = all.indexOfFirst { it.asset == asset }.let { if (it < 0) Int.MAX_VALUE else it }

    val all = listOf(
        ModelSpec(
            name = "Conv1D float32",
            asset = "conv1d_float32.tflite",
            sizeBytes = 155_480,
            inputType = NumType.FLOAT32,
            outputType = NumType.FLOAT32,
            inputScale = 0f,
            inputZeroPoint = 0,
            outputScale = 0f,
            outputZeroPoint = 0,
        ),
        ModelSpec(
            name = "Separable float32",
            asset = "ucihar_separable_float32.tflite",
            sizeBytes = 55_144,
            inputType = NumType.FLOAT32,
            outputType = NumType.FLOAT32,
            inputScale = 0f,
            inputZeroPoint = 0,
            outputScale = 0f,
            outputZeroPoint = 0,
        ),
        ModelSpec(
            name = "Separable 8x8",
            asset = "ucihar_separable_int8x8.tflite",
            sizeBytes = 29_552,
            inputType = NumType.INT8,
            outputType = NumType.INT8,
            inputScale = 0.07784896343946457f,
            inputZeroPoint = -23,
            outputScale = 0.00390625f,
            outputZeroPoint = -128,
        ),
        ModelSpec(
            name = "Separable 16x8",
            asset = "ucihar_separable_int16x8.tflite",
            sizeBytes = 34_120,
            inputType = NumType.INT16,
            outputType = NumType.INT16,
            inputScale = 0.0003052770043723285f,
            inputZeroPoint = 0,
            outputScale = 0.000030517578125f,
            outputZeroPoint = 0,
        ),
    )
}
