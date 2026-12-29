package dev.s1tiuhn.hartest

import android.content.Context
import android.util.Log
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Satu runner untuk keempat model: membaca tipe/skala/zero point dari tensor
 * interpreter, lalu mengisi buffer input sesuai tipe dan mendekuantisasi output.
 */
class ModelRunner private constructor(
    val spec: ModelSpec,
    private val interpreter: Interpreter,
    private val inputType: NumType,
    private val outputType: NumType,
    private val inputScale: Float,
    private val inputZeroPoint: Int,
    private val outputScale: Float,
    private val outputZeroPoint: Int,
) : Closeable {

    data class Result(val probs: FloatArray, val latencyMs: Float)

    private val inputBytes = Preprocess.WINDOW_SAMPLES * Preprocess.CHANNELS * elemSize(inputType)
    private val outputBytes = Preprocess.LABELS.size * elemSize(outputType)

    private val inputBuffer: ByteBuffer = ByteBuffer.allocateDirect(inputBytes).order(ByteOrder.nativeOrder())
    private val outputBuffer: ByteBuffer = ByteBuffer.allocateDirect(outputBytes).order(ByteOrder.nativeOrder())

    /** @param normalized nilai hasil [Preprocess.normalize] (768 nilai). */
    fun infer(normalized: FloatArray): Result {
        require(normalized.size == Preprocess.WINDOW_SAMPLES * Preprocess.CHANNELS) { "ukuran input salah" }
        inputBuffer.rewind()
        when (inputType) {
            NumType.FLOAT32 -> for (v in normalized) inputBuffer.putFloat(v)
            NumType.INT8 -> for (v in normalized) inputBuffer.put(Quant.quantizeInt8(v, inputScale, inputZeroPoint))
            NumType.INT16 -> for (v in normalized) inputBuffer.putShort(Quant.quantizeInt16(v, inputScale, inputZeroPoint))
        }
        inputBuffer.rewind()
        outputBuffer.rewind()

        val start = System.nanoTime()
        interpreter.run(inputBuffer, outputBuffer)
        val latencyMs = (System.nanoTime() - start) / 1_000_000f

        outputBuffer.rewind()
        val probs = FloatArray(Preprocess.LABELS.size) {
            when (outputType) {
                NumType.FLOAT32 -> outputBuffer.float
                NumType.INT8 -> Quant.dequantize(outputBuffer.get().toInt(), outputScale, outputZeroPoint)
                NumType.INT16 -> Quant.dequantize(outputBuffer.short.toInt(), outputScale, outputZeroPoint)
            }
        }
        return Result(probs, latencyMs)
    }

    override fun close() = interpreter.close()

    companion object {
        private const val TAG = "ModelRunner"

        fun open(context: Context, spec: ModelSpec): ModelRunner {
            val fd = context.assets.openFd(spec.asset)
            val model = FileInputStream(fd.fileDescriptor).use { fis ->
                fis.channel.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
            }
            Log.i(TAG, "${spec.asset}: ukuran aset ${model.capacity()} byte, mmap aktif")
            val interpreter = Interpreter(model, Interpreter.Options().setNumThreads(2))
            try {
                val inTensor = interpreter.getInputTensor(0)
                val outTensor = interpreter.getOutputTensor(0)
                val inType = numType(inTensor.dataType())
                val outType = numType(outTensor.dataType())
                val inQuant = inTensor.quantizationParams()
                val outQuant = outTensor.quantizationParams()

                Log.i(
                    TAG,
                    "${spec.name}: input=${inTensor.dataType()} ${inTensor.shape().toList()} ${inTensor.numBytes()} byte " +
                        "skala=${inQuant.scale} zp=${inQuant.zeroPoint} | " +
                        "output=${outTensor.dataType()} ${outTensor.shape().toList()} ${outTensor.numBytes()} byte " +
                        "skala=${outQuant.scale} zp=${outQuant.zeroPoint}",
                )

                check(inTensor.shape().toList() == spec.inputShape) {
                    "bentuk input ${inTensor.shape().toList()} != ${spec.inputShape} (${spec.asset})"
                }
                check(outTensor.shape().toList() == spec.outputShape) {
                    "bentuk output ${outTensor.shape().toList()} != ${spec.outputShape} (${spec.asset})"
                }
                check(inType == spec.inputType) { "tipe input ${inTensor.dataType()} != ${spec.inputType}" }
                check(outType == spec.outputType) { "tipe output ${outTensor.dataType()} != ${spec.outputType}" }
                if (spec.isQuantized) {
                    check(closeEnough(inQuant.scale, spec.inputScale)) {
                        "skala input ${inQuant.scale} != ${spec.inputScale}"
                    }
                    check(inQuant.zeroPoint == spec.inputZeroPoint) {
                        "zero point input ${inQuant.zeroPoint} != ${spec.inputZeroPoint}"
                    }
                    check(closeEnough(outQuant.scale, spec.outputScale)) {
                        "skala output ${outQuant.scale} != ${spec.outputScale}"
                    }
                    check(outQuant.zeroPoint == spec.outputZeroPoint) {
                        "zero point output ${outQuant.zeroPoint} != ${spec.outputZeroPoint}"
                    }
                }
                check(inTensor.numBytes() == Preprocess.WINDOW_SAMPLES * Preprocess.CHANNELS * elemSize(inType!!)) {
                    "byte input ${inTensor.numBytes()} tidak sesuai"
                }
                Log.i(TAG, "${spec.name}: verifikasi tensor OK")

                return ModelRunner(
                    spec = spec,
                    interpreter = interpreter,
                    inputType = inType,
                    outputType = outType!!,
                    inputScale = inQuant.scale,
                    inputZeroPoint = inQuant.zeroPoint,
                    outputScale = outQuant.scale,
                    outputZeroPoint = outQuant.zeroPoint,
                )
            } catch (t: Throwable) {
                interpreter.close()
                throw t
            }
        }

        fun elemSize(type: NumType): Int = when (type) {
            NumType.FLOAT32 -> 4
            NumType.INT8 -> 1
            NumType.INT16 -> 2
        }

        private fun numType(type: DataType): NumType? = when (type) {
            DataType.FLOAT32 -> NumType.FLOAT32
            DataType.INT8 -> NumType.INT8
            DataType.INT16 -> NumType.INT16
            else -> null
        }

        private fun closeEnough(a: Float, b: Float): Boolean =
            a == b || abs(a - b) <= 1e-6f * maxOf(abs(a), abs(b), 1f)
    }
}
