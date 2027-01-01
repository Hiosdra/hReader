package com.hiosdra.hreader.adapter.tts.npu

import ai.onnxruntime.OnnxTensor
import com.hiosdra.hreader.adapter.tts.SherpaModelFiles
import com.hiosdra.hreader.adapter.tts.TtsModelPackageCatalog
import com.hiosdra.hreader.adapter.tts.pronunciation.KokoroPhonemizer
import com.hiosdra.hreader.adapter.tts.pronunciation.KokoroTokens
import com.hiosdra.hreader.core.application.tts.TtsAdvancedSettings
import com.hiosdra.hreader.core.application.tts.TtsModel
import com.hiosdra.hreader.core.application.tts.TtsModelCatalog

internal class KokoroVoice(sessions: QnnSessions) : NpuVoice {
    private val files = checkNotNull(TtsModelPackageCatalog.packageFor(TtsModel.KOKORO)).engineFiles as SherpaModelFiles.Kokoro
    private val phonemizer = KokoroPhonemizer.open(sessions.source, files)
    private val vocabulary = KokoroTokens(sessions.source.resolve(files.tokens))
    private val styles = sessions.source.resolve(files.voices)
    private val hasTimeForTwoPasses = sessions.compilesContext
    private val head = sessions.cpu("kokoro_text")
    private val generator = sessions.htp("generator", sessions.graph("kokoro_generator", keep = false))
    private val wave = sessions.cpu("kokoro_wave")

    override fun generate(text: String, language: String, speed: Float, settings: TtsAdvancedSettings) =
        phonemizer.sentences(text, language).map(vocabulary::of).synthesizeSentences { tokens ->
            if (tokens.size !in 3..511) return@synthesizeSentences null
            val speaker = TtsModelCatalog.kokoroVoiceFor(language, settings.kokoroSpeaker)
            val offset = (speaker * 510 + tokens.size - 2) * 256 * Float.SIZE_BYTES
            val audio = synthesize(tokens, styles.readStyle(offset, 256), speed)
            audio?.scaleSilence(TtsModel.KOKORO.sampleRate, settings.silenceScale)
        }

    private fun synthesize(ids: LongArray, style: FloatArray, speed: Float): FloatArray? = Tensors().use { t ->
        val prepared = t.run(
            head,
            "tokens" to t.longs(ids, 1, ids.size),
            "style" to t.floats(style, 1, 256),
            "speed" to t.floats(floatArrayOf(speed), 1)
        )
        val frames = prepared.tensor().width() / 2
        if (frames < 1) return null
        val sound = Sound(prepared.tensor().samples(), prepared.tensor(2), prepared.tensor(3).samples())
        val energy = prepared.tensor(1).samples()
        val loudness = FloatArray(frames) { energy[2 * it] + energy[2 * it + 1] }
        val windows = speechWindows(loudness, FRAMES)
        var shared = if (!hasTimeForTwoPasses || windows.size == 1) null else {
            SpeechStatistics.combined(windows.map { it to decode(it, sound, null).statistics })
        }
        joinWindows(windows, FRAME_SIZE) { window ->
            val decoded = decode(window, sound, shared)
            shared = shared ?: decoded.statistics
            decoded.samples
        }
    }

    private fun decode(window: SpeechWindow, sound: Sound, shared: SpeechStatistics?): Decoded = Tensors().use { t ->
        val length = window.frames * 120 + 1
        val statistics = shared ?: SpeechStatistics(FloatArray(CHANNELS), FloatArray(CHANNELS))
        val decoded = t.run(
            generator,
            "/decoder/decode.3/Mul_output_0" to
                t.floats(sound.features.resizeRows(512, 2 * FRAMES, 2 * window.start), 1, 512, 2 * FRAMES),
            "/Slice_2_output_0" to sound.voice,
            "/decoder/generator/Concat_1_output_0" to
                t.floats(sound.noise.resizeRows(22, SPECTRUM, 120 * window.start), 1, 22, SPECTRUM),
            "mask0" to t.mask(20 * FRAMES, 20 * window.frames),
            "mask1" to t.mask(SPECTRUM, length),
            "own" to t.floats(floatArrayOf(if (shared == null) 1f else 0f), 1, 1, 1, 1),
            "means" to t.floats(statistics.means, 1, CHANNELS, 1, 1),
            "variances" to t.floats(statistics.variances, 1, CHANNELS, 1, 1)
        )
        val spectrum = decoded.tensor().samples().resizeRows(22, length)
        val samples = t.run(
            wave,
            "/decoder/generator/conv_post/Conv_output_0" to t.floats(spectrum, 1, 22, length)
        ).tensor().samples()
        Decoded(
            samples.copyOf(window.frames * FRAME_SIZE),
            SpeechStatistics(decoded.tensor(1).samples(), decoded.tensor(2).samples())
        )
    }

    private class Sound(val features: FloatArray, val voice: OnnxTensor, val noise: FloatArray)

    private class Decoded(val samples: FloatArray, val statistics: SpeechStatistics)

    private companion object {
        const val FRAMES = 143
        const val FRAME_SIZE = 600
        const val CHANNELS = 8448
        const val SPECTRUM = 120 * FRAMES + 1
    }
}
