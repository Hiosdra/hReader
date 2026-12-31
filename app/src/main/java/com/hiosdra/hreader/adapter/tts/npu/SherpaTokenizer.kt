package com.hiosdra.hreader.adapter.tts.npu

import com.hiosdra.hreader.adapter.tts.TtsModelPackageCatalog
import com.hiosdra.hreader.adapter.tts.VitsTtsModelAdapter
import com.hiosdra.hreader.core.application.tts.TtsAdvancedSettings
import com.hiosdra.hreader.core.application.tts.TtsModel
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig

internal class SherpaTokenizer(sessions: QnnSessions) : AutoCloseable {
    private val tts: OfflineTts

    init {
        val packageInfo = checkNotNull(TtsModelPackageCatalog.packageFor(TtsModel.COQUI_PL_MAI_FEMALE))
        val root = sessions.source
        val settings = TtsAdvancedSettings(numThreads = 1)
        val config = VitsTtsModelAdapter.modelConfig(root, packageInfo, settings).apply {
            vits.model = sessions.graph("coqui_tokens").path
        }
        tts = OfflineTts(null, OfflineTtsConfig(model = config, silenceScale = 1f, maxNumSentences = 1))
    }

    fun sentences(text: String): List<LongArray> {
        val config = GenerationConfig().apply { silenceScale = 1f }
        val collector = SherpaSentenceCollector()
        tts.generateWithConfigAndCallback(text, config, collector)
        return collector.sentences.map { ids ->
            LongArray(ids.size) {
                val value = ids[it]
                check(value in 0f..65535f && value.toInt().toFloat() == value)
                value.toLong()
            }
        }
    }

    override fun close() = tts.release()
}

internal class SherpaSentenceCollector : (FloatArray) -> Int {
    val sentences = mutableListOf<FloatArray>()

    override fun invoke(tokens: FloatArray): Int {
        sentences.add(tokens)
        return 1
    }
}
