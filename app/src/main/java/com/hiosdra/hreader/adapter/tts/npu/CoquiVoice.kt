package com.hiosdra.hreader.adapter.tts.npu

import com.hiosdra.hreader.core.application.tts.TtsAdvancedSettings
import com.hiosdra.hreader.core.application.tts.TtsModel

internal class CoquiVoice(sessions: QnnSessions) : NpuVoice {
    private val tokenizer = sessions.own(SherpaTokenizer(sessions, TtsModel.COQUI_PL_MAI_FEMALE))
    private val head = sessions.cpu("coqui_text")
    private val flow = sessions.htp("flow", sessions.graph("coqui_flow", keep = false), "frames" to 1024)
    private val wave = sessions.htp("wave", sessions.graph("coqui_wave", keep = false), "frames" to 72)

    override fun generate(text: String, language: String, speed: Float, settings: TtsAdvancedSettings) =
        synthesizeParts(text, 200) { piece ->
            tokenizer.sentences(piece).synthesizeSentences { ids ->
                synthesize(ids, speed, settings)?.scaleSilence(
                    TtsModel.COQUI_PL_MAI_FEMALE.sampleRate, settings.silenceScale
                )
            }
        }

    private fun synthesize(ids: LongArray, speed: Float, settings: TtsAdvancedSettings): FloatArray? =
        Tensors().use { tensors ->
            val zero = tensors.longs(longArrayOf(0), 1)
            val scales = floatArrayOf(settings.vitsNoiseScale, 1f / speed, settings.vitsDurationNoiseScale)
            val prepared = tensors.run(
                head,
                "input" to tensors.longs(ids, 1, ids.size),
                "input_lengths" to tensors.longs(longArrayOf(ids.size.toLong()), 1),
                "scales" to tensors.floats(scales, 3),
                "sid" to zero,
                "langid" to zero
            )
            val frames = prepared.tensor().width()
            if (frames !in 1..1024) return null
            val speaker = prepared.tensor(1)
            val features = tensors.run(
                flow,
                "/Add_output_0" to tensors.floats(prepared.tensor().samples().resizeRows(192, 1024), 1, 192, 1024),
                "/Unsqueeze_output_0" to speaker,
                "/Unsqueeze_4_output_0" to tensors.floats(prepared.tensor(2).samples().copyOf(1024), 1, 1, 1024)
            ).tensor().samples()
            decodeWindows(features, frames) { window ->
                Tensors().use { block ->
                    block.run(
                        wave,
                        "/Mul_7_output_0" to block.floats(window, 1, 192, 72),
                        "/Unsqueeze_output_0" to speaker
                    ).tensor().samples()
                }
            }
        }
}
