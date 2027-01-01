package com.hiosdra.hreader.adapter.tts.pronunciation

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

internal class GraphemeToPhonemeModel(file: File) {
    private val tensors = Safetensors(file)
    private val embeddings = tensors["model.shared.weight"]
    private val outputBias = tensors["final_logits_bias"]
    private val width = embeddings.size / outputBias.size
    private val encoder = Encoder()
    private val decoder = Decoder()

    fun phonemes(word: String): String {
        val graphemes = word.mapNotNull { symbol -> GRAPHEMES.indexOf(symbol).takeIf { it >= FIRST_SYMBOL } }
        if (graphemes.isEmpty()) return ""
        return graphemes.chunked(MAX_SYMBOLS).joinToString("", transform = ::translate)
    }

    private fun translate(graphemes: List<Int>): String {
        val encoded = encoder.run(listOf(START) + graphemes + END)
        val state = decoder.start(encoded)
        val output = StringBuilder()
        var token = START
        repeat(MAX_SYMBOLS) { position ->
            token = state.next(token, position)
            if (token == END) return output.toString()
            if (token >= FIRST_SYMBOL) PHONEMES.getOrNull(token)?.let(output::append)
        }
        return output.toString()
    }

    private inner class Encoder {
        private val embedding = Embedding("model.encoder")
        private val attention = Attention("model.encoder.layers.0.self_attn")
        private val feedForward = FeedForward("model.encoder.layers.0")

        fun run(tokens: List<Int>): List<FloatArray> {
            val embedded = tokens.mapIndexed { position, token -> embedding.of(token, position) }
            val memory = embedded.map(attention::remember)
            return embedded.map { feedForward.apply(attention.apply(it, memory)) }
        }
    }

    private inner class Decoder {
        private val embedding = Embedding("model.decoder")
        private val attention = Attention("model.decoder.layers.0.self_attn")
        private val encoderAttention = Attention("model.decoder.layers.0.encoder_attn")
        private val feedForward = FeedForward("model.decoder.layers.0")

        fun start(encoded: List<FloatArray>) = State(encoded.map(encoderAttention::remember))

        inner class State(private val encoded: List<Memory>) {
            private val decoded = mutableListOf<Memory>()

            fun next(token: Int, position: Int): Int {
                val embedded = embedding.of(token, position)
                decoded += attention.remember(embedded)
                val attended = encoderAttention.apply(attention.apply(embedded, decoded), encoded)
                return mostLikely(feedForward.apply(attended))
            }
        }
    }

    private fun mostLikely(hidden: FloatArray): Int =
        outputBias.indices.maxBy { token -> embeddings.dotRow(token, hidden) + outputBias[token] }

    private inner class Embedding(prefix: String) {
        private val positions = tensors["$prefix.embed_positions.weight"]
        private val norm = LayerNorm("$prefix.layernorm_embedding")

        fun of(token: Int, position: Int): FloatArray = norm.apply(
            FloatArray(width) {
                embeddings[token * width + it] + positions[(position + POSITION_OFFSET) * width + it]
            }
        )
    }

    private class Memory(val key: FloatArray, val value: FloatArray)

    private inner class Attention(prefix: String) {
        private val query = Linear("$prefix.q_proj")
        private val key = Linear("$prefix.k_proj")
        private val value = Linear("$prefix.v_proj")
        private val output = Linear("$prefix.out_proj")
        private val norm = LayerNorm("${prefix}_layer_norm")

        fun remember(input: FloatArray) = Memory(key.apply(input), value.apply(input))

        fun apply(input: FloatArray, memory: List<Memory>): FloatArray {
            val question = query.apply(input)
            val weights = softmax(FloatArray(memory.size) { memory[it].key.dotRow(0, question) / sqrt(width.toFloat()) })
            val answer = FloatArray(width)
            memory.forEachIndexed { index, item ->
                for (i in answer.indices) answer[i] += weights[index] * item.value[i]
            }
            return norm.apply(output.apply(answer) + input)
        }
    }

