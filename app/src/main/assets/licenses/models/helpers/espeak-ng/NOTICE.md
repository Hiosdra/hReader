# eSpeak NG notice

Kokoro requires the `espeak-ng-data` directory for
pronunciation/phonemization support. It is helper data, not an additional
selectable hReader voice.

The upstream eSpeak NG project is licensed under GPL-3.0-or-later. The full
upstream `COPYING` text is bundled next to this notice.

The eSpeak NG code is also compiled into `libsherpa-onnx-jni.so`, which hReader
ships in the app. Its source is the revision pinned by sherpa-onnx 1.13.8:
[ed530aa](https://github.com/csukuangfj/espeak-ng/tree/ed530aa113046142eb5115cf2fc9157854d0ffe1).
`tools/build_sherpa_onnx.sh` in the hReader repository builds the library.

Upstream project: [eSpeak NG](https://github.com/espeak-ng/espeak-ng)
