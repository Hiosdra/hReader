package com.hiosdra.hreader.core.application.tts

enum class TtsBackendPreference {
    AUTO,
    NPU,
    GPU,
    CPU;

    companion object {
        fun fromName(value: String?): TtsBackendPreference =
            entries.firstOrNull { it.name == value } ?: AUTO
    }
}
