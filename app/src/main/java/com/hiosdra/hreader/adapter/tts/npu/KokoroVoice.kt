package com.hiosdra.hreader.adapter.tts.npu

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
        synthesizeParts(text, if (language in DENSE_SCRIPTS) 18 else 64) { piece ->
            val speaker = TtsModelCatalog.kokoroVoiceFor(language, settings.kokoroSpeaker)
            phonemizer.sentences(piece, language).map(vocabulary::of).synthesizeSentences { tokens ->
                if (tokens.size !in 3..511) return@synthesizeSentences null
                val offset = (speaker * 510 + tokens.size - 2) * 256 * Float.SIZE_BYTES
                val audio = synthesize(tokens, styles.readStyle(offset, 256), speed)
                audio?.scaleSilence(TtsModel.KOKORO.sampleRate, settings.silenceScale)
            }
        }

    private fun synthesize(ids: LongArray, style: FloatArray, speed: Float): FloatArray? = Tensors().use { t ->
        val prepared = t.run(
            head,
            "tokens" to t.longs(ids, 1, ids.size),
            "style" to t.floats(style, 1, 256),
            "speed" to t.floats(floatArrayOf(speed), 1)
        )
        val frames = prepared.tensor().width()
        if (frames !in 1..FRAMES) return null
        val voice = prepared.tensor(3)
        val encoded = t.run(
            encoder,
            "/MatMul_1_output_0" to t.floats(prepared.tensor().samples().resizeRows(512, FRAMES), 1, 512, FRAMES),
            "/If_output_0" to t.floats(prepared.tensor(1).samples().copyOf(DOUBLE), 1, DOUBLE),
            "/If_1_output_0" to t.floats(prepared.tensor(2).samples().copyOf(DOUBLE), 1, DOUBLE),
            "/Slice_2_output_0" to voice,
            "mf" to t.mask(FRAMES, frames),
            "m2" to t.mask(DOUBLE, frames * 2)
        )
        val length = frames * 120 + 1
        val noise = prepared.tensor(4).samples().resizeRows(22, SPECTRUM)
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

    private companion object {
        val DENSE_SCRIPTS = setOf("zh", "ja")
        const val FRAMES = 143
        const val DOUBLE = 2 * FRAMES
        const val SPECTRUM = 120 * FRAMES + 1
    }
}
