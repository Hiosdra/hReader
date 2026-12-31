package com.hiosdra.hreader.adapter.tts.pronunciation

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tanh

internal class MultilingualPronunciationModel(
    file: File,
    encoderBlocks: Int = 6,
    decoderBlocks: Int = 2,
    private val heads: Int = 6
) {
    private val embeddings: FloatArray
    private val width: Int
    private val encoder: List<EncoderBlock>
    private val encoderNorm: FloatArray
    private val decoder: List<DecoderBlock>
    private val decoderNorm: FloatArray
    private val output: Matrix

    init {
        TorchTensors(file).use { tensors ->
            embeddings = tensors.next()
            width = embeddings.size / VOCABULARY
            encoder = List(encoderBlocks) { index ->
                EncoderBlock(Attention(tensors, width, heads, hasPositions = index == 0), FeedForward(tensors, width))
            }
            encoderNorm = tensors.next()
            decoder = List(decoderBlocks) { index ->
                DecoderBlock(
                    Attention(tensors, width, heads, hasPositions = index == 0),
                    Attention(tensors, width, heads, hasPositions = false),
                    FeedForward(tensors, width)
                )
            }
            decoderNorm = tensors.next()
            output = Matrix(tensors.next(), width)
        }
    }

    fun phonemes(word: String, language: String): String {
        val encoded = encode("<$language>: $word".toByteArray().map { (it.toInt() and BYTE_MASK) + FIRST_BYTE })
        val memories = decoder.map { block -> encoded.map(block.encoded::remember) }
        val spoken = decoder.map { mutableListOf<Memory>() }
        val bytes = mutableListOf<Byte>()
        var token = START
        repeat(MAX_OUTPUT) { position ->
            token = next(token, position, spoken, memories)
            if (token == END) return bytes.decoded()
            if (token in FIRST_BYTE..LAST_BYTE) bytes += (token - FIRST_BYTE).toByte()
        }
        return bytes.decoded()
    }

    private fun encode(tokens: List<Int>): List<FloatArray> {
        val positions = checkNotNull(encoder.first().attention.positions)
        val biases = Array(tokens.size) { from ->
            Array(tokens.size) { to -> positions.row(bucket(to - from, isBidirectional = true)) }
        }
        val states = encoder.fold(tokens.map(::embedding)) { states, block ->
            val normalized = states.map { it.normalized(block.attention.norm) }
            val memory = normalized.map(block.attention::remember)
            states.mapIndexed { index, state ->
                val attended = state + block.attention.apply(normalized[index], memory, biases[index])
                attended + block.feedForward.apply(attended)
            }
        }
        return states.map { it.normalized(encoderNorm) }
    }

    private fun next(token: Int, position: Int, spoken: List<MutableList<Memory>>, encoded: List<List<Memory>>): Int {
        val positions = checkNotNull(decoder.first().attention.positions)
        val biases = Array(position + 1) { to -> positions.row(bucket(to - position, isBidirectional = false)) }
        val state = decoder.foldIndexed(embedding(token)) { index, state, block ->
            val normalized = state.normalized(block.attention.norm)
            spoken[index] += block.attention.remember(normalized)
            val attended = state + block.attention.apply(normalized, spoken[index], biases)
            val informed = attended +
                block.encoded.apply(attended.normalized(block.encoded.norm), encoded[index], biases = null)
            informed + block.feedForward.apply(informed)
        }
        val scores = output.apply(state.normalized(decoderNorm))
        return scores.indices.maxBy(scores::get)
    }

    private fun FloatArray.row(index: Int): FloatArray = copyOfRange(index * heads, (index + 1) * heads)

    private fun embedding(token: Int) = embeddings.copyOfRange(token * width, (token + 1) * width)

    private class EncoderBlock(val attention: Attention, val feedForward: FeedForward)

    private class DecoderBlock(val attention: Attention, val encoded: Attention, val feedForward: FeedForward)

    private class Memory(val key: FloatArray, val value: FloatArray)

    private class Attention(tensors: TorchTensors, width: Int, private val heads: Int, hasPositions: Boolean) {
        private val query = Matrix(tensors.next(), width)
        private val key = Matrix(tensors.next(), width)
        private val value = Matrix(tensors.next(), width)
        private val output = tensors.next().let { Matrix(it, it.size / width) }
        val positions: FloatArray? = if (hasPositions) tensors.next() else null
        val norm = tensors.next()

        fun remember(input: FloatArray) = Memory(key.apply(input), value.apply(input))

        fun apply(input: FloatArray, memory: List<Memory>, biases: Array<FloatArray>?): FloatArray {
            val question = query.apply(input)
            val answer = FloatArray(question.size)
            val headWidth = question.size / heads
            repeat(heads) { head ->
                val start = head * headWidth
                val weights = FloatArray(memory.size) { index ->
                    memory[index].key.dot(question, start, start + headWidth) + (biases?.get(index)?.get(head) ?: 0f)
                }
                weights.softmax()
                memory.forEachIndexed { index, item ->
                    val weight = weights[index]
                    for (i in start until start + headWidth) answer[i] += weight * item.value[i]
                }
            }
            return output.apply(answer)
        }
    }

    private class FeedForward(tensors: TorchTensors, width: Int) {
        private val gate = Matrix(tensors.next(), width)
        private val expand = Matrix(tensors.next(), width)
        private val contract = tensors.next().let { Matrix(it, it.size / width) }
        private val norm = tensors.next()

        fun apply(input: FloatArray): FloatArray {
            val normalized = input.normalized(norm)
            val gates = gate.apply(normalized)
            val hidden = expand.apply(normalized)
            for (i in hidden.indices) hidden[i] *= gelu(gates[i])
            return contract.apply(hidden)
        }
    }

    private class Matrix(rows: FloatArray, private val inputs: Int) {
        private val outputs = rows.size / inputs
        private val columns = FloatArray(rows.size) { rows[it % outputs * inputs + it / outputs] }

        fun apply(input: FloatArray): FloatArray {
            val result = FloatArray(outputs)
            for (i in 0 until inputs step UNROLLED) addColumns(result, input, i)
            return result
        }

        private fun addColumns(result: FloatArray, input: FloatArray, first: Int) {
            val a = input[first]
            val b = input[first + 1]
            val c = input[first + 2]
            val d = input[first + 3]
            val start = first * outputs
            val second = start + outputs
            val third = second + outputs
            val fourth = third + outputs
            for (i in result.indices) {
                result[i] += a * columns[start + i] + b * columns[second + i] +
                    c * columns[third + i] + d * columns[fourth + i]
            }
        }
    }

    private companion object {
        const val VOCABULARY = 384
        const val UNROLLED = 4
        const val START = 0
        const val END = 1
        const val FIRST_BYTE = 3
        const val BYTE_MASK = 0xFF
        const val LAST_BYTE = FIRST_BYTE + BYTE_MASK
        const val MAX_OUTPUT = 80
        const val BUCKETS = 32
        const val MAX_DISTANCE = 128
        const val NORM_EPSILON = 1e-6f

        fun List<Byte>.decoded() = String(toByteArray())

        fun bucket(distance: Int, isBidirectional: Boolean): Int {
            val buckets = if (isBidirectional) BUCKETS / 2 else BUCKETS
            val offset = if (isBidirectional && distance > 0) buckets else 0
            val steps = if (isBidirectional) abs(distance) else maxOf(-distance, 0)
            val exact = buckets / 2
            if (steps < exact) return offset + steps
            val growth = ln(steps.toFloat() / exact) / ln(MAX_DISTANCE.toFloat() / exact)
            return offset + minOf(exact + (growth * (buckets - exact)).toInt(), buckets - 1)
        }

        fun FloatArray.normalized(scale: FloatArray): FloatArray {
            var squares = 0f
            for (value in this) squares += value * value
            val factor = 1 / sqrt(squares / size + NORM_EPSILON)
            return FloatArray(size) { this[it] * factor * scale[it] }
        }

        fun FloatArray.dot(other: FloatArray, start: Int, end: Int): Float {
            var sum = 0f
            for (i in start until end) sum += this[i] * other[i]
            return sum
        }

        fun FloatArray.softmax() {
            val largest = max()
            var total = 0f
            for (i in indices) {
                this[i] = exp(this[i] - largest)
                total += this[i]
            }
            for (i in indices) this[i] /= total
        }

        fun gelu(value: Float): Float =
            0.5f * value * (1f + tanh(sqrt(2 / PI).toFloat() * (value + 0.044715f * value.pow(3))))

        operator fun FloatArray.plus(other: FloatArray) = FloatArray(size) { this[it] + other[it] }
    }
}

private class TorchTensors(file: File) : AutoCloseable {
    private val archive = ZipFile(file)
    private val root = archive.entries().asSequence().first { it.name.endsWith(INDEX) }.name.removeSuffix(INDEX)
    private var position = 0

    fun next(): FloatArray {
        val entry = checkNotNull(archive.getEntry("${root}data/${position++}")) { "The pronunciation model is incomplete" }
        val content = archive.getInputStream(entry).use { it.readBytes() }
        return FloatArray(content.size / Float.SIZE_BYTES).also {
            ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it)
        }
    }

    override fun close() = archive.close()

    private companion object {
        const val INDEX = "data.pkl"
    }
}
