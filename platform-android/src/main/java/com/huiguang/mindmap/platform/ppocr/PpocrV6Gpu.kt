// SPDX-License-Identifier: Apache-2.0
// Minimal runtime adaptation of the physically validated PP-OCRv6 Small probe.
package com.huiguang.mindmap.platform.ppocr

import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.google.ai.edge.litert.TensorBuffer
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest
import kotlin.math.ceil

/** The four unchanged FP32 exports. Shapes are NCHW input, probability output. */
enum class OcrGraph(val filename: String, val sha256: String,
                    val inputShape: List<Int>, val outputShape: List<Int>) {
    DET_640("ppocrv6_small_det_640_fp32.tflite",
        "ec9430b6e592ffb28e83b6bab539262a30d267d2475c136b193926ad83835768",
        listOf(1, 3, 640, 640), listOf(1, 1, 640, 640)),
    REC_320("ppocrv6_small_rec_320_fp32.tflite",
        "569bae77214a57476106ae66996f4ba4ef3ac66f81d150966c44e31a8fb0ae36",
        listOf(1, 3, 48, 320), listOf(1, 40, 18710)),
    REC_640("ppocrv6_small_rec_640_fp32.tflite",
        "904c9a589763123d8a4c01d205c78669cfe3723b2a23b2221bdeb26fccc66a5d",
        listOf(1, 3, 48, 640), listOf(1, 80, 18710)),
    REC_960("ppocrv6_small_rec_960_fp32.tflite",
        "cc72f0f41729e0e5d66194ff657d25cdd10646a2066a780e01b13357135e553e",
        listOf(1, 3, 48, 960), listOf(1, 120, 18710));

    companion object {
        /** Select without stretching/compressing an over-wide line. */
        fun recognitionFor(width: Int, height: Int): OcrGraph {
            require(width > 0 && height > 0)
            val natural = ceil(48.0 * width / height)
            return listOf(REC_320, REC_640, REC_960).firstOrNull { natural <= it.inputShape[3] }
                ?: error("Natural REC width $natural exceeds 960; this release has no wider graph")
        }
    }
}

data class OcrInference(val probabilities: FloatArray, val shape: List<Int>,
                        val inputWriteMs: Double, val enqueueMs: Double,
                        val readbackMs: Double, val runAndReadbackMs: Double)
data class OcrText(val text: String, val score: Double?, val tokenIds: List<Int>)

/**
 * GPU only, explicit FP32, LiteRT 2.2.0. Create, use and close on one worker thread.
 * Models compile lazily and stay alive until close(). Failure propagates to caller.
 * There is no CPU retry, alternate delegate, vendor library or NPU path.
 */
