package com.hiosdra.hreader.adapter.tts.npu

import ai.onnxruntime.OrtSession
import com.hiosdra.hreader.core.application.tts.TtsAdvancedSettings
import com.hiosdra.hreader.core.application.tts.TtsModel
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer
import java.util.Random

internal class SupertonicVoice(sessions: QnnSessions) : NpuVoice {
    private val random = Random()
    private val voices = sessions.source.resolve("voice.bin")
    private val index = ByteBuffer.wrap(sessions.source.resolve("unicode_indexer.bin").readBytes())
        .order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
    private val short: Network
    private val long: Lazy<Network>

    init {
        val duration = sessions.original(
            "duration_predictor.int8.onnx", "c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db"
        )
        val encoder = sessions.original(
            "text_encoder.int8.onnx", "c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff"
        )
        val vector = sessions.graph("vector", "vector_estimator.int8.onnx", keep = false)
        val vocoder = sessions.graph("vocoder", "vocoder.int8.onnx", keep = false)
        fun open(width: Int): Network {
            val batch = "batch_size" to 1
            val text = "text_length" to width
            val latent = "latent_length" to width
            return Network(
                width,
                sessions.htp("duration$width", duration, batch, text),
                sessions.htp("encoder$width", encoder, batch, text),
                sessions.htp("vector$width", vector, batch, text, latent),
                sessions.htp("vocoder$width", vocoder, batch, latent)
            )
        }
        short = open(96)
        long = if (sessions.cached || !sessions.compilesContext) lazy { open(LONG_WIDTH) } else lazyOf(open(LONG_WIDTH))
    }

    override fun generate(text: String, language: String, speed: Float, settings: TtsAdvancedSettings): FloatArray? {
        val speaker = settings.supertonicSpeaker
        val style = voices.readStyle(48 + 4 * speaker * STYLE_SIZE, STYLE_SIZE)
        val durations = voices.readStyle(48 + 4 * (10 * STYLE_SIZE + speaker * 128), 128)
        return synthesizeParts(text, LONG_WIDTH) { part ->
            val normalized = supertonicText(part, language)
            if (normalized.length > LONG_WIDTH) return@synthesizeParts null
            val ids = LongArray(normalized.length) { index[normalized[it].code].toLong() }
            if (ids.size <= short.width) {
                synthesize(short, ids, speed, style, durations, settings.supertonicSteps)?.let {
                    return@synthesizeParts it
                }
            }
            synthesize(long.value, ids, speed, style, durations, settings.supertonicSteps)
        }
    }

    private fun synthesize(
        network: Network,
        ids: LongArray,
        speed: Float,
        style: FloatArray,
        durations: FloatArray,
        steps: Int
    ): FloatArray? = Tensors().use { t ->
        val width = network.width
        val text = t.longs(ids.copyOf(width), 1, width)
        val mask = t.mask(width, ids.size)
        val seconds = t.run(
            network.duration,
            "text_ids" to text,
            "text_mask" to mask,
            "style_dp" to t.floats(durations, 1, 8, 16)
        ).tensor().floatBuffer.get() / speed
        val samples = (seconds * TtsModel.SUPERTONIC.sampleRate).toInt()
        if (samples !in 1..width * FRAME_SIZE) return null
        val frames = (samples + FRAME_SIZE - 1) / FRAME_SIZE
        val voice = t.floats(style, 1, 50, 256)
        val encoded = t.run(
            network.encoder,
            "text_ids" to text,
            "text_mask" to mask,
            "style_ttl" to voice
        ).tensor()
        val noise = FloatArray(144 * width)
        repeat(144) { channel ->
            for (i in 0 until frames) noise[channel * width + i] = random.nextGaussian().toFloat()
        }
        var latent = t.floats(noise, 1, 144, width)
        val latentMask = t.mask(width, frames)
        val total = t.scalar(steps)
        repeat(steps) { step ->
            latent = t.run(
                network.vector,
                "noisy_latent" to latent,
                "text_emb" to encoded,
                "style_ttl" to voice,
                "latent_mask" to latentMask,
                "text_mask" to mask,
                "current_step" to t.scalar(step),
                "total_step" to total
            ).tensor()
        }
        t.run(network.vocoder, "latent" to latent).tensor().samples(samples)
    }

    private class Network(
        val width: Int,
        val duration: OrtSession,
        val encoder: OrtSession,
        val vector: OrtSession,
        val vocoder: OrtSession
    )

    private companion object {
        const val LONG_WIDTH = 224
        const val STYLE_SIZE = 50 * 256
        const val FRAME_SIZE = 3072
    }
}

private val spaces = Regex("""\s+""")
private val spacesBeforePunctuation = Regex(""" +(?=[,.!?;:'])""")

internal fun supertonicText(text: String, language: String): String {
    val cleaned = buildString {
        for (c in text) {
            when (c) {
                '–', '‑', '—' -> append('-')
                '“', '”' -> append('"')
                '‘', '’', '´', '`' -> append('\'')
                '_', '[', ']', '|', '/', '#', '→', '←' -> append(' ')
                '♥', '☆', '♡', '©', '\\' -> Unit
                '@' -> append(" at ")
                else -> if (!c.isSurrogate()) append(c)
            }
        }
    }.replace("e.g.,", "for example, ").replace("i.e.,", "that is, ")
        .replace(spacesBeforePunctuation, "").replace("\"\"", "\"").replace("''", "'")
        .replace(spaces, " ").trim()
    val stop = if (cleaned.isEmpty() || cleaned.last() in ".!?;:,'\")]}>。！？…」』】〉》›»") "" else "."
    return Normalizer.normalize("<$language>$cleaned$stop</$language>", Normalizer.Form.NFKD)
}
