package com.hiosdra.hreader.adapter.tts

import com.hiosdra.hreader.core.application.tts.TtsModel
import com.hiosdra.hreader.core.application.tts.TtsModelCatalog
import java.io.File

internal sealed interface SherpaModelFiles {
    data class Supertonic(
        val durationPredictor: String,
        val textEncoder: String,
        val vectorEstimator: String,
        val vocoder: String,
        val ttsJson: String,
        val unicodeIndexer: String,
        val voiceStyle: String
    ) : SherpaModelFiles

    data class Kokoro(
        val model: String,
        val voices: String,
        val tokens: String,
        val englishLexicon: String,
        val chineseLexicon: String,
        val pronunciationModel: String,
        val multilingualPronunciationModel: String,
        val japaneseReadings: String
    ) : SherpaModelFiles

    data class Vits(
        val model: String,
        val tokens: String
    ) : SherpaModelFiles
}

internal data class TtsModelPackage(
    val directoryName: String,
    val engineFiles: SherpaModelFiles,
    val requiredFiles: List<String>,
    val files: List<RemoteFile> = emptyList(),
    val supplementalFiles: List<RemoteFile> = emptyList(),
    val archive: RemoteFile? = null,
    val unusedEntries: List<String> = emptyList(),
    val languageFiles: Map<String, RemoteFile> = emptyMap()
)

internal object TtsModelPackageCatalog {
    private val packages = mapOf(
        TtsModel.SUPERTONIC to TtsModelPackage(
            directoryName = "supertonic",
            engineFiles = SherpaModelFiles.Supertonic(
                durationPredictor = "duration_predictor.int8.onnx",
                textEncoder = "text_encoder.int8.onnx",
                vectorEstimator = "vector_estimator.int8.onnx",
                vocoder = "vocoder.int8.onnx",
                ttsJson = "tts.json",
                unicodeIndexer = "unicode_indexer.bin",
                voiceStyle = "voice.bin"
            ),
            requiredFiles = SUPERTONIC_FILES.map(RemoteFile::name),
            files = SUPERTONIC_FILES,
            archive = RemoteFile(
                name = "supertonic-3-int8-2026-05-11.tar.bz2",
                url = "$TTS_RELEASE_ROOT/supertonic-3-int8-2026-05-11.tar.bz2",
                sha256 = "2b9f11979b0b0f85a2653e63ea567bc819994822e0ff3b7b5ee1b06068fc5c78",
                size = 128_784_503
            )
        ),
        TtsModel.KOKORO to TtsModelPackage(
            directoryName = "kokoro-v1_0",
            engineFiles = SherpaModelFiles.Kokoro(
                model = "model.onnx",
                voices = "voices.bin",
                tokens = "tokens.txt",
                englishLexicon = "lexicon-us-en.txt",
                chineseLexicon = "lexicon-zh.txt",
                pronunciationModel = ENGLISH_PRONUNCIATION_MODEL.name,
                multilingualPronunciationModel = MULTILINGUAL_PRONUNCIATION_MODEL.name,
                japaneseReadings = JAPANESE_READINGS.name
            ),
            requiredFiles = listOf(
                "model.onnx",
                "voices.bin",
                "tokens.txt",
                "lexicon-us-en.txt",
                "lexicon-zh.txt"
            ),
            supplementalFiles = listOf(ENGLISH_PRONUNCIATION_MODEL, MULTILINGUAL_PRONUNCIATION_MODEL, JAPANESE_READINGS),
            archive = RemoteFile(
                name = "kokoro-multi-lang-v1_0-2026-12-26.tar.bz2",
                url = "$TTS_RELEASE_ROOT/kokoro-multi-lang-v1_0-2026-12-26.tar.bz2",
                sha256 = "554078e536e7f426be00f3bda601307dbc26b3baa3607af962abe61fe167c25c",
                size = 349_894_751
            ),
            unusedEntries = listOf("espeak-ng-data", "dict"),
            languageFiles = listOf("fr", "hi", "it", "pt").associateWith { MULTILINGUAL_PRONUNCIATION_MODEL } +
                ("ja" to JAPANESE_READINGS)
        ),
        TtsModel.COQUI_PL_MAI_FEMALE to TtsModelPackage(
            directoryName = "vits-coqui-pl-mai_female",
            engineFiles = SherpaModelFiles.Vits(
                model = "model.onnx",
                tokens = "tokens.txt"
            ),
            requiredFiles = listOf("model.onnx", "tokens.txt"),
            files = COQUI_FILES
        )
    )

    fun packageFor(model: TtsModel): TtsModelPackage? = packages[model]

    fun directoryName(model: TtsModel): String =
        packageFor(model)?.directoryName ?: model.name.lowercase()
}

internal data class RemoteFile(
    val name: String,
    val url: String,
    val sha256: String,
    val size: Long
)

internal fun TtsModelPackage.isComplete(directory: File): Boolean =
    requiredFiles.all { File(directory, it).isFile } &&
        files.all { it.isPresent(directory) }

internal fun TtsModelPackage.canRead(language: String, directory: File): Boolean =
    languageFiles[TtsModelCatalog.normalizeLanguage(language)]?.isPresent(directory) ?: true

internal fun RemoteFile.isPresent(directory: File): Boolean =
    File(directory, name).let { it.isFile && it.length() == size }