class PpocrV6Gpu(
    private val modelDirectory: File,
    /** GPU is the validated configuration; false is the CPU fallback (P7-4). */
    private val useGpu: Boolean = true,
) : AutoCloseable {
    private val ownerThread = Thread.currentThread().id
    private val environment = Environment.create()
    private val options = if (useGpu) {
        CompiledModel.Options(setOf(Accelerator.GPU)).apply {
            gpuOptions = CompiledModel.GpuOptions(precision = CompiledModel.GpuOptions.Precision.FP32)
        }
    } else {
        CompiledModel.Options(setOf(Accelerator.CPU))
    }
    private val graphs = linkedMapOf<OcrGraph, Graph>()
    private var closed = false

    /**
     * 1.3.26: widest recognizer whose file is actually in the model folder.
     * `recognitionFor` still rejects an over-wide natural size; the long-line
     * slicer asks *this* value so a 960-wide graph dropped in later is used
     * automatically (we only ship 320/640 today).
     */
    val widestRecognizer: Int by lazy {
        OcrGraph.values()
            .filter { File(modelDirectory, it.filename).isFile }
            .maxOfOrNull { it.inputShape[3] }
            ?: 320
    }

    private fun checkOwner() {
        check(Thread.currentThread().id == ownerThread) { "Use the same worker thread for GPU lifetime" }
        check(!closed) { "Runtime is closed" }
    }

    /** Explicit initialization; its duration is not evidence of an uncached cold compile. */
    fun prepare(spec: OcrGraph): Double {
        checkOwner()
        return graphs.getOrPut(spec) { Graph(spec, File(modelDirectory, spec.filename)) }.createAndBuffersMs
    }

    fun infer(spec: OcrGraph, nchw: FloatArray): OcrInference {
        prepare(spec)
        return graphs.getValue(spec).infer(nchw)
    }

    /** Input is exactly 640x640 RGB uint8, interleaved; output is a 640x640 DET map. */
    fun detect(squareRgb640: ByteArray): OcrInference = infer(OcrGraph.DET_640, OcrPreprocessing.det(squareRgb640))

    /** Caller supplies an upright RGB line crop produced by the documented DB/crop pipeline. */
    fun recognize(cropRgb: ByteArray, width: Int, height: Int, vocabulary: List<String>): OcrText {
        val spec = OcrGraph.recognitionFor(width, height)
        val input = OcrPreprocessing.rec(cropRgb, width, height, spec.inputShape[3])
        return decodeCtc(infer(spec, input).probabilities, vocabulary)
    }

    private inner class Graph(private val spec: OcrGraph, path: File) : AutoCloseable {
        private val model: CompiledModel
        private val inputs = mutableListOf<TensorBuffer>()
        private val outputs = mutableListOf<TensorBuffer>()
        val createAndBuffersMs: Double
        init {
            require(hashFile(path) == spec.sha256) { "Model bytes differ from validated release: ${spec.filename}" }
            val start = System.nanoTime()
            model = CompiledModel.create(path.absolutePath, options, environment)
            try {
                val inputType = model.getInputTensorType("args_0", "serving_default")
                val outputType = model.getOutputTensorType("output_0", "serving_default")
                require(inputType.elementType.toString() == "FLOAT" && inputType.layout?.dimensions == spec.inputShape) {
                    "Unexpected actual input type/layout for ${spec.filename}: $inputType"
                }
                require(outputType.elementType.toString() == "FLOAT" && outputType.layout?.dimensions == spec.outputShape) {
                    "Unexpected actual output type/layout for ${spec.filename}: $outputType"
                }
                inputs.addAll(model.createInputBuffers("serving_default"))
                outputs.addAll(model.createOutputBuffers("serving_default"))
                require(inputs.size == 1 && outputs.size == 1)
            } catch (error: Throwable) {
                try { close() } catch (cleanup: Throwable) { error.addSuppressed(cleanup) }
                throw error
            }
            createAndBuffersMs = (System.nanoTime() - start) / 1e6
        }

        fun infer(values: FloatArray): OcrInference {
            require(values.size == spec.inputShape.reduce(Int::times)) { "Wrong input element count" }
            require(values.all { it.isFinite() }) { "Nonfinite input" }
            val start = System.nanoTime()
            inputs.single().writeFloat(values)
            val written = System.nanoTime()
            model.run(inputs, outputs, "serving_default")
            val enqueued = System.nanoTime()
            // run() can be asynchronous. readFloat() must complete before use/timing ends.
            val valuesOut = outputs.single().readFloat()
            val read = System.nanoTime()
            require(valuesOut.size == spec.outputShape.reduce(Int::times)) { "Wrong output element count" }
            require(valuesOut.all { it.isFinite() }) { "Nonfinite output" }
            return OcrInference(valuesOut, spec.outputShape, (written-start)/1e6,
                (enqueued-written)/1e6, (read-enqueued)/1e6, (read-written)/1e6)
        }
        override fun close() = closeAll(inputs + outputs + listOf(model))
    }

    override fun close() {
        if (closed) return
        checkOwner()
        closed = true
        closeAll(graphs.values.toList().asReversed() + listOf(environment))
        graphs.clear()
    }

    companion object {
        const val VOCABULARY_SIZE = 18710
        const val DICTIONARY_SHA256 = "9c89db8aa95ad30c83ee305d53d366c6bba3f85ff2eab0375ef345fd50b0674a"

        fun loadVocabulary(file: File): List<String> {
            require(hashFile(file) == DICTIONARY_SHA256) { "Use the released characters.json unchanged" }
            val json = JSONArray(file.readText(Charsets.UTF_8))
            require(json.length() == VOCABULARY_SIZE)
            return List(json.length()) { json.getString(it) }.also {
                require(it.first() == "blank" && it.last() == " ")
            }
        }

        /** Greedy CTC on probabilities, including all padded timesteps; no softmax again. */
        fun decodeCtc(probabilities: FloatArray, vocabulary: List<String>): OcrText {
            require(vocabulary.size == VOCABULARY_SIZE && vocabulary.first() == "blank" && vocabulary.last() == " ")
            require(probabilities.size in listOf(40, 80, 120).map { it * VOCABULARY_SIZE })
            require(probabilities.all { it.isFinite() })
            val ids = mutableListOf<Int>()
            val text = StringBuilder()
            var previous = -1
            var confidence = 0.0
            for (t in 0 until probabilities.size / VOCABULARY_SIZE) {
                val offset = t * VOCABULARY_SIZE
                var best = 0
                for (c in 1 until VOCABULARY_SIZE) if (probabilities[offset+c] > probabilities[offset+best]) best = c
                if (best != previous && best != 0) {
                    ids.add(best); text.append(vocabulary[best]); confidence += probabilities[offset+best]
                }
                previous = best
            }
            return OcrText(text.toString(), if (ids.isEmpty()) null else confidence / ids.size, ids)
        }

        private fun hashFile(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { stream ->
                val chunk = ByteArray(64 * 1024)
                while (true) { val n = stream.read(chunk); if (n < 0) break; digest.update(chunk, 0, n) }
            }
            return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        }

        private fun closeAll(resources: List<AutoCloseable>) {
            var failure: Throwable? = null
            for (resource in resources) try { resource.close() } catch (error: Throwable) {
                if (failure == null) failure = error else failure.addSuppressed(error)
            }
            failure?.let { throw it }
        }
    }
}