    private inner class FeedForward(prefix: String) {
        private val expand = Linear("$prefix.fc1")
        private val contract = Linear("$prefix.fc2")
        private val norm = LayerNorm("$prefix.final_layer_norm")

        fun apply(input: FloatArray): FloatArray {
            val hidden = expand.apply(input)
            for (i in hidden.indices) hidden[i] = gelu(hidden[i])
            return norm.apply(contract.apply(hidden) + input)
        }
    }

    private inner class Linear(prefix: String) {
        private val weight = tensors["$prefix.weight"]
        private val bias = tensors["$prefix.bias"]

        fun apply(input: FloatArray) = FloatArray(bias.size) { weight.dotRow(it, input) + bias[it] }
    }

    private inner class LayerNorm(prefix: String) {
        private val weight = tensors["$prefix.weight"]
        private val bias = tensors["$prefix.bias"]

        fun apply(input: FloatArray): FloatArray {
            val mean = input.average().toFloat()
            var variance = 0f
            for (value in input) variance += (value - mean) * (value - mean)
            val scale = 1 / sqrt(variance / input.size + NORM_EPSILON)
            return FloatArray(input.size) { (input[it] - mean) * scale * weight[it] + bias[it] }
        }
    }

    private companion object {
        const val START = 1
        const val END = 2
        const val FIRST_SYMBOL = 4
        const val POSITION_OFFSET = 2
        const val MAX_SYMBOLS = 62
        const val NORM_EPSILON = 1e-5f
        const val GRAPHEMES = "____AIOWYbdfhijklmnpstuvwz'-.BCDEFGHJKLMNPQRSTUVXZacegoqrxy"
        const val PHONEMES = "____AIOWYbdfhijklmnpstuvwzæðŋɑɔəɛɜɡɪɹɾʃʊʌʒʔʤʧˈˌθᵊᵻ"
    }
}

private class Safetensors(file: File) {
    private val content = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
    private val dataStart = Long.SIZE_BYTES + content.getLong(0).toInt()
    private val ranges = TENSOR.findAll(String(content.array(), Long.SIZE_BYTES, dataStart - Long.SIZE_BYTES))
        .associate { match ->
            val (name, start, end) = match.destructured
            name to start.toInt()..<end.toInt()
        }

    operator fun get(name: String): FloatArray {
        val range = ranges.getValue(name)
        val values = content.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        values.position(dataStart + range.first)
        return FloatArray((range.last + 1 - range.first) / Float.SIZE_BYTES).also { values.asFloatBuffer().get(it) }
    }

    private companion object {
        val TENSOR = Regex(""""([^"]+)":\{"dtype":"F32","shape":\[[\d,]+\],"data_offsets":\[(\d+),(\d+)\]\}""")
    }
}

private fun FloatArray.dotRow(row: Int, other: FloatArray): Float {
    val start = row * other.size
    var sum = 0f
    for (i in other.indices) sum += this[start + i] * other[i]
    return sum
}

private operator fun FloatArray.plus(other: FloatArray) = FloatArray(size) { this[it] + other[it] }

private fun softmax(values: FloatArray): FloatArray {
    val largest = values.max()
    val exponents = FloatArray(values.size) { exp(values[it] - largest) }
    val total = exponents.sum()
    return FloatArray(values.size) { exponents[it] / total }
}

private fun gelu(value: Float): Float = value * 0.5f * (1f + errorFunction(value / sqrt(2f)))

private fun errorFunction(value: Float): Float {
    val x = abs(value)
    val t = 1f / (1f + 0.3275911f * x)
    val series = ((((1.061405429f * t - 1.453152027f) * t + 1.421413741f) * t - 0.284496736f) * t + 0.254829592f) * t
    val result = 1f - series * exp(-x * x)
    return if (value < 0) -result else result
}
