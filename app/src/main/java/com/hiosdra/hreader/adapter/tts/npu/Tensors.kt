package com.hiosdra.hreader.adapter.tts.npu

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer
import java.nio.LongBuffer

internal class Tensors : AutoCloseable {
    private val environment = OrtEnvironment.getEnvironment()
    private val resources = ArrayDeque<AutoCloseable>()

    fun floats(data: FloatArray, vararg shape: Int): OnnxTensor =
        own(OnnxTensor.createTensor(environment, FloatBuffer.wrap(data), dimensions(shape)))

    fun longs(data: LongArray, vararg shape: Int): OnnxTensor =
        own(OnnxTensor.createTensor(environment, LongBuffer.wrap(data), dimensions(shape)))

    fun scalar(value: Int): OnnxTensor = floats(floatArrayOf(value.toFloat()), 1)

    fun mask(size: Int, valid: Int): OnnxTensor {
        require(valid in 1..size)
        return floats(FloatArray(size).apply { fill(1f, 0, valid) }, 1, 1, size)
    }

    fun run(session: OrtSession, vararg inputs: Pair<String, OnnxTensor>): OrtSession.Result =
        own(session.run(mapOf(*inputs)))

    private fun dimensions(shape: IntArray) = LongArray(shape.size) { shape[it].toLong() }

    private fun <T : AutoCloseable> own(item: T) = item.also(resources::addFirst)

    override fun close() {
        while (resources.isNotEmpty()) resources.removeFirst().close()
    }
}

internal fun OrtSession.Result.tensor(index: Int = 0): OnnxTensor = get(index) as OnnxTensor

internal fun OnnxTensor.samples(count: Int? = null): FloatArray {
    val buffer = floatBuffer
    return FloatArray(count ?: buffer.remaining()).also { buffer.get(it) }
}

internal fun OnnxTensor.width(): Int = info.shape.last().toInt()
