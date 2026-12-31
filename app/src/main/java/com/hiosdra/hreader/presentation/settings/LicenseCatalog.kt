package com.hiosdra.hreader.presentation.settings

import androidx.annotation.StringRes
import com.hiosdra.hreader.R

internal data class LicenseDocument(@StringRes val label: Int, val path: String)

internal data class LicensedComponent(val name: String, val documents: List<LicenseDocument>)

private fun license(path: String) = LicenseDocument(R.string.licenses_document_license, "licenses/$path")
private fun origin(path: String) = LicenseDocument(R.string.licenses_document_origin, "licenses/$path")
private fun thirdParty(path: String) = LicenseDocument(R.string.licenses_document_third_party, "licenses/$path")

internal val LICENSED_COMPONENTS = listOf(
    LicensedComponent(
        "hReader",
        listOf(
            LicenseDocument(R.string.licenses_document_libraries, "licenses/README.md"),
            LicenseDocument(R.string.licenses_document_models, "licenses/models/README.md"),
            LicenseDocument(R.string.licenses_document_voices, "tts/NOTICE")
        )
    ),
    LicensedComponent(
        "Gemma 4",
        listOf(
            license("models/gemma-4/LICENSE"),
            origin("models/gemma-4/NOTICE.md"),
            LicenseDocument(R.string.licenses_document_model_card, "licenses/models/gemma-4/MODEL_CARD.md")
        )
    ),
    LicensedComponent(
        "EmbeddingGemma",
        listOf(
            LicenseDocument(R.string.licenses_document_terms, "licenses/models/embeddinggemma/GEMMA_TERMS_OF_USE.md"),
            origin("models/embeddinggemma/NOTICE.md")
        )
    ),
    LicensedComponent(
        "Supertonic 3",
        listOf(license("models/supertonic-3/LICENSE"), origin("models/supertonic-3/NOTICE.md"))
    ),
    LicensedComponent("Kokoro", listOf(license("models/kokoro/LICENSE"), origin("models/kokoro/NOTICE.md"))),
    LicensedComponent(
        "Coqui M-AILABS",
        listOf(license("models/coqui-pl-mai-female/LICENSE"), origin("models/coqui-pl-mai-female/NOTICE.md"))
    ),
    LicensedComponent(
        "English pronunciation model",
        listOf(license("models/english-pronunciation/LICENSE"), origin("models/english-pronunciation/NOTICE.md"))
    ),
    LicensedComponent(
        "CharsiuG2P",
        listOf(
            license("models/multilingual-pronunciation/LICENSE"),
            origin("models/multilingual-pronunciation/NOTICE.md")
        )
    ),
    LicensedComponent(
        "EDICT, ipa-dict",
        listOf(
            license("models/japanese-readings/CC-BY-SA-3.0"),
            license("models/japanese-readings/LICENSE"),
            origin("models/japanese-readings/NOTICE.md")
        )
    ),
    LicensedComponent(
        "cppjieba",
        listOf(license("models/helpers/cppjieba/LICENSE"), origin("models/helpers/cppjieba/NOTICE.md"))
    ),
    LicensedComponent("LiteRT-LM", listOf(license("litert/LICENSE"), thirdParty("litert/THIRD_PARTY_NOTICE.txt"))),
    LicensedComponent(
        "LiteRT",
        listOf(license("litert-runtime/LICENSE"), thirdParty("litert-runtime/THIRD_PARTY_NOTICE.txt"))
    ),
    LicensedComponent(
        "Google AI Edge RAG",
        listOf(license("localagents-rag/LICENSE"), thirdParty("localagents-rag/THIRD_PARTY_NOTICE.txt"))
    ),
    LicensedComponent(
        "sherpa-onnx",
        listOf(license("sherpa-onnx/LICENSE"), thirdParty("sherpa-onnx/THIRD_PARTY_NOTICE.txt"))
    ),
    LicensedComponent(
        "ONNX Runtime",
        listOf(
            license("sherpa-onnx/onnxruntime/LICENSE"),
            thirdParty("sherpa-onnx/onnxruntime/ThirdPartyNotices.txt")
        )
    ),
    LicensedComponent(
        "ONNX Runtime QNN",
        listOf(license("onnxruntime-qnn/LICENSE"), thirdParty("onnxruntime-qnn/ThirdPartyNotices.txt"))
    ),
    LicensedComponent(
        "Qualcomm QNN Runtime",
        listOf(license("qnn-runtime/LICENSE"), thirdParty("qnn-runtime/NOTICE.txt"))
    ),
    LicensedComponent("Protocol Buffers", listOf(license("protobuf/LICENSE"))),
    LicensedComponent("Sentry", listOf(license("sentry/LICENSE"))),
    LicensedComponent("Sentry Native", listOf(license("sentry/LICENSE-native"))),
    LicensedComponent("Epitaph", listOf(license("epitaph/LICENSE"))),
    LicensedComponent("jsoup", listOf(license("jsoup/LICENSE")))
)
