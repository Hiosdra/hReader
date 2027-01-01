package com.hiosdra.hreader.adapter.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.hiosdra.hreader.R
import com.hiosdra.hreader.core.application.content.hasReadableArticleText
import com.hiosdra.hreader.core.application.port.out.ArticleTtsPlayer
import com.hiosdra.hreader.core.application.port.out.ArticleTtsPlaybackServiceControl
import com.hiosdra.hreader.core.application.port.out.ArticleTtsState
import com.hiosdra.hreader.core.application.port.out.SpokenSection
import com.hiosdra.hreader.core.application.util.runCatchingCancellable
import com.hiosdra.hreader.core.application.port.out.TtsPreferences
import com.hiosdra.hreader.core.application.port.out.TtsModelGateway
import com.hiosdra.hreader.core.application.port.out.TtsSynthesis
import com.hiosdra.hreader.core.application.tts.TtsModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ArticleTtsController internal constructor(
    context: Context,
    private val preferences: TtsPreferences,
    private val modelManager: TtsModelGateway,
    private val neuralTts: NeuralTtsEngine,
    private val playbackService: ArticleTtsPlaybackServiceControl
) : ArticleTtsPlayer {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val languageDetector = TtsLanguageDetector(appContext)
    private val _state = MutableStateFlow(ArticleTtsState())
    override val state: StateFlow<ArticleTtsState> = _state.asStateFlow()
    private var playbackJob: Job? = null
    private var playbackVersion = 0
    private var warmReleaseJob: Job? = null
    private var audioTrack: AudioTrack? = null
    private var androidTts: TextToSpeech? = null
    private var resumeSignal = CompletableDeferred(Unit)
    private val speechAudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val audioFocus = SpeechAudioFocus(
        appContext,
        speechAudioAttributes,
        object : SpeechAudioFocus.Listener {
            override fun onInterrupted() = pausePlayback()
            override fun onInterruptionEnded() = resumePlayback()
            override fun onHeadphonesDisconnected() = pause()
            override fun onFocusLost() = stop()
        }
    )
    private var session: PlaybackSession? = null
    private val paragraphClock = ParagraphPlaybackClock(SystemClock::elapsedRealtime)

    private data class PlaybackSession(val parts: List<VoicePart>) {
        val activeChunks: List<TtsChunk> = parts.flatMap(VoicePart::chunks)

        fun chunkRange(part: Int): IntRange {
            val start = parts.take(part).sumOf { it.chunks.size }
            return start until start + parts[part].chunks.size
        }

        fun withSystemVoice(model: TtsModel) = PlaybackSession(
            parts.map { if (it.model == model) VoicePart(TtsModel.ANDROID, it.sourceChunks) else it }
        )
    }

    override fun play(
        articleId: Long,
        title: String,
        html: String,
        modelOverride: TtsModel?,
        startAnchorText: String?
    ) {
        stopPlayback()
        if (!hasReadableArticleText(html)) {
            rejectPlayback(R.string.tts_no_article_text)
            return
        }
        val articleText = TtsTextProcessor.fromHtml(title, html)
        val startParagraph = TtsTextProcessor.paragraphIndexForAnchor(
            articleText.paragraphs,
            startAnchorText
        ) ?: 0
        startPlayback(articleId, title, modelOverride, articleText, startParagraph) {
            val language = languageDetector.detect(articleText.languageSample)
            articleText.chunks.map { it.copy(language = language) }
        }
    }

    override fun playSections(articleId: Long, title: String, sections: List<SpokenSection>) {
        stopPlayback()
        val fallbackLanguage = Locale.getDefault().language
        val outline = TtsTextProcessor.fromSections(sections) { fallbackLanguage }
        startPlayback(articleId, title, null, outline, 0) {
            TtsTextProcessor.fromSections(sections, languageDetector::detect).chunks
        }
    }

    private fun rejectPlayback(message: Int) {
        _state.value = ArticleTtsState(error = appContext.getString(message))
        scheduleWarmRelease()
    }

    private fun startPlayback(
        articleId: Long,
        title: String,
        modelOverride: TtsModel?,
        text: TtsArticleText,
        startParagraph: Int,
        chunksWithLanguage: () -> List<TtsChunk>
    ) {
        if (text.chunks.isEmpty()) {
            rejectPlayback(R.string.tts_no_article_text)
            return
        }
        if (!audioFocus.acquire()) {
            rejectPlayback(R.string.tts_audio_focus_unavailable)
            return
        }
        warmReleaseJob?.cancel()
        warmReleaseJob = null
        val version = playbackVersion
        _state.value = ArticleTtsState(
            articleId = articleId,
            title = title,
            model = modelOverride ?: preferences.getTtsModel(),
            isPreparing = true,
            currentChunk = TtsParagraphNavigation.firstChunkIndex(text.chunks, startParagraph) ?: 0,
            totalChunks = text.chunks.size,
            paragraphIndex = startParagraph,
            paragraphCount = text.paragraphs.size
        )
        if (!playbackService.start()) {
            audioFocus.release()
            rejectPlayback(R.string.tts_background_playback_failed)
            return
        }
        playbackJob = scope.launch {
            try {
                val playbackSession = withContext(Dispatchers.Default) {
                    PlaybackSession(voiceParts(chunksWithLanguage()) { modelFor(it, modelOverride) })
                }
                session = playbackSession
                speakSession(version, playbackSession, startParagraph)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                finishPlaybackWithError(
                    version,
                    appContext.getString(R.string.tts_speech_playback_failed)
                )
            }
            if (version == playbackVersion) scheduleWarmRelease()
        }
    }

    private fun modelFor(language: String, modelOverride: TtsModel?): TtsModel = resolveArticleTtsModel(
        modelOverride = modelOverride,
        settingsModel = preferences.getTtsModelForLanguage(language),
        language = language,
        statuses = modelManager.statuses.value,
        supportsArm64 = Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a"),
        canRead = modelManager::canRead
    )

    override fun skipToNextParagraph() {
        val playbackSession = session ?: return
        if (!_state.value.canSkipParagraphs) return
        val target = TtsParagraphNavigation.nextParagraph(
            playbackSession.activeChunks,
            _state.value.paragraphIndex
        ) ?: return
        restartFromParagraph(playbackSession, target)
    }

    override fun skipToPreviousParagraph() {
        val playbackSession = session ?: return
        if (!_state.value.canSkipParagraphs) return
        val target = TtsParagraphNavigation.previousParagraph(
            chunks = playbackSession.activeChunks,
            currentParagraph = _state.value.paragraphIndex,
            elapsedInParagraphMs = paragraphClock.elapsedMs()
        )
        restartFromParagraph(playbackSession, target)
    }

    private fun restartFromParagraph(playbackSession: PlaybackSession, paragraph: Int) {
        playbackVersion++
        val version = playbackVersion
        playbackJob?.cancel()
        audioTrack?.runCatching { stop() }
        androidTts?.runCatching { stop() }
        val paused = _state.value.isPaused
        val engineReady = androidTts != null && playbackSession.parts.all { it.model == TtsModel.ANDROID }
        _state.value = _state.value.copy(
            isPreparing = !paused && !engineReady,
            isPlaying = !paused && engineReady,
            currentChunk = TtsParagraphNavigation.firstChunkIndex(
                playbackSession.activeChunks,
                paragraph
            ) ?: _state.value.currentChunk,
            paragraphIndex = paragraph,
            synthesis = null,
            error = null
        )
        paragraphClock.restart(paused)
        playbackJob = scope.launch {
            try {
                speakSession(version, playbackSession, paragraph)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                finishPlaybackWithError(
                    version,
                    appContext.getString(R.string.tts_speech_playback_failed)
                )
            }
            if (version == playbackVersion) scheduleWarmRelease()
        }
    }

    private suspend fun speakSession(version: Int, playbackSession: PlaybackSession, fromParagraph: Int) {
        var current = playbackSession
        for (part in playbackSession.parts.indices) {
            if (playbackSession.parts[part].chunks.last().paragraphIndex < fromParagraph) continue
            current = speakPart(version, current, part, fromParagraph) ?: return
        }
        finishPlayback()
    }

    private suspend fun speakPart(
        version: Int,
        playbackSession: PlaybackSession,
        part: Int,
        fromParagraph: Int
    ): PlaybackSession? {
        val model = playbackSession.parts[part].model
        _state.value = _state.value.copy(model = model, synthesis = null)
        val failure = runCatchingCancellable {
            if (model == TtsModel.ANDROID) speakWithAndroid(playbackSession, part, fromParagraph)
            else speakWithNeuralTts(playbackSession, part, fromParagraph)
        }.exceptionOrNull() ?: return playbackSession
        if (version != playbackVersion) return null
        if (model == TtsModel.ANDROID) {
            finishPlaybackWithError(version, appContext.getString(R.string.tts_speech_playback_failed))
            return null
        }
        Log.e(TAG, "Neural TTS failed for ${model.name}", failure)
        val fallbackSession = playbackSession.withSystemVoice(model)
        session = fallbackSession
        _state.value = _state.value.copy(
            model = TtsModel.ANDROID,
            synthesis = null,
            isPreparing = true,
            error = neuralFallbackMessage(model, failure)
        )
        val resumeParagraph = maxOf(
            _state.value.paragraphIndex, fallbackSession.parts[part].chunks.first().paragraphIndex
        )
        runCatchingCancellable { speakWithAndroid(fallbackSession, part, resumeParagraph) }.onFailure {
            finishPlaybackWithError(version, appContext.getString(R.string.tts_system_voice_failed))
            return null
        }
        return fallbackSession
    }

    private fun releaseAndroidTts() {
        androidTts?.runCatching { stop() }
        androidTts?.runCatching { shutdown() }
        androidTts = null
    }

    private fun markChunkStarted(chunks: List<TtsChunk>, index: Int, synthesis: TtsSynthesis? = null) {
        val paragraph = chunks[index].paragraphIndex
        if (index == 0 || chunks[index - 1].paragraphIndex != paragraph) {
            paragraphClock.restart(_state.value.isPaused)
        }
        _state.value = _state.value.copy(
            isPreparing = false,
            isPlaying = !_state.value.isPaused,
            currentChunk = index,
            totalChunks = chunks.size,
            synthesis = synthesis,
            paragraphIndex = paragraph
        )
    }

    override fun stop() {
        stopPlayback()
        scheduleWarmRelease()
        playbackService.stop()
    }

    override fun pause() {
        audioFocus.release()
        pausePlayback()
    }

    private fun pausePlayback() {
        if (_state.value.articleId == null || _state.value.isPaused) return
        resumeSignal = CompletableDeferred()
        paragraphClock.pause()
        audioTrack?.runCatching { pause() }
        androidTts?.runCatching { stop() }
        _state.value = _state.value.copy(isPaused = true, isPlaying = false)
    }

    override fun resume() {
        if (!_state.value.isPaused) return
        if (!audioFocus.acquire()) {
            _state.value = _state.value.copy(error = appContext.getString(R.string.tts_audio_focus_unavailable))
            return
        }
        resumePlayback()
    }

    private fun resumePlayback() {
        if (!_state.value.isPaused) return
        resumeSignal.complete(Unit)
        paragraphClock.resume()
        audioTrack?.runCatching { play() }
        _state.value = _state.value.copy(isPaused = false, isPlaying = true, error = null)
    }

    private fun stopPlayback() {
        playbackVersion++
        playbackJob?.cancel()
        playbackJob = null
        session = null
        audioTrack?.runCatching { stop() }
        releaseAndroidTts()
        audioFocus.release()
        resumeSignal.complete(Unit)
        _state.value = ArticleTtsState()
    }

    override fun stopFromService() {
        stopPlayback()
        scheduleWarmRelease()
    }

    private fun finishPlaybackWithError(version: Int, message: String) {
        if (version != playbackVersion) return
        releaseAndroidTts()
        audioFocus.release()
        _state.value = _state.value.copy(
            isPreparing = false,
            isPlaying = false,
            isPaused = false,
            synthesis = null,
            error = message
        )
        playbackService.stop()
    }

    private fun scheduleWarmRelease() {
        warmReleaseJob?.cancel()
        warmReleaseJob = scope.launch {
            delay(MODEL_WARM_TIMEOUT_MS)
            withContext(Dispatchers.Default) { neuralTts.release() }
            warmReleaseJob = null
        }
    }

    private fun PlaybackSession.startIndex(part: Int, fromParagraph: Int): Int? =
        chunkRange(part).firstOrNull { activeChunks[it].paragraphIndex >= fromParagraph }

    private suspend fun speakWithNeuralTts(playbackSession: PlaybackSession, part: Int, fromParagraph: Int) {
        val startIndex = playbackSession.startIndex(part, fromParagraph) ?: return
        val endIndex = playbackSession.chunkRange(part).last + 1
        val model = playbackSession.parts[part].model
        val chunks = playbackSession.activeChunks
        val settings = preferences.getTtsAdvancedSettings()
        val speed = preferences.getTtsSpeed()
        withContext(Dispatchers.Default) { neuralTts.prepare(model, settings) }
        coroutineScope {
            val generated = Channel<GeneratedSegment>(PREFETCH_SEGMENTS)
            launch(Dispatchers.Default) {
                val meter = TtsSynthesisMeter()
                TtsSpeechSegmenter.segments(chunks, startIndex, endIndex).forEach { segment ->
                    ensureActive()
                    val language = chunks[segment.chunkIndex].language
                    val start = SystemClock.elapsedRealtimeNanos()
                    val audio = neuralTts.generate(model, segment.text, speed, language, settings)
                    val elapsed = SystemClock.elapsedRealtimeNanos() - start
                    generated.send(
                        GeneratedSegment(
                            chunkIndex = segment.chunkIndex,
                            synthesis = meter.record(audio.backend, segment.text, language, elapsed),
                            audio = audio.withTrailingSilence(segment.trailingSilenceMillis)
                        )
                    )
                }
                generated.close()
            }
            streamSegments(chunks, generated)
        }
    }

    private class GeneratedSegment(val chunkIndex: Int, val synthesis: TtsSynthesis, val audio: TtsAudio)

    private suspend fun streamSegments(chunks: List<TtsChunk>, generated: ReceiveChannel<GeneratedSegment>) = coroutineScope {
        var stream: NeuralAudioStream? = null
        var preparationJob: Job? = null
        try {
            var currentChunk = -1
            for (segment in generated) {
                val output = stream ?: openAudioStream(segment.audio.sampleRate).also { stream = it }
                check(segment.audio.sampleRate == output.sampleRate) { "Sample rate changed during playback" }
                val index = segment.chunkIndex
                val synthesis = segment.synthesis
                val preparation = segment.audio.npuPreparation
                output.markSegmentStart {
                    preparationJob?.cancel()
                    val pending = preparation?.takeUnless { it.isCompleted }
                    val shown = if (pending == null) synthesis else synthesis.copy(isPreparingNpu = true)
                    if (index != currentChunk) {
                        currentChunk = index
                        markChunkStarted(chunks, index, shown)
                    } else {
                        _state.value = _state.value.copy(synthesis = shown)
                    }
                    if (pending != null) {
                        preparationJob = launch {
                            pending.await()
                            _state.value = _state.value.copy(synthesis = synthesis)
                        }
                    }
                }
                output.write(segment.audio.samples)
            }
            stream?.drain()
        } finally {
            preparationJob?.cancel()
            stream?.let { output ->
                if (audioTrack === output.track) audioTrack = null
                output.close()
            }
        }
    }

    private fun finishPlayback() {
        session = null
        releaseAndroidTts()
        audioFocus.release()
        _state.value = ArticleTtsState()
    }

    private fun openAudioStream(sampleRate: Int): NeuralAudioStream {
        val minBuffer = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(speechAudioAttributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .build()
            )
            .setBufferSizeInBytes(pcmFloatMonoBufferSize(sampleRate, minBuffer))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        audioTrack = track
        if (!_state.value.isPaused) track.play()
        return NeuralAudioStream(
            track = track,
            sampleRate = sampleRate,
            awaitResumed = { resumeSignal.await() }
        )
    }

    private suspend fun speakWithAndroid(playbackSession: PlaybackSession, part: Int, fromParagraph: Int) {
        val startIndex = playbackSession.startIndex(part, fromParagraph) ?: return
        val chunks = playbackSession.activeChunks
        val tts = initializeAndroidTts()
        tts.setSpeechRate(preferences.getTtsSpeed())
        var language: String? = null
        for (index in startIndex..playbackSession.chunkRange(part).last) {
            val chunk = chunks[index]
            if (index > startIndex && chunk.boundaryBefore == TtsChunkBoundary.SECTION) {
                delay(chunk.boundaryBefore.pauseBeforeMillis.toLong())
            }
            if (chunk.language != language) {
                tts.useLanguage(chunk.language)
                language = chunk.language
            }
            resumeSignal.await()
            markChunkStarted(chunks, index)
            while (!speakChunk(tts, chunk.text)) resumeSignal.await()
        }
    }

    private fun TextToSpeech.useLanguage(language: String) {
        if (setLanguage(Locale.forLanguageTag(language)).isSupportedLanguage()) return
        check(setLanguage(Locale.getDefault()).isSupportedLanguage()) {
            appContext.getString(R.string.tts_system_voice_language_missing)
        }
    }

    private fun Int.isSupportedLanguage() =
        this != TextToSpeech.LANG_MISSING_DATA && this != TextToSpeech.LANG_NOT_SUPPORTED

    private suspend fun speakChunk(tts: TextToSpeech, text: String): Boolean =
        suspendCancellableCoroutine { continuation ->
        val utteranceId = UUID.randomUUID().toString()
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit

            override fun onDone(id: String?) {
                if (id == utteranceId && continuation.isActive) continuation.resume(true)
            }

            override fun onStop(id: String?, interrupted: Boolean) {
                if (id == utteranceId && continuation.isActive) continuation.resume(false)
            }

            @Deprecated("Deprecated by Android")
            override fun onError(id: String?) {
                if (id == utteranceId && continuation.isActive) {
                    continuation.resumeWithException(
                        IllegalStateException(appContext.getString(R.string.tts_system_voice_failed))
                    )
                }
            }

            override fun onError(id: String?, errorCode: Int) {
                if (id == utteranceId && continuation.isActive) {
                    continuation.resumeWithException(
                        IllegalStateException(appContext.getString(R.string.tts_system_voice_failed))
                    )
                }
            }
        })
        continuation.invokeOnCancellation { tts.stop() }
        val result = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result != TextToSpeech.SUCCESS && continuation.isActive) {
            continuation.resumeWithException(
                IllegalStateException(appContext.getString(R.string.tts_system_voice_start_failed))
            )
        }
        }

    private suspend fun initializeAndroidTts(): TextToSpeech = withContext(Dispatchers.Main) {
        androidTts?.let { return@withContext it }
        kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            lateinit var instance: TextToSpeech
            instance = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS && continuation.isActive) {
                    androidTts = instance
                    continuation.resume(instance) { _, _, _ ->
                        if (androidTts === instance) androidTts = null
                        instance.shutdown()
                    }
                } else {
                    instance.shutdown()
                    if (continuation.isActive) {
                        continuation.resumeWithException(
                            IllegalStateException(
                                appContext.getString(R.string.tts_system_voice_unavailable)
                            )
                        )
                    }
                }
            }
            continuation.invokeOnCancellation {
                if (androidTts === instance) androidTts = null
                instance.shutdown()
            }
        }
    }

    private fun neuralFallbackMessage(model: TtsModel, error: Throwable): String {
        val reason = error.message?.trim()?.take(120)?.takeIf { it.isNotEmpty() }
        val modelName = appContext.getString(model.displayNameRes)
        return if (reason == null) {
            appContext.getString(R.string.tts_neural_voice_fallback, modelName)
        } else {
            appContext.getString(R.string.tts_neural_voice_fallback_reason, modelName, reason)
        }
    }

    private companion object {
        const val TAG = "ArticleTtsController"
        const val MODEL_WARM_TIMEOUT_MS = 5 * 60 * 1_000L
        const val PREFETCH_SEGMENTS = 3
    }
}

internal fun pcmFloatMonoBufferSize(sampleRate: Int, minimumSize: Int): Int {
    require(sampleRate > 0)
    val frameSize = Float.SIZE_BYTES
    val fallbackSize = sampleRate * frameSize / 10
    val requestedSize = maxOf(minimumSize, fallbackSize)
    return ((requestedSize + frameSize - 1) / frameSize) * frameSize
}
