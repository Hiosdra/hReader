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
    private val head = sessions.cpu("kokoro_text")
    private val encoder = sessions.htp("encoder", sessions.graph("kokoro_encoder", keep = false))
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
        val frames = prepared.tensor().width()
        if (frames < 1) return null
        val intonation = Intonation(
            features = prepared.tensor().samples(),
            pitch = prepared.tensor(1).samples(),
            energy = prepared.tensor(2).samples(),
            noise = prepared.tensor(4).samples()
        )
        val loudness = FloatArray(frames) { intonation.energy[2 * it] + intonation.energy[2 * it + 1] }
        joinWindows(speechWindows(loudness, FRAMES), FRAME_SIZE) { window ->
            decode(window, intonation, prepared.tensor(3)).copyOf(window.frames * FRAME_SIZE)
        }
    }

    private fun decode(window: SpeechWindow, intonation: Intonation, voice: OnnxTensor): FloatArray = Tensors().use { t ->
        val frames = window.frames
        val start = window.start
        val encoded = t.run(
            encoder,
            "/MatMul_1_output_0" to t.floats(intonation.features.resizeRows(512, FRAMES, start), 1, 512, FRAMES),
            "/If_output_0" to t.floats(intonation.pitch.resizeRows(1, DOUBLE, 2 * start), 1, DOUBLE),
            "/If_1_output_0" to t.floats(intonation.energy.resizeRows(1, DOUBLE, 2 * start), 1, DOUBLE),
            "/Slice_2_output_0" to voice,
            "mf" to t.mask(FRAMES, frames),
            "m2" to t.mask(DOUBLE, frames * 2)
        )
        val length = frames * 120 + 1
        val noise = intonation.noise.resizeRows(22, SPECTRUM, 120 * start)
        val spectrum = t.run(
            generator,
            "/decoder/decode.3/Mul_output_0" to encoded.tensor(),
            "/Slice_2_output_0" to voice,
            "/decoder/generator/Concat_1_output_0" to t.floats(noise, 1, 22, SPECTRUM),
            "mask0" to t.mask(20 * FRAMES, 20 * frames),
            "mask1" to t.mask(SPECTRUM, length)
        ).tensor().samples().resizeRows(22, length)
        t.run(
            wave,
            "/decoder/generator/conv_post/Conv_output_0" to t.floats(spectrum, 1, 22, length)
        ).tensor().samples()
    }

    private class Intonation(
        val features: FloatArray,
        val pitch: FloatArray,
        val energy: FloatArray,
        val noise: FloatArray
    )

    private companion object {
        const val FRAMES = 143
        const val FRAME_SIZE = 600
        const val DOUBLE = 2 * FRAMES
        const val SPECTRUM = 120 * FRAMES + 1
    }
}
