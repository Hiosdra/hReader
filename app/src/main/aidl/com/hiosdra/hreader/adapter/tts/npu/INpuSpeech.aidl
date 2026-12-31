package com.hiosdra.hreader.adapter.tts.npu;

import android.os.SharedMemory;

interface INpuSpeech {
    const int READY = 1;
    const int READY_GPU = 2;
    const int SKIPPED = 0;
    const int HTP_UNAVAILABLE = -1;
    const int VOICE_FAILED = -2;

    const int BACKEND_AUTO = 0;
    const int BACKEND_NPU = 1;
    const int BACKEND_GPU = 2;

    int prepare(String model, int threads, boolean preload, int backend);
    int generate(String model, String text, String language, float speed,
        int speaker, int steps, float silence, float noise, float durationNoise,
        in SharedMemory audio);
}
