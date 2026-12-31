package com.hiosdra.hreader.core.application.port.out

import com.hiosdra.hreader.core.application.tts.TtsModel
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.flow.StateFlow

enum class TtsSynthesisBackend { CPU, GPU, NPU }

data class TtsSynthesis(
    val backend: TtsSynthesisBackend,
    val wordsPerMinute: Int?,
    val isPreparingNpu: Boolean = false
)

data class ArticleTtsState(
    val articleId: Long? = null,
    val title: String = "",
    val model: TtsModel? = null,
    val isPreparing: Boolean = false,
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val currentChunk: Int = 0,
    val totalChunks: Int = 0,
    val paragraphIndex: Int = 0,
    val paragraphCount: Int = 0,
    val error: String? = null,
    val synthesis: TtsSynthesis? = null
) {
    val progress: Float
        get() = if (totalChunks == 0) 0f else currentChunk.toFloat() / totalChunks

    fun progressPercent(locale: Locale): String =
        NumberFormat.getPercentInstance(locale).format(progress.coerceIn(0f, 1f))

    val canSkipParagraphs: Boolean
        get() = articleId != null && (isPlaying || isPaused || isPreparing)

    val hasNextParagraph: Boolean
        get() = canSkipParagraphs && paragraphIndex < paragraphCount - 1
}

data class SpokenSection(val text: String, val language: String? = null)

interface ArticleTtsPlayer {
    val state: StateFlow<ArticleTtsState>
    fun play(
        articleId: Long,
        title: String,
        html: String,
        modelOverride: TtsModel? = null,
        startAnchorText: String? = null
    )
    fun playSections(articleId: Long, title: String, sections: List<SpokenSection>)
    fun stop()
    fun stopFromService()
    fun pause()
    fun resume()
    fun skipToNextParagraph()
    fun skipToPreviousParagraph()
}