internal fun TtsModelPackage.requiredStorageBytes(): Long {
    val downloadBytes = (archive?.size ?: 0L) +
        files.sumOf(RemoteFile::size) +
        supplementalFiles.sumOf(RemoteFile::size)
    val extractionHeadroom = archive?.size ?: 0L
    return downloadBytes + extractionHeadroom + TTS_STORAGE_HEADROOM_BYTES
}

internal fun hasEnoughTtsModelStorage(availableBytes: Long, requiredBytes: Long): Boolean =
    availableBytes >= requiredBytes

private val ENGLISH_PRONUNCIATION_MODEL = RemoteFile(
    name = "graphemes-to-phonemes-en-us.safetensors",
    url = "https://huggingface.co/PeterReid/graphemes_to_phonemes_en_us/resolve/" +
        "a5631b285d18d59483c32c0c3379cb9fac924f4b/model.safetensors",
    sha256 = "dc4a02e62d4fcb4bb4097ecf00db89b8e1a12a549a52ab6adfbba220b80a55c5",
    size = 3_011_692
)
private val MULTILINGUAL_PRONUNCIATION_MODEL = RemoteFile(
    name = "g2p-multilingual-byt5-tiny-8-layers.bin",
    url = "https://huggingface.co/charsiu/g2p_multilingual_byT5_tiny_8_layers_100/resolve/" +
        "dce2650e2dbb40518fbc6da92f3c0a78bc5e3ab5/pytorch_model.bin",
    sha256 = "f99c71101b772bdb4d5e93c4033f0b7c878bbbdb9b95c41f97aa42140963b389",
    size = 29_149_085
)
private val JAPANESE_READINGS = RemoteFile(
    name = "japanese-readings.txt",
    url = "https://raw.githubusercontent.com/open-dict-data/ipa-dict/972cd67dd5f96bc5660e28070cde26e3928abcd7/data/ja.txt",
    sha256 = "66fc9b2187be77627d155269288df0ed45ca8c8fbf465341f8a70b4f758c82b6",
    size = 6_795_765
)
private const val SUPERTONIC_HF_REVISION = "cca5a0e6c96e1d2c720986bf7e75fcc81dee3ae4"
private const val COQUI_HF_REVISION = "19e9a1a8e697491e5b9849f8f904584792d60fb8"
private const val TTS_RELEASE_ROOT =
    "https://github.com/Hiosdra/hReader/releases/download/tts-models-v1"
private const val SUPERTONIC_HF_ROOT =
    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/$SUPERTONIC_HF_REVISION"
internal const val TTS_STORAGE_HEADROOM_BYTES = 128L * 1024 * 1024
private const val COQUI_HF_ROOT =
    "https://huggingface.co/csukuangfj/vits-coqui-pl-mai_female/resolve/$COQUI_HF_REVISION"

private val SUPERTONIC_FILES = listOf(
    RemoteFile(
        "LICENSE",
        "https://huggingface.co/Supertone/supertonic-3/resolve/724fb5abbf5502583fb520898d45929e62f02c0b/LICENSE",
        "0d944a9110fed9a9602d60e0423a272903e7bd21ab060490774efc77c2275e9f",
        15_007
    ),
    RemoteFile(
        "duration_predictor.int8.onnx",
        "$SUPERTONIC_HF_ROOT/duration_predictor.int8.onnx",
        "c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db",
        3_700_147
    ),
    RemoteFile(
        "text_encoder.int8.onnx",
        "$SUPERTONIC_HF_ROOT/text_encoder.int8.onnx",
        "c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff",
        36_416_150
    ),
    RemoteFile(
        "tts.json",
        "$SUPERTONIC_HF_ROOT/tts.json",
        "42078d3aef1cd43ab43021f3c54f47d2d75ceb4e75f627f118890128b06a0d09",
        8_253
    ),
    RemoteFile(
        "unicode_indexer.bin",
        "$SUPERTONIC_HF_ROOT/unicode_indexer.bin",
        "8402ca48e5189a8950138580b0fff64db6f072f24ac07cd54ba8b2fbb9883b30",
        262_144
    ),
    RemoteFile(
        "vector_estimator.int8.onnx",
        "$SUPERTONIC_HF_ROOT/vector_estimator.int8.onnx",
        "20cd86fa5c6effedfda0e7cffe5b0569ca401c440a0c3a1d72bf39286c0db3fd",
        78_400_833
    ),
    RemoteFile(
        "vocoder.int8.onnx",
        "$SUPERTONIC_HF_ROOT/vocoder.int8.onnx",
        "e923d60f53f95eb1ce235f1dc33ec56d9c057823c96fa6f8acf98f32b0da6152",
        25_991_073
    ),
    RemoteFile(
        "voice.bin",
        "$SUPERTONIC_HF_ROOT/voice.bin",
        "67d5209b0ee8ce6c74105ffbe12fe6a7628aea3b4ba2fcb308a4a67938a93ce8",
        517_168
    )
)

private val COQUI_FILES = listOf(
    RemoteFile(
        name = "model.onnx",
        url = "$COQUI_HF_ROOT/model.onnx",
        sha256 = "74bd98e84c42961d58b3523ec2a9a98549480b23c3d9e8e1dd52e2f03eb00575",
        size = 71_024_119
    ),
    RemoteFile(
        name = "tokens.txt",
        url = "$COQUI_HF_ROOT/tokens.txt",
        sha256 = "4b4ba3385bf661b87735835de24365e25623d250be0621bc184dff050df4c2fb",
        size = 1_410
    )
)
